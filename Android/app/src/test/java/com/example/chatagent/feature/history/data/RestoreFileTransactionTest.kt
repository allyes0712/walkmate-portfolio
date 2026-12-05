package com.example.chatagent.feature.history.data

import com.example.chatagent.feature.history.data.backup.RestoreFileTransaction
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RestoreFileTransactionTest {
    @get:Rule val temporary = TemporaryFolder()
    private fun file(name: String, value: String) = File(temporary.root, name).apply { writeText(value) }

    @Test fun failedValidationRestoresDatabaseWalAndAbsentPreferences() {
        val database = file("db", "old")
        val wal = file("wal", "uncheckpointed data")
        val preferences = File(temporary.root, "new-preferences")
        val journal = File(temporary.root, "journal")
        val tx = RestoreFileTransaction(journal, listOf(database, wal, preferences))
        try {
            tx.execute(listOf(file("incoming", "new"), File(temporary.root, "absent"), file("prefs", "new prefs"))) {
                error("Schema mismatch")
            }
            fail()
        } catch (_: IllegalStateException) { }
        assertEquals("old", database.readText())
        assertEquals("uncheckpointed data", wal.readText())
        assertFalse(preferences.exists())
        assertFalse(journal.exists())
    }

    @Test fun processDeathAfterEachReplacementIsRecoverable() {
        for (crashAt in 0..2) {
            val directory = temporary.newFolder()
            val targets = (0..2).map { File(directory, "target$it").apply { writeText("old$it") } }
            val sources = (0..2).map { File(directory, "source$it").apply { writeText("new$it") } }
            val journal = File(directory, "journal")
            try {
                RestoreFileTransaction(journal, targets) { if (it == crashAt) throw SimulatedProcessDeath() }
                    .execute(sources) {}
            } catch (_: SimulatedProcessDeath) { }
            assertEquals(RestoreFileTransaction.Recovery.ROLLED_BACK, RestoreFileTransaction(journal, targets).recover())
            targets.forEachIndexed { i, file -> assertEquals("old$i", file.readText()) }
        }
    }

    @Test fun interruptedRollbackCanBeRetriedWithoutLosingOriginals() {
        val target = file("target", "old")
        val journal = File(temporary.root, "journal")
        try {
            RestoreFileTransaction(journal, listOf(target)) { throw SimulatedProcessDeath() }
                .execute(listOf(file("source", "new"))) {}
        } catch (_: SimulatedProcessDeath) { }
        target.delete() // A second death happened after deleting the replacement, before copying the original.
        RestoreFileTransaction(journal, listOf(target)).recover()
        assertEquals("old", target.readText())
    }

    @Test fun committedRestoreIsNotRolledBackOnRestart() {
        val target = file("target", "old")
        val journal = File(temporary.root, "journal")
        RestoreFileTransaction(journal, listOf(target)).execute(listOf(file("source", "new"))) {}
        val restarted = RestoreFileTransaction(journal, listOf(target))
        assertEquals(RestoreFileTransaction.Recovery.COMMITTED, restarted.recover())
        assertEquals("new", target.readText())
        restarted.finish()
        assertFalse(journal.exists())
    }

    private class SimulatedProcessDeath : Error()
}
