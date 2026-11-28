// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum.core.crash

import android.content.Context
import java.io.File

/**
 * Hands the last crash to the *next* launch.
 *
 * Launching [CrashActivity] from the dying process is best-effort: the process can be killed
 * before the activity is drawn, and on some devices the window never appears. So every crash also
 * writes a pending record; the shell activity checks it on cold start and shows the crash screen
 * before anything else, then deletes it. That is what makes 「崩溃后重新打开应用进入崩溃页面」
 * work reliably.
 */
object CrashGate {
    private const val DIR = "crash"
    private const val PENDING = "pending.txt"

    private fun file(context: Context): File = File(File(context.filesDir, DIR), PENDING)

    fun save(context: Context, time: String, stack: String) {
        runCatching {
            val f = file(context)
            f.parentFile?.mkdirs()
            f.writeText(time + "\n" + stack)
        }
    }

    /** Returns `time to stack` when the previous run crashed, and clears the record. */
    fun takePending(context: Context): Pair<String, String>? = runCatching {
        val f = file(context)
        if (!f.exists()) return null
        val raw = f.readText()
        f.delete()
        val time = raw.lineSequence().firstOrNull().orEmpty()
        val stack = raw.substringAfter('\n', "")
        if (stack.isBlank()) null else time to stack
    }.getOrNull()
}
