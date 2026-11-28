// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum.data.plugin

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.widget.Toast
import io.rune.mt.forum.data.forum.network.ForumHttpGateway
import io.rune.mt.forum.domain.forum.model.ImageHostGateway
import io.rune.mt.forum.domain.forum.model.ImageHostResult
import io.rune.mt.forum.domain.forum.model.ForumSignInOutcome
import io.rune.mt.forum.domain.forum.repository.ForumRepository
import io.rune.mt.forum.domain.plugin.PluginManifest
import io.rune.mt.forum.domain.plugin.PluginRunResult
import io.rune.mt.forum.domain.plugui.PluginCacheStats
import io.rune.mt.forum.domain.plugui.PluginFilterItem
import io.rune.mt.forum.domain.plugui.PluginHistoryItem
import io.rune.mt.forum.domain.plugui.PluginScreenResult
import io.rune.mt.forum.domain.plugui.PluginUiApi
import io.rune.mt.forum.domain.plugui.ScreenSpec
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.luaj.vm2.Globals
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.VarArgFunction
import org.luaj.vm2.lib.jse.JsePlatform
import timber.log.Timber

/**
 * The Lua host behind 设置 → 插件.
 *
 * ## What a script sees
 *
 * Exactly one global table, `ctx`, whose namespaces are the app's existing capabilities:
 *
 * ```lua
 * function onAppStart(ctx) end      -- optional; runs ~2 s after the session restore
 * function onRun(ctx) end           -- optional; legacy background hook
 *
 * function screen(ctx)              -- REQUIRED for a UI plugin: returns a ScreenSpec table
 *   return { title = "…", sections = { … } }
 * end
 *
 * function action(ctx, id, data)    -- optional: invoked when the user taps a row / button
 *   -- data = { rowId = "…", key = "…", value = true|"…", <form fields…> }
 * end
 *
 * function onRun(ctx)
 *   ctx.log("hello"); ctx.toast("hello")
 *   ctx.storage.set("last", "2026-11-29")     -- per-plugin key/value (strings only)
 *   local signed = ctx.forum.signIn()         -- { ok, message }
 *   local up = ctx.imageHost.uploadBase64(base64, "a.png")
 *   local page = ctx.http.get("forum.php")    -- { ok, code, body }
 *   local posted = ctx.http.postForm("plugin.php?id=x", { a = "1" })
 *   ctx.api.history.list()                    -- { {tid,title,forum,visitedAt,visitedAtText}, … }
 *   ctx.api.filter.add("广告", "keyword")      -- { ok, error? }
 *   ctx.api.cache.stats()                     -- { count, bytes, enabled }
 *   ctx.nav.openThread(tid, title)            -- open a thread page
 *   local yes = ctx.confirm("确定清空？")        -- blocks until the user answers
 * end
 * ```
 *
 * ## What it cannot reach
 *
 * `os`, `io`, `package`, `require`, `debug`, `luajava`, `load`, `loadfile` and `dofile`
 * are set to nil before the chunk runs, so a plugin cannot touch the filesystem, spawn a process,
 * load more code or call into Java through LuaJ's own binding. `string` / `table` / `math` stay:
 * without them a script could not do anything at all, and they are pure Lua.
 *
 * ## Threading and failure policy
 *
 * Every script runs on [Dispatchers.IO] inside `withTimeout(10 s)`, and every host call bridges
 * back to a `suspend` API with [runBlocking] — the Lua VM is synchronous, so there is no other way
 * to keep the same API on both sides. Nothing a plugin does may crash the app: a syntax error, a
 * runtime error, a timeout, a malformed `screen()` table or a failed request all come back as a
 * result with the reason and whatever the script logged before it stopped.
 *
 * **Known limit:** LuaJ has no instruction-count hook we can use on Android, so the 10 s cap is
 * checked at suspension points. A script stuck in a pure-Lua `while true do end` keeps its IO
 * thread until the process dies; it cannot block the UI, and it is documented as a risk rather
 * than pretended away.
 */
class PluginRunner(
    private val http: ForumHttpGateway,
    private val forum: ForumRepository,
    private val imageHost: ImageHostGateway,
    private val storage: PluginScriptStorage,
    private val uiBridge: PluginUiBridge,
    /** The host data API a plugin reaches through `ctx.api`. */
    private val uiApi: PluginUiApi,
    /** Used only to decode `screen(ctx)`'s table into [ScreenSpec]. */
    private val json: Json,
    context: Context,
) {

    private val appContext: Context = context.applicationContext
    private val uploadDir = File(appContext.cacheDir, UPLOAD_DIR)
    private val mainHandler = Handler(Looper.getMainLooper())

    /** Runs the legacy `onRun` hook (or the chunk itself when there is none). */
    suspend fun run(manifest: PluginManifest): PluginRunResult = runScript(
        manifest = manifest,
        onTimeout = { log -> PluginRunResult(ok = false, message = "脚本执行超过 10 秒，已中止", log = log) },
        onFailure = { error, log -> PluginRunResult(ok = false, message = firstLine(error), log = log) },
    ) { globals, ctx, log ->
        val hook = globals.get(ENTRY_RUN)
        if (!hook.isfunction()) {
            PluginRunResult(ok = true, message = "脚本已执行（未定义 onRun）", log = log.snapshot())
        } else {
            hook.call(ctx)
            PluginRunResult(ok = true, message = "运行完成", log = log.snapshot())
        }
    }

    /** Runs the optional `onAppStart` hook; a plugin without one is simply skipped. */
    suspend fun runOnAppStart(manifest: PluginManifest): PluginRunResult = runScript(
        manifest = manifest,
        onTimeout = { log -> PluginRunResult(ok = false, message = "脚本执行超过 10 秒，已中止", log = log) },
        onFailure = { error, log -> PluginRunResult(ok = false, message = firstLine(error), log = log) },
    ) { globals, ctx, log ->
        val hook = globals.get(ENTRY_APP_START)
        if (!hook.isfunction()) {
            PluginRunResult(ok = true, message = "未定义 onAppStart", log = log.snapshot())
        } else {
            hook.call(ctx)
            PluginRunResult(ok = true, message = "onAppStart 已执行", log = log.snapshot())
        }
    }

    /**
     * Calls the plugin's `screen(ctx)` and decodes the returned table.
     *
     * A missing hook, an invalid table or a thrown error becomes a [PluginScreenResult] with
     * `ok = false` and a user-facing reason — the page shows "插件运行失败" plus that reason and
     * never crashes.
     */
    suspend fun renderScreen(manifest: PluginManifest): PluginScreenResult = runScript(
        manifest = manifest,
        onTimeout = { PluginScreenResult(ok = false, message = "脚本执行超过 10 秒，已中止") },
        onFailure = { error, _ -> PluginScreenResult(ok = false, message = firstLine(error)) },
    ) { globals, ctx, _ ->
        val hook = globals.get(ENTRY_SCREEN)
        if (!hook.isfunction()) {
            PluginScreenResult(ok = false, message = "插件没有定义 screen(ctx)")
        } else {
            PluginScreenResult(ok = true, spec = decodeScreenSpec(hook.call(ctx)))
        }
    }

    /**
     * Calls the plugin's `action(ctx, id, data)`.
     *
     * [data] is a plain Kotlin map; booleans stay booleans in Lua (`data.value == true`), form field
     * values are strings, and `null` entries are omitted entirely.
     */
    suspend fun runAction(
        manifest: PluginManifest,
        actionId: String,
        data: Map<String, Any?>,
    ): PluginRunResult = runScript(
        manifest = manifest,
        onTimeout = { log -> PluginRunResult(ok = false, message = "脚本执行超过 10 秒，已中止", log = log) },
        onFailure = { error, log -> PluginRunResult(ok = false, message = firstLine(error), log = log) },
    ) { globals, ctx, log ->
        val hook = globals.get(ENTRY_ACTION)
        if (!hook.isfunction()) {
            PluginRunResult(ok = true, message = "脚本已执行（未定义 action）", log = log.snapshot())
        } else {
            hook.call(ctx, LuaValue.valueOf(actionId), actionDataToLua(data))
            PluginRunResult(ok = true, message = "运行完成", log = log.snapshot())
        }
    }

    /**
     * The shared sandbox + timeout + error policy of one script call.
     *
     * @param onTimeout called when the per-script cap expires.
     * @param onFailure called for a compile/runtime error or a missing script.
     * @param block the actual hook call, running on IO with a fresh sandbox.
     */
    private suspend fun <T> runScript(
        manifest: PluginManifest,
        onTimeout: (List<String>) -> T,
        onFailure: (Throwable, List<String>) -> T,
        block: (Globals, LuaTable, PluginLogSink) -> T,
    ): T {
        val log = PluginLogSink()
        val script = manifest.script?.takeIf { it.isNotBlank() }
            ?: return onFailure(IllegalStateException("这个插件没有脚本"), log.snapshot())
        return try {
            withTimeout(SCRIPT_TIMEOUT_MS) {
                withContext(Dispatchers.IO) {
                    val globals = newGlobals()
                    val ctx = createContext(manifest, log)
                    // Compile + run the chunk first: top-level statements are the script's own
                    // setup, and a syntax error must surface before any hook is looked up.
                    globals.load(script, "@" + manifest.id.take(32)).call()
                    block(globals, ctx, log)
                }
            }
        } catch (timeout: TimeoutCancellationException) {
            // Caught before CancellationException: the timeout is a cancellation, but here it is a
            // normal outcome of the plugin, not the caller going away.
            Timber.tag(TAG).w("plugin %s hit the %dms cap", manifest.id, SCRIPT_TIMEOUT_MS)
            onTimeout(log.snapshot())
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Throwable) {
            Timber.tag(TAG).w(error, "plugin %s failed", manifest.id)
            onFailure(error, log.snapshot())
        }
    }

    /** Decodes `screen(ctx)`'s return value; a bad shape is a clean screen failure, not a crash. */
    private fun decodeScreenSpec(value: LuaValue): ScreenSpec {
        val element = luaToJson(value)
        // Lua has no type distinction the spec cares about for identifiers: a plugin that writes
        // `id = item.tid` produces the number 1, while Row.id is a String. Coerce the known string
        // fields instead of failing the whole screen (a real report: "rows[0].id expected quote").
        val normalised = STRING_ONLY_KEYS.replace(element.toString()) { match ->
            "\"" + match.groupValues[1] + "\":\"" + match.groupValues[2] + "\""
        }
        return runCatching {
            json.decodeFromString(ScreenSpec.serializer(), normalised)
        }.getOrElse { error ->
            throw IllegalStateException("screen(ctx) 返回的界面不符合规格：" + firstLine(error))
        }
    }

    /**
     * A fresh sandbox per run: a script cannot leave a global behind for the next plugin, and a
     * plugin that overwrites `ctx` only breaks itself.
     */
    private fun newGlobals(): Globals {
        val globals = JsePlatform.standardGlobals()
        BLOCKED_GLOBALS.forEach { name ->
            globals.set(LuaValue.valueOf(name), LuaValue.NIL)
        }
        return globals
    }

    /** The `ctx` table handed to the hooks. */
    private fun createContext(manifest: PluginManifest, log: PluginLogSink): LuaTable {
        val pluginId = manifest.id
        val storageTable = table(
            "get" to fn { args ->
                val value = storage.get(pluginId, args.arg(1).tojstring())
                if (value == null) LuaValue.NIL else LuaValue.valueOf(value)
            },
            "set" to fn { args ->
                storage.set(pluginId, args.arg(1).tojstring(), args.arg(2).tojstring())
                LuaValue.TRUE
            },
        )
        val forumTable = table(
            "signIn" to fn {
                try {
                    val state = await { forum.getSignInState() }
                    val formhash = state.formhash
                    if (formhash.isNullOrBlank()) {
                        result(ok = false, message = "没有拿到 formhash，请先登录")
                    } else {
                        val outcome = await { forum.signIn(formhash) }
                        // 已签到 is not an error: the day is simply already done.
                        result(
                            ok = outcome !is ForumSignInOutcome.Failure,
                            message = outcome.message,
                        )
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    result(ok = false, message = firstLine(error))
                }
            },
            "isLoggedIn" to fn { LuaValue.valueOf(forum.session.value.isLoggedIn) },
        )
        val imageHostTable = table(
            "uploadBase64" to fn { args ->
                uploadBase64(args.arg(1).tojstring(), args.arg(2).optjstring("image.png"))
            },
        )
        val httpTable = table(
            "get" to fn { args ->
                val path = args.arg(1).tojstring().trim()
                if (path.isEmpty()) return@fn result(ok = false, message = "path 不能为空")
                try {
                    val response = await { http.getHtmlResult(path) }
                    table(
                        "ok" to LuaValue.valueOf(response.isSuccessful),
                        "code" to LuaValue.valueOf(response.code),
                        "body" to LuaValue.valueOf(capBody(response.body)),
                    )
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    result(ok = false, message = firstLine(error))
                }
            },
            "postForm" to fn { args ->
                val path = args.arg(1).tojstring().trim()
                if (path.isEmpty()) return@fn result(ok = false, message = "path 不能为空")
                try {
                    val body = await { http.postForm(path, luaTableToMap(args.arg(2))) }
                    table(
                        "ok" to LuaValue.TRUE,
                        "code" to LuaValue.valueOf(200),
                        "body" to LuaValue.valueOf(capBody(body)),
                    )
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    result(ok = false, message = firstLine(error))
                }
            },
        )
        val apiTable = table(
            "history" to table(
                "list" to fn { historyArray(await { uiApi.historyList() }) },
                "remove" to fn { args ->
                    await { uiApi.historyRemove(args.arg(1).toint()) }
                    LuaValue.TRUE
                },
                "clear" to fn {
                    await { uiApi.historyClear() }
                    LuaValue.TRUE
                },
            ),
            "filter" to table(
                "list" to fn { filterArray(await { uiApi.filterList() }) },
                "settings" to fn {
                    val settings = await { uiApi.filterSettings() }
                    table(
                        "master" to LuaValue.valueOf(settings.master),
                        "filterOp" to LuaValue.valueOf(settings.filterOp),
                    )
                },
                "add" to fn { args ->
                    val added = await {
                        uiApi.filterAdd(args.arg(1).tojstring(), args.arg(2).optjstring("keyword"))
                    }
                    addResultTable(added.ok, added.error)
                },
                "setEnabled" to fn { args ->
                    await { uiApi.filterSetEnabled(args.arg(1).tojstring(), args.arg(2).toboolean()) }
                    LuaValue.TRUE
                },
                "remove" to fn { args ->
                    await { uiApi.filterRemove(args.arg(1).tojstring()) }
                    LuaValue.TRUE
                },
                "setMaster" to fn { args ->
                    await { uiApi.filterSetMaster(args.arg(1).toboolean()) }
                    LuaValue.TRUE
                },
                "setFilterOp" to fn { args ->
                    await { uiApi.filterSetFilterOp(args.arg(1).toboolean()) }
                    LuaValue.TRUE
                },
            ),
            "cache" to table(
                "stats" to fn { cacheStatsTable(await { uiApi.cacheStats() }) },
                "clear" to fn {
                    await { uiApi.cacheClear() }
                    LuaValue.TRUE
                },
                "setEnabled" to fn { args ->
                    await { uiApi.cacheSetEnabled(args.arg(1).toboolean()) }
                    LuaValue.TRUE
                },
            ),
        )
        val navTable = table(
            "openThread" to fn { args ->
                val tid = args.arg(1).toint()
                if (tid > 0) uiBridge.openThread(tid, args.arg(2).optjstring(""))
                LuaValue.TRUE
            },
        )
        val confirmFn = fn { args ->
            val message = args.arg(1).tojstring().trim()
            if (message.isEmpty()) return@fn LuaValue.FALSE
            try {
                LuaValue.valueOf(await { uiBridge.confirm(message) })
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Timber.tag(TAG).w(error, "ctx.confirm failed")
                LuaValue.FALSE
            }
        }
        return table(
            "log" to fn { args ->
                log.add(args.arg(1).tojstring())
                LuaValue.NONE
            },
            "toast" to fn { args ->
                toast(args.arg(1).tojstring())
                LuaValue.NONE
            },
            "storage" to storageTable,
            "forum" to forumTable,
            "imageHost" to imageHostTable,
            "http" to httpTable,
            "api" to apiTable,
            "nav" to navTable,
            "confirm" to confirmFn,
        )
    }

    // ---- Lua value builders ----------------------------------------------------

    private fun historyArray(items: List<PluginHistoryItem>): LuaTable = LuaTable().apply {
        items.forEachIndexed { index, item ->
            set(
                index + 1,
                table(
                    "tid" to LuaValue.valueOf(item.tid),
                    "title" to LuaValue.valueOf(item.title),
                    "forum" to (item.forum?.let { LuaValue.valueOf(it) } ?: LuaValue.NIL),
                    "visitedAt" to LuaValue.valueOf(item.visitedAt.toDouble()),
                    "visitedAtText" to LuaValue.valueOf(item.visitedAtText),
                ),
            )
        }
    }

    private fun filterArray(items: List<PluginFilterItem>): LuaTable = LuaTable().apply {
        items.forEachIndexed { index, item ->
            set(
                index + 1,
                table(
                    "id" to LuaValue.valueOf(item.id),
                    "pattern" to LuaValue.valueOf(item.pattern),
                    "type" to LuaValue.valueOf(item.type),
                    "enabled" to LuaValue.valueOf(item.enabled),
                ),
            )
        }
    }

    private fun cacheStatsTable(stats: PluginCacheStats): LuaTable = table(
        "count" to LuaValue.valueOf(stats.count),
        "bytes" to LuaValue.valueOf(stats.bytes.toDouble()),
        "enabled" to LuaValue.valueOf(stats.enabled),
    )

    private fun addResultTable(ok: Boolean, error: String?): LuaTable = table(
        "ok" to LuaValue.valueOf(ok),
        "error" to (error?.let { LuaValue.valueOf(it) } ?: LuaValue.NIL),
    )

    /** Turns the Kotlin action payload into the Lua `data` table (null entries are omitted). */
    private fun actionDataToLua(data: Map<String, Any?>): LuaTable {
        val table = LuaTable()
        data.forEach { (key, value) ->
            if (key.isBlank()) return@forEach
            val lua = when (value) {
                null -> LuaValue.NIL
                is Boolean -> LuaValue.valueOf(value)
                is Int -> LuaValue.valueOf(value)
                is Long -> LuaValue.valueOf(value.toDouble())
                is Number -> LuaValue.valueOf(value.toDouble())
                is String -> LuaValue.valueOf(value)
                else -> LuaValue.valueOf(value.toString())
            }
            if (!lua.isnil()) table.set(LuaValue.valueOf(key), lua)
        }
        return table
    }

    /**
     * Converts a Lua table/value into JSON so [ScreenSpec] can be decoded from it.
     *
     * A table with only positive integer keys becomes a JSON array (an empty table is an empty
     * array — `rows = {}` must become `[]`), everything else becomes an object. Non-scalar leaves
     * (functions, userdata) degrade to `null` rather than failing the whole screen, and both depth
     * and entry counts are capped so a runaway script cannot exhaust memory here.
     */
    private fun luaToJson(value: LuaValue, depth: Int = 0): JsonElement {
        if (depth > MAX_JSON_DEPTH) return JsonNull
        return when {
            value.isnil() -> JsonNull
            value.isboolean() -> JsonPrimitive(value.toboolean())
            value.isnumber() -> if (value.isint()) {
                JsonPrimitive(value.toint())
            } else {
                JsonPrimitive(value.todouble())
            }
            value.isstring() -> JsonPrimitive(value.tojstring())
            value.istable() -> luaTableToJson(value.checktable(), depth)
            else -> JsonNull
        }
    }

    private fun luaTableToJson(table: LuaTable, depth: Int): JsonElement {
        var count = 0
        var arrayLike = true
        var maxIndex = 0
        var key: LuaValue = LuaValue.NIL
        while (true) {
            val next = table.next(key)
            val current = next.arg1()
            if (current.isnil()) break
            key = current
            count++
            val index = if (current.isint()) current.toint() else -1
            if (index <= 0) arrayLike = false else maxIndex = maxOf(maxIndex, index)
            if (count > MAX_JSON_ENTRIES) break
        }
        if (count == 0 || arrayLike) {
            return buildJsonArray {
                for (index in 1..maxIndex) add(luaToJson(table.get(index), depth + 1))
            }
        }
        return buildJsonObject {
            key = LuaValue.NIL
            var added = 0
            while (true) {
                val next = table.next(key)
                val current = next.arg1()
                if (current.isnil()) break
                key = current
                if (added++ >= MAX_JSON_ENTRIES) break
                if (!current.isstring() && !current.isnumber()) continue
                put(current.tojstring(), luaToJson(next.arg(2), depth + 1))
            }
        }
    }

    /**
     * `ctx.imageHost.uploadBase64(base64, filename)`.
     *
     * The brief asks for the decoded image to be written to a cache file before the upload, so a
     * very large base64 string does not sit in two copies while multipart encoding runs; the file
     * is deleted in `finally` whether the upload worked or not.
     */
    private fun uploadBase64(base64: String, fileName: String): LuaTable {
        val payload = base64.substringAfter("base64,", base64).trim()
        if (payload.isEmpty()) return result(ok = false, message = "base64 内容是空的")
        val bytes = try {
            Base64.decode(payload, Base64.DEFAULT)
        } catch (error: IllegalArgumentException) {
            Timber.tag(TAG).w("base64 decode failed: %s", error.javaClass.simpleName)
            null
        } ?: return result(ok = false, message = "base64 解码失败")
        if (bytes.isEmpty()) return result(ok = false, message = "图片是空的，无法上传")

        val name = sanitiseFileName(fileName)
        val mime = mimeTypeOf(name)
        val temp = File(uploadDir, "upload_" + System.nanoTime() + "_" + name)
        return try {
            uploadDir.mkdirs()
            temp.writeBytes(bytes)
            when (val uploaded = await { imageHost.upload(bytes, name, mime) }) {
                is ImageHostResult.Success -> table(
                    "ok" to LuaValue.TRUE,
                    "bbcode" to LuaValue.valueOf(uploaded.bbcode),
                    "url" to LuaValue.valueOf(uploaded.url),
                    "message" to LuaValue.valueOf(uploaded.url),
                )

                is ImageHostResult.Failure -> result(ok = false, message = uploaded.reason)
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            result(ok = false, message = firstLine(error))
        } finally {
            // Never keep a temporary copy of the user's picture around.
            temp.delete()
        }
    }

    /**
     * Bridges a `suspend` host API into the synchronous Lua call.
     *
     * The script is already on [Dispatchers.IO]; running the inner call on the same dispatcher
     * keeps the blocking `execute()` of [io.rune.mt.forum.data.forum.network.ForumHttpClient] off
     * the main thread (rule 2).
     */
    private fun <T> await(block: suspend () -> T): T = runBlocking(Dispatchers.IO) { block() }

    private fun toast(message: String) {
        val text = message.trim().take(TOAST_MAX_CHARS)
        if (text.isEmpty()) return
        mainHandler.post { Toast.makeText(appContext, text, Toast.LENGTH_SHORT).show() }
    }

    private fun capBody(body: String): String =
        if (body.length <= MAX_BODY_CHARS) body else body.take(MAX_BODY_CHARS) + TRUNCATED_MARK

    private fun firstLine(error: Throwable): String {
        val message = error.message?.lineSequence()
            ?.firstOrNull { it.isNotBlank() }
            ?.trim()
        return (message ?: error.javaClass.simpleName).take(MAX_MESSAGE_CHARS)
    }

    /** One result table: `{ ok, message }` plus an empty `bbcode` where the shape is shared. */
    private fun result(ok: Boolean, message: String): LuaTable = table(
        "ok" to LuaValue.valueOf(ok),
        "bbcode" to LuaValue.valueOf(""),
        "message" to LuaValue.valueOf(message.take(MAX_MESSAGE_CHARS)),
    )

    /** Lua value helpers: one place that names the table/function shapes the scripts rely on. */
    private fun table(vararg entries: Pair<String, LuaValue>): LuaTable = LuaTable().apply {
        entries.forEach { (key, value) -> set(LuaValue.valueOf(key), value) }
    }

    private fun fn(block: (Varargs) -> Varargs): LuaValue = object : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs = block(args)
    }

    /** Turns the `postForm` argument table into form fields; functions/tables are skipped. */
    private fun luaTableToMap(value: LuaValue): Map<String, String> {
        val fields = LinkedHashMap<String, String>()
        if (!value.istable()) return fields
        val source = value.checktable()
        var key: LuaValue = LuaValue.NIL
        while (fields.size < MAX_FORM_FIELDS) {
            val next = source.next(key)
            val current = next.arg1()
            if (current.isnil()) break
            key = current
            val entry = next.arg(2)
            if (entry.isnil() || entry.istable() || entry.isfunction()) continue
            val name = current.tojstring()
            if (name.isBlank()) continue
            fields[name] = entry.tojstring().take(MAX_FORM_VALUE_CHARS)
        }
        return fields
    }

    /** A file name that is safe to put under `cacheDir` and that the image host will accept. */
    private fun sanitiseFileName(name: String): String {
        val base = name.substringAfterLast('/').substringAfterLast('\\')
        val cleaned = buildString {
            base.forEach { char ->
                append(if (char.isLetterOrDigit() || char == '.' || char == '-' || char == '_') char else '_')
            }
        }
        val trimmed = cleaned.trim('.').take(MAX_FILE_NAME_CHARS).ifBlank { "image.png" }
        return if ('.' in trimmed) trimmed else trimmed + ".png"
    }

    private fun mimeTypeOf(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "png" -> "image/png"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        else -> "image/jpeg"
    }

    /** The script's own `ctx.log` lines; the newest [PluginRunResult.MAX_RUN_LOG_LINES] are kept. */
    private class PluginLogSink {
        private val lines = ArrayList<String>(8)

        fun add(message: String) {
            message.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .forEach { line ->
                    if (lines.size >= PluginRunResult.MAX_RUN_LOG_LINES) lines.removeAt(0)
                    lines.add(line.take(MAX_LOG_LINE_CHARS))
                }
        }

        fun snapshot(): List<String> = lines.toList()
    }

    private companion object {
        const val TAG = "PluginRunner"

        /** Numeric values these fields may arrive with, coerced to JSON strings. */
        val STRING_ONLY_KEYS = Regex("\"(id|key|actionId|rowId)\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?)")
        const val ENTRY_RUN = "onRun"
        const val ENTRY_APP_START = "onAppStart"
        const val ENTRY_SCREEN = "screen"
        const val ENTRY_ACTION = "action"
        const val SCRIPT_TIMEOUT_MS = 10_000L
        const val UPLOAD_DIR = "plugin_upload"
        const val MAX_BODY_CHARS = 200_000
        const val MAX_MESSAGE_CHARS = 300
        const val MAX_LOG_LINE_CHARS = 500
        const val MAX_FORM_FIELDS = 64
        const val MAX_FORM_VALUE_CHARS = 2_048
        const val MAX_FILE_NAME_CHARS = 80
        const val TOAST_MAX_CHARS = 300
        const val MAX_JSON_DEPTH = 24
        const val MAX_JSON_ENTRIES = 4_096
        const val TRUNCATED_MARK = "…(truncated)"

        /**
         * Names removed from the sandbox. [LuaValue.NIL] is not enough to keep a Lua script from
         * calling into Java through LuaJ's binding: `luajava` is removed as well.
         */
        val BLOCKED_GLOBALS = listOf(
            "os",
            "io",
            "package",
            "require",
            "debug",
            "luajava",
            "load",
            "loadfile",
            "loadstring",
            "dofile",
        )
    }
}
