// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum.core.crash

import android.content.Context
import android.os.Process
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess
import timber.log.Timber

/**
 * Default uncaught exception handler that records every crash both to Timber
 * (which pipes it into the run-log file) and to a dedicated crash dump under
 * `cacheDir/crashes/`.
 */
object CrashHandler : Thread.UncaughtExceptionHandler {
    private const val TAG = "CRASH"
    private const val CRASH_DIR = "crashes"

    private var defaultHandler: Thread.UncaughtExceptionHandler? = null
    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler(this)
    }

    override fun uncaughtException(t: Thread, e: Throwable) {
        // A StackOverflowError arrives with almost no stack left on the failing thread, so every
        // step below (stack string, date formatting, file IO) can overflow *again* and drag the
        // crash screen down with it — the symptom is a bare FATAL trace and no 崩溃 screen. Record
        // the crash on a fresh thread with a full stack and only wait for it here.
        val recorded = CountDownLatch(1)
        try {
            Thread({
                try {
                    record(t, e)
                } catch (_: Throwable) {
                    // Reporting is best effort; the platform handler below still prints the trace.
                } finally {
                    recorded.countDown()
                }
            }, "crash-report").apply { isDaemon = true }.start()
            // Cap the wait: an unkillable reporter thread must not hang the process.
            recorded.await(6, TimeUnit.SECONDS)
        } catch (_: Throwable) {
        }

        defaultHandler?.uncaughtException(t, e) ?: run {
            Process.killProcess(Process.myPid())
            exitProcess(1)
        }
    }

    /** Writes the crash down and shows the crash screen; runs on a fresh thread (see above). */
    private fun record(t: Thread, e: Throwable) {
        val stack = android.util.Log.getStackTraceString(e)
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())

        // 1) Log to Timber (flows into the run-log file as E/CRASH)
        Timber.Forest.tag(TAG).e(e, "Uncaught exception on thread %s", t.name)

        // 2) Write a dedicated crash dump file for the crash-log view
        writeCrashDump(time, t, e, stack)

        // 2b) Leave a pending record so the next cold start opens the crash screen even when this
        // process dies before the activity appears.
        appContext?.let { CrashGate.save(it, time, stack) }

        // 3) Show the crash screen before the process dies (owner asked for one: 「闪退」 alone gave
        // no reason). It is a framework-only activity, so it still renders when app infra failed.
        runCatching {
            val context = appContext ?: return@runCatching
            context.startActivity(CrashActivity.intent(context, time, stack))
            Thread.sleep(900)
        }

        // Give the file logger a moment to drain the buffer to disk.
        try {
            Thread.sleep(400)
        } catch (_: InterruptedException) {
        }
    }

    private fun writeCrashDump(time: String, t: Thread, e: Throwable, stack: String) {
        val context = appContext ?: return
        val dir = File(context.cacheDir, CRASH_DIR)
        runCatching {
            dir.mkdirs()
            val name = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss_SSS", Locale.US).format(Date()) + ".txt"
            val dump = buildString {
                append(time)
                append('\n')
                append("Thread: ").append(t.name)
                append('\n')
                append(stack)
                append('\n')
            }
            File(dir, name).writeText(dump)
        }.onFailure { err ->
            Timber.e(err, "Failed to write crash dump")
        }
    }
}