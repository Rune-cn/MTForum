// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum

import io.rune.mt.forum.core.image.ForumThreadImageStore
import io.rune.mt.forum.core.image.ThreadImageFiles
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The picture half of 缓存此帖 ([ForumThreadImageStore]).
 *
 * Downloads themselves need the forum's HTTP stack, so these tests pin the parts that decide what
 * the renderer sees: the deterministic file name (the only way a restart finds yesterday's copy),
 * the lookup [ThreadImageFiles.model] performs, the honest "nothing cached" answer, and the
 * oldest-first budget trim.
 */
class ForumThreadImageStoreTest {

    private lateinit var root: File
    private lateinit var store: ForumThreadImageStore

    @Before
    fun setUp() {
        root = File(System.getProperty("java.io.tmpdir"), "thread-image-store-" + System.nanoTime())
        store = ForumThreadImageStore(root = root, cookieJar = null, budgetBytes = 4 * 1024)
    }

    @After
    fun tearDown() {
        ThreadImageFiles.store = null
        root.deleteRecursively()
    }

    @Test
    fun `a url that was never downloaded reports nothing`() {
        assertNull(store.localFile("https://bbs.binmt.cc/data/attachment/forum/a.jpg"))
    }

    @Test
    fun `a downloaded file is found again through the deterministic name`() = runBlocking {
        val url = "https://bbs.binmt.cc/data/attachment/forum/202611/29/abc.png"
        val file = File(File(root, "images").apply { mkdirs() }, store.fileNameFor(url))
        file.writeBytes(ByteArray(32))

        // The same name both times: that is what makes a restart find the copy without an index.
        assertEquals(file.name, store.fileNameFor(url))
        // localFile hands back its own File instance; the path is what has to match.
        assertEquals(file.absolutePath, store.localFile(url)?.absolutePath)
        assertEquals(1, store.count())
        assertTrue(store.bytes() >= 32)
    }

    @Test
    fun `the renderer falls back to the url when nothing is cached`() {
        val url = "https://icdn.binmt.cc/2026/11/abc.jpg"
        assertEquals(url, ThreadImageFiles.model(url))

        ThreadImageFiles.store = store
        assertEquals(url, ThreadImageFiles.model(url))

        val cachedUrl = "https://icdn.binmt.cc/2026/11/cached.jpg"
        val file = File(File(root, "images").apply { mkdirs() }, store.fileNameFor(cachedUrl))
        file.writeBytes(ByteArray(8))
        assertEquals(file.absolutePath, (ThreadImageFiles.model(cachedUrl) as? File)?.absolutePath)

        // A URL the store already answered "not cached" for keeps answering with the URL itself:
        // the negative answer is remembered so composition does not stat the disk on every pass.
        assertEquals(url, ThreadImageFiles.model(url))
        assertEquals(url, ThreadImageFiles.model(url))
    }

    @Test
    fun `trim evicts the oldest files until the budget is met`() = runBlocking {
        val dir = File(root, "images").apply { mkdirs() }
        val urls = listOf("https://a.test/1.jpg", "https://a.test/2.jpg", "https://a.test/3.jpg")
        // 2 KB each against a 4 KB budget: keeping two files means evicting exactly one.
        urls.forEachIndexed { index, url ->
            val file = File(dir, store.fileNameFor(url))
            file.writeBytes(ByteArray(2 * 1024))
            file.setLastModified(1_000L + index)
        }
        assertEquals(3, store.count())

        store.trim()

        assertEquals(2, store.count())
        // The oldest one (index 0) is the one that lost its file.
        assertNull(store.localFile(urls[0]))
        assertTrue(store.localFile(urls[1]) != null)
        assertTrue(store.localFile(urls[2]) != null)
    }
}
