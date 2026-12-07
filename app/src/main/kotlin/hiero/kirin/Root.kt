package hiero.kirin

import android.content.Context
import android.os.IBinder
import android.os.Parcel
import android.util.Log
import java.io.File

/**
 * Root shell through AYN's `PServerBinder` system service (runs as uid 0, SELinux domain pservice).
 *
 * Protocol, worked out on a Thor (firmware 1.0.0.377): transact code 0 with a string array
 * `[command, "1"]`. The command goes through `sh` (`;`, `&&`, `$(...)`, pipes and redirection all
 * work), and the reply is a byte array holding only the **first complete line** of its output.
 * Commands longer than about 255 bytes are silently mangled, so longer ones go through a script
 * file in the app's cache, which root can read.
 */
object Root {
    private const val TAG = "Kirin"
    private const val SERVICE = "PServerBinder"
    /** Longest command sent as is; 250 bytes was measured to work, 260 not. */
    private const val MAX_INLINE = 240

    class RootException(message: String) : Exception(message)

    private fun binder(): IBinder? = try {
        Class.forName("android.os.ServiceManager")
            .getMethod("getService", String::class.java)
            .invoke(null, SERVICE) as IBinder?
    } catch (e: Throwable) {
        Log.w(TAG, "PServerBinder lookup failed", e)
        null
    }

    /** Runs [command] as root and returns the first line of its output (trimmed). Blocking. */
    fun run(ctx: Context, command: String): String {
        if (command.toByteArray().size <= MAX_INLINE) return transact(command)
        val script = File.createTempFile("root-", ".sh", ctx.cacheDir)
        try {
            script.writeText(command + "\n")
            return transact("sh ${quote(script.path)}")
        } finally {
            script.delete()
        }
    }

    /** Runs [command] and throws, with its error output folded onto one line, unless it succeeds. */
    fun runOk(ctx: Context, command: String, what: String) {
        // The service only returns a complete first line, so fold errors onto one line and end it.
        val out = run(ctx, "o=\$( { $command\n} 2>&1 ) && echo OK || { echo \"FAIL \$o\" | tr '\\n' ' '; echo; }")
        if (out != "OK") throw RootException("$what failed: ${out.removePrefix("FAIL").trim().ifEmpty { "no output" }}")
    }

    /**
     * Runs [command] as root and returns its whole output (stdout and stderr). The service only
     * returns one line, so the output goes through a file in the app's cache, made readable for us.
     */
    fun capture(ctx: Context, command: String): String {
        val out = File(ctx.cacheDir, "root-out-${System.nanoTime()}.txt")
        val path = quote(out.path)
        run(ctx, "{ $command\n} > $path 2>&1; chmod 644 $path; echo done")
        return try {
            out.readText()
        } finally {
            out.delete()
        }
    }

    /** Single-quotes [s] for the shell. */
    fun quote(s: String) = "'" + s.replace("'", "'\\''") + "'"

    private fun transact(command: String): String {
        val b = binder() ?: throw RootException("root service (PServerBinder) not found on this device")
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeStringArray(arrayOf(command, "1"))
            if (!b.transact(0, data, reply, 0)) throw RootException("root service rejected the call")
            return reply.createByteArray()?.let { String(it) }?.trim().orEmpty()
        } finally {
            data.recycle()
            reply.recycle()
        }
    }
}
