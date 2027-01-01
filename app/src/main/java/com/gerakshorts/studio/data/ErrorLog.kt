package com.gerakshorts.studio.data

import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Ring-buffered diagnostic log so runtime failures can be inspected and shared by the user. */
object ErrorLog {

    data class Entry(val timeMs: Long, val level: String, val tag: String, val message: String)

    private const val MAX_ENTRIES = 120
    private val lock = Any()
    private val entries = ArrayDeque<Entry>()

    fun record(tag: String, message: String, level: String = "INFO") {
        val entry = Entry(System.currentTimeMillis(), level, tag, message.take(600))
        synchronized(lock) {
            if (entries.size >= MAX_ENTRIES) entries.removeFirst()
            entries.addLast(entry)
        }
    }

    fun error(tag: String, throwable: Throwable) {
        val detail = buildString {
            append(throwable.javaClass.simpleName)
            if (!throwable.message.isNullOrBlank()) append(": ${throwable.message}")
            throwable.cause?.let { append(" | cause: ${it.javaClass.simpleName}: ${it.message}") }
        }
        record(tag, detail, "ERROR")
    }

    fun recent(): List<Entry> = synchronized(lock) { entries.toList() }

    fun clear() = synchronized(lock) { entries.clear() }

    fun installCrashHandler(context: Context) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                record("CRASH", "Thread ${thread.name}: ${throwable.stackTraceToString()}", "FATAL")
                val app = context.applicationContext
                val file = File(app.filesDir, "last_crash.txt")
                file.writeText(formatReport(app, includeHistory = true))
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun formatReport(context: Context, includeHistory: Boolean = true): String {
        val app = context.applicationContext
        val pInfo = runCatching {
            @Suppress("DEPRECATION")
            app.packageManager.getPackageInfo(app.packageName, 0)
        }.getOrNull()
        return buildString {
            append("GerakShorts Diagnostic Report\n")
            append("Version: ${pInfo?.versionName ?: "?"} (${pInfo?.versionCode ?: 0})\n")
            append("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n")
            append("Device: ${Build.MANUFACTURER} ${Build.MODEL}\n")
            append("Time: ${formatTime(System.currentTimeMillis())}\n")
            if (includeHistory) {
                append("\n--- Recent events ---\n")
                val snapshot = recent()
                if (snapshot.isEmpty()) append("(no events)\n")
                else snapshot.forEach { e ->
                    append("[${formatTime(e.timeMs)}] ${e.level}/${e.tag}: ${e.message}\n")
                }
            }
        }.take(20_000)
    }

    private fun formatTime(ms: Long): String = runCatching {
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(ms))
    }.getOrDefault(ms.toString())
}
