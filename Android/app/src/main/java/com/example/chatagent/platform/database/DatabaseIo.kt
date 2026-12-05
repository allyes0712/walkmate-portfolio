package com.example.chatagent.platform.database
import java.util.concurrent.Executors
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException

/** Compatibility bridge for existing synchronous History callers; never allows main-thread Room I/O. */
object DatabaseIo {
    private val inside = ThreadLocal<Boolean>()
    private val executor = Executors.newSingleThreadExecutor { runnable -> Thread(runnable, "app-db").apply { isDaemon = true } }
    fun <T> run(block: () -> T): T {
        if (inside.get() == true) return block()
        return try { executor.submit(Callable { inside.set(true); try { block() } finally { inside.remove() } }).get()
        } catch (error: ExecutionException) { throw (error.cause ?: error) }
    }
}
