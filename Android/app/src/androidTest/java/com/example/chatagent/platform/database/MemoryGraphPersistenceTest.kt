package com.example.chatagent.platform.database

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chatagent.feature.memory.data.AiMemoryRepository
import com.example.chatagent.feature.memory.classification.MemoryTopicPair
import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import com.example.chatagent.feature.memory.data.db.MemoryClaimRelationEntity
import com.example.chatagent.feature.memory.data.db.MemoryTopicAssignmentEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MemoryGraphPersistenceTest {
    @Test fun fullTopicReplacementClearsOnlyDerivedGraphData() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val dao = db.aiMemoryDao()
            val repo = AiMemoryRepository(db)
            dao.insertAtomicClaim(AtomicClaimEntity("a", "message-a", null, null,
                "치즈를 좋아한다", "", "치즈", "[]", null, "preference", 1L))
            dao.insertTopicAssignments(listOf(MemoryTopicAssignmentEntity("a", "FOOD", "음식", "old", "기존", 1L)))
            dao.insertProfileEntries(listOf(com.example.chatagent.feature.memory.data.db.ProfileEntryEntity(
                "profile", "FOOD", "음식", "old", "기존", "preference", "치즈", "치즈를 좋아한다",
                "active", "[\"a\"]", 1L, 1L)))
            repo.replaceClaimRelationsForTopic("FOOD", "old", emptyList(), "old-snapshot")

            repo.replaceGraphTopicAssignments(mapOf("a" to listOf(MemoryTopicPair(
                "FOOD", "음식", "cheese", "치즈"))))

            assertEquals("cheese", dao.getTopicAssignments().single().l2Key)
            assertEquals("치즈를 좋아한다", dao.getAllAtomicClaims().single().expression)
            assertEquals("profile", dao.getProfileEntries().single().id)
            assertTrue(repo.getGraphStates().isEmpty())
            assertTrue(repo.getClaimRelations().isEmpty())
        } finally { db.close() }
    }

    @Test fun mergedL2AliasesFutureAssignmentsAndRelationsAreDurable() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val dao = db.aiMemoryDao()
            val repo = AiMemoryRepository(db)
            listOf("a", "b", "c").forEach { id ->
                dao.insertAtomicClaim(AtomicClaimEntity(id, "message-$id", null, null,
                    id, id, "취업 준비", "[]", null, "current", 1L))
            }
            dao.insertTopicAssignments(listOf(
                MemoryTopicAssignmentEntity("a", "WORK", "업무", "취준", "취준", 1L),
                MemoryTopicAssignmentEntity("b", "WORK", "업무", "취업준비", "취업 준비", 1L)))

            repo.mergeL2Topics("WORK", "취업준비", "취업 준비",
                listOf("취준" to "취준", "취업준비" to "취업 준비"))
            repo.replaceTopicAssignments("c", listOf(MemoryTopicPair("WORK", "업무", "취준", "취준")))
            assertEquals(setOf("취업준비"), dao.getTopicAssignments().map { it.l2Key }.toSet())
            assertEquals("취업준비", repo.getTopicAliases().single { it.aliasKey == "취준" }.canonicalKey)

            repo.replaceClaimRelationsForTopic("WORK", "취업준비", listOf(
                MemoryClaimRelationEntity("WORK", "취업준비", "b", "a", "REFINES", 2L)), "fingerprint")
            assertEquals("REFINES", repo.getClaimRelations().single().relationType)
            assertEquals("fingerprint", repo.getGraphStates().single().inputFingerprint)
            repo.deleteAllExtractedMemory()
            assertTrue(repo.getClaimRelations().isEmpty())
            assertTrue(repo.getTopicAliases().isEmpty())
            assertTrue(repo.getGraphStates().isEmpty())
        } finally { db.close() }
    }
}
