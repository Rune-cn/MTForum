// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum.core.image

import io.rune.mt.forum.data.forum.network.ForumCookieJar
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import timber.log.Timber

/**
 * 帖子缓存 with pictures: the image half of "缓存此帖".
 *
 * The text half ([io.rune.mt.forum.ui.page.forum.ForumThreadCacheRepositoryImpl]) stores the floors
 * as HTML, and page HTML never carries image bytes — every `<img>` still points at the forum host,
 * which is exactly what fails on the subway. So this store downloads those URLs to a file per URL
 * (content-addressed by SHA-1, so two threads that embed the same picture share one copy) and
 * [ThreadImageFiles.model] hands Coil the local file *before* any network request is made.
 *
 * Two deliberate non-features:
 *  - **No second HTTP stack.** Downloads ride [buildForumImageHttpClient], the same client Coil
 *    uses, so the session cookie and the acw solver apply — a bare OkHttp call on
 *    `forum.php?mod=image` would only ever fetch a challenge page (rule 1 / rule 13).
 *  - **No cache of its own beyond the files.** The URL→file map is rebuilt lazily from the
 *    deterministic name, so a restart finds yesterday's pictures without an index document.
 *
 * Budget: [MAX_BYTES] across the directory, oldest-first eviction ([trim]). A single file is
 * refused above [MAX_IMAGE_BYTES] so one giant attachment cannot eat the whole budget.
 */
class ForumThreadImageStore(
    root: File,
    cookieJar: ForumCookieJar?,
    private val budgetBytes: Long = MAX_BYTES,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    private val dir = File(root, DIR_NAME)

    private val http by lazy { buildForumImageHttpClient(cookieJar) }

    /** URL → known-good file; [localFile] fills it on first hit and it never needs a disk stat again. */
    private val known = ConcurrentHashMap<String, File>()

    /**
     * URLs already known to have **no** local copy.
     *
     * [localFile] runs during composition (once per picture, per recomposition), so an uncached
     * picture would otherwise pay a `File.isFile` stat on the main thread on every pass. A
     * negative answer is remembered until something is downloaded, cleared or trimmed.
     */
    private val missing: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** The local copy of [url], or `null` when nothing was downloaded yet. */
    fun localFile(url: String): File? {
        if (url.isEmpty()) return null
        known[url]?.let { cached -> return cached.takeIf { cached.isFile } }
        if (missing.contains(url)) return null
        val file = fileFor(url)
        if (!file.isFile) {
            missing.add(url)
            return null
        }
        known[url] = file
        return file
    }

    /**
     * Downloads [urls] (deduplicated, already-cached ones skipped) and reports progress after each
     * attempt. Returns how many files are on disk afterwards — a failure is counted as "not saved",
     * never thrown: a broken picture must not fail the thread cache as a whole.
     */
    suspend fun save(
        urls: Collection<String>,
        onProgress: suspend (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Int = withContext(Dispatchers.IO) {
        val pending = urls.asSequence()
            .map { it.trim() }
            .filter { it.startsWith("http://") || it.startsWith("https://") }
            .distinct()
            .toList()
        var done = 0
        var saved = 0
        onProgress(0, pending.size)
        for (url in pending) {
            if (localFile(url) != null) {
                saved++
            } else if (download(url) != null) {
                saved++
            }
            done++
            onProgress(done, pending.size)
        }
        saved
    }

    /** Total bytes of the directory; used by 帖子缓存's readout. */
    suspend fun bytes(): Long = withContext(Dispatchers.IO) {
        dir.listFiles().orEmpty().sumOf { file -> if (file.isFile) file.length() else 0L }
    }

    /** Number of files on disk (test/diagnostics). */
    suspend fun count(): Int = withContext(Dispatchers.IO) {
        dir.listFiles()?.count { it.isFile } ?: 0
    }

    /** Deletes every downloaded picture. */
    suspend fun clear() = withContext(Dispatchers.IO) {
        runCatching {
            dir.listFiles()?.filter { it.isFile }?.forEach { it.delete() }
        }.onFailure { error -> Timber.tag(TAG).w(error, "thread image clear failed") }
        known.clear()
        missing.clear()
        Unit
    }

    /** Oldest-first eviction until the directory fits [budgetBytes]. */
    suspend fun trim() = withContext(Dispatchers.IO) {
        val files = dir.listFiles()?.filter { it.isFile } ?: return@withContext
        var total = files.sumOf { it.length() }
        if (total <= budgetBytes) return@withContext
        files.sortedBy { it.lastModified() }.forEach { file ->
            if (total <= budgetBytes) return@forEach
            val length = file.length()
            if (file.delete()) total -= length
        }
        known.clear()
        missing.clear()
        Unit
    }

    private fun download(url: String): File? {
        val target = fileFor(url)
        val temp = File(dir, target.name + ".part")
        return try {
            val request = Request.Builder()
                .url(url)
                .header("Referer", "https://bbs.binmt.cc/")
                .get()
                .build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Timber.tag(TAG).w("image %s -> HTTP %d", hostOf(url), response.code)
                    return null
                }
                val body = response.body ?: return null
                if (body.contentLength() > MAX_IMAGE_BYTES) {
                    Timber.tag(TAG).w("image %s too large (%d)", hostOf(url), body.contentLength())
                    return null
                }
                dir.mkdirs()
                body.byteStream().use { input ->
                    temp.outputStream().use { output ->
                        val copied = input.copyTo(output)
                        if (copied > MAX_IMAGE_BYTES) {
                            temp.delete()
                            return null
                        }
                    }
                }
            }
            if (!temp.renameTo(target)) {
                temp.delete()
                return null
            }
            target.setLastModified(clock())
            known[url] = target
            missing.remove(url)
            target
        } catch (error: Exception) {
            temp.delete()
            Timber.tag(TAG).w(error, "image %s failed", hostOf(url))
            null
        }
    }

    /** Deterministic on-disk name for [url]: content-addressed, so equal URLs share one file. */
    fun fileNameFor(url: String): String = digest(url) + suffixOf(url)

    private fun fileFor(url: String): File = File(dir, fileNameFor(url))

    private companion object {
        const val TAG = "ThreadImageCache"
        const val DIR_NAME = "images"

        /** 512 MB across every cached picture; trimming is oldest-first. */
        const val MAX_BYTES = 512L * 1024 * 1024

        /** One downloadable picture is capped at 12 MB. */
        const val MAX_IMAGE_BYTES = 12L * 1024 * 1024

        val SUFFIXES = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp")

        fun digest(url: String): String {
            val bytes = MessageDigest.getInstance("SHA-1").digest(url.toByteArray())
            return bytes.take(16).joinToString("") { "%02x".format(it) }
        }

        fun suffixOf(url: String): String {
            val path = url.substringBefore('?').substringBefore('#')
            val extension = path.substringAfterLast('.', "").lowercase()
            return if (extension in SUFFIXES) "." + extension else ".img"
        }

        fun hostOf(url: String): String = url.substringAfter("://").substringBefore('/')
    }
}

/**
 * Process-wide handle for the image half of 帖子缓存.
 *
 * A CompositionLocal would be tidier, but the pictures are requested deep inside the body
 * renderer and the light box, both also used by screens that have nothing to do with caching.
 * One set-once reference keeps those call sites unchanged: with no store (unit tests, previews)
 * [model] returns the URL untouched, so nothing about the live path changes.
 */
object ThreadImageFiles {

    @Volatile
    var store: ForumThreadImageStore? = null

    /** Local file for [url] when 缓存此帖 downloaded it, otherwise the URL itself. */
    fun model(url: String): Any = store?.localFile(url) ?: url
}
