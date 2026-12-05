package com.example.chatagent.feature.history.data.backup

import java.io.File
import java.io.FileOutputStream

/** Durable rollback journal. Targets must be closed and exclusively owned during recovery. */
internal class RestoreFileTransaction(
    private val journal: File,
    private val targets: List<File>,
    private val afterReplace: (Int) -> Unit = {}
) {
    enum class Recovery { NONE, ROLLED_BACK, COMMITTED }

    fun recover(): Recovery {
        if (!journal.exists()) return Recovery.NONE
        if (File(journal, "committed").exists()) return Recovery.COMMITTED
        if (!File(journal, "prepared").exists()) {
            discardJournal()
            return Recovery.NONE
        }
        check(File(journal, "targets").readLines() == targets.map { it.absolutePath }) {
            "Restore target layout changed; original files have been preserved"
        }
        targets.forEachIndexed { index, target -> replace(File(journal, "old/$index"), target) }
        discardJournal()
        return Recovery.ROLLED_BACK
    }

    fun execute(sources: List<File>, validate: () -> Unit) {
        require(sources.size == targets.size)
        check(!journal.exists()) { "An unfinished restore must be recovered first" }
        check(journal.mkdirs())
        targets.forEachIndexed { index, target -> copy(target, File(journal, "old/$index")) }
        FileOutputStream(File(journal, "targets")).use {
            it.write(targets.joinToString("\n") { target -> target.absolutePath }.toByteArray())
            it.fd.sync()
        }
        mark("prepared")
        try {
            targets.forEachIndexed { index, target ->
                replace(sources[index], target)
                afterReplace(index)
            }
            validate()
            mark("committed")
        } catch (failure: Exception) {
            try { recover() } catch (rollbackFailure: Exception) { failure.addSuppressed(rollbackFailure) }
            throw failure
        }
    }

    fun finish() {
        check(File(journal, "committed").isFile)
        discardJournal()
    }

    private fun discardJournal() {
        // Never delete an active journal in place: death halfway through deletion must not
        // expose a prepared marker whose backup files have already disappeared.
        val garbage = File(journal.parentFile, "${journal.name}.completed-${java.util.UUID.randomUUID()}")
        check(journal.renameTo(garbage)) { "Cannot retire restore journal" }
        garbage.deleteRecursively()
    }

    private fun mark(name: String) {
        FileOutputStream(File(journal, name)).use { it.write(1); it.fd.sync() }
    }

    private fun replace(source: File, target: File) {
        check(!target.exists() || target.deleteRecursively()) { "Cannot remove ${target.name}" }
        copy(source, target)
    }

    private fun copy(source: File, target: File) {
        if (!source.exists()) return // Absence is part of the snapshot, including WAL and preferences.
        if (source.isDirectory) {
            check(target.mkdirs() || target.isDirectory)
            source.listFiles()?.forEach { copy(it, File(target, it.name)) }
                ?: error("Cannot list ${source.name}")
        } else {
            check(target.parentFile!!.mkdirs() || target.parentFile!!.isDirectory)
            source.inputStream().use { input ->
                FileOutputStream(target).use { output -> input.copyTo(output); output.fd.sync() }
            }
        }
    }
}
