package com.socialreset.app.core.logging

import android.content.Context
import com.socialreset.app.BuildConfig
import java.io.File
import java.time.Instant

/**
 * The last failure, kept in a file of this app until the user decides to send it. Only the kinds of errors and the places in
 * our code: a message could hold the name of an app or something the user typed.
 */
object CrashLog {
    private const val MAX_CAUSES = 4
    private const val MAX_FRAMES = 24

    @Volatile
    private var file: File? = null

    fun install(context: Context) {
        file = File(context.filesDir, "last_crash.txt")
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            keep("Crash", error)
            before?.uncaughtException(thread, error)
        }
    }

    fun keep(kind: String, error: Throwable) {
        runCatching { file?.writeText("$kind in ${BuildConfig.VERSION_NAME} at ${Instant.now()}\n${describe(error)}") }
    }

    fun last(): String? = runCatching { file?.takeIf { it.exists() }?.readText() }.getOrNull()

    internal fun describe(error: Throwable): String =
        generateSequence(error) { it.cause }.take(MAX_CAUSES).joinToString("\n") { cause ->
            (listOf(cause.javaClass.name) + cause.stackTrace.take(MAX_FRAMES).map { "  ${it.className}.${it.methodName}:${it.lineNumber}" })
                .joinToString("\n")
        }
}
