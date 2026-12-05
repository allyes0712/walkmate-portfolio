package com.example.chatagent.feature.memory

import com.example.chatagent.feature.memory.profile.RelevantProfileSelector
import com.example.chatagent.feature.memory.profile.MemoryCandidateScore
import com.example.chatagent.feature.memory.data.db.ProfileEntryEntity
import com.example.chatagent.feature.memory.retrieval.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class HierarchySearchPolicyTest {
    private fun entry(id: String) = ProfileEntryEntity(id,"","","","","none","",id,"active","[]",1L,1L)
    private fun vector(score: Double) = floatArrayOf(score.toFloat(), kotlin.math.sqrt(1-score*score).toFloat())

    @Test fun triggersOnlyForWeakOrAmbiguousResults() {
        assertNull(HierarchySearchPolicy.trigger(listOf(.8,.5)))
        assertNotNull(HierarchySearchPolicy.trigger(listOf(.8,.78)))
        assertNotNull(HierarchySearchPolicy.trigger(listOf(.45,.1)))
        assertNull(HierarchySearchPolicy.trigger(emptyList()))
    }

    @Test fun reranksCloseFactsButCannotLiftBelowFloorAndSkipsConfidentHierarchyCalls() = runTest {
        RelevantProfileSelector.clearEmbeddingCache()
        val entries = listOf(entry("cat"),entry("flower"),entry("low"))
        val paths = entries.associate { it.id to listOf(MemoryTopicPath("장소",it.id,it.id)) }
        var rows = emptyList<MemoryCandidateScore>()
        val selected = RelevantProfileSelector.select("query",entries,2,"hierarchy-test",
            { floatArrayOf(1f,0f) }, { text -> vector(when(text) {
                "cat" -> .43; "flower" -> .44; "low" -> .39
                "장소 / flower" -> .1; else -> .9
            }) }, includeHistoricalFacts=true, onCandidates={rows=it},topicPaths=paths,
            mode=MemorySearchMode.CONDITIONAL_HIERARCHY)
        assertEquals("cat", selected.first().id)
        assertFalse(selected.any { it.id=="low" })
        assertTrue(rows.first().hierarchyScore!! > .8)
        var topicCalls=0
        RelevantProfileSelector.select("query",entries.take(2),2,"confident-test",
            { floatArrayOf(1f,0f) }, { text ->
                if (" / " in text) topicCalls++
                vector(if(text=="cat") .9 else .5)
            }, includeHistoricalFacts=true,topicPaths=paths,mode=MemorySearchMode.CONDITIONAL_HIERARCHY)
        assertEquals(0,topicCalls)
    }

    @Test fun l2BaselineOnlySearchesBestIndexedTopic() = runTest {
        val entries=listOf(entry("cat"),entry("flower"),entry("unclassified"))
        val paths=mapOf("cat" to listOf(MemoryTopicPath("장소","고양이","cat")),
            "flower" to listOf(MemoryTopicPath("장소","꽃","flower")))
        val documents=mutableListOf<String>()
        val selected=RelevantProfileSelector.select("query",entries,2,"l2-baseline",
            {floatArrayOf(1f,0f)}, { text -> documents+=text; vector(if(text=="꽃") .1 else .9) },
            includeHistoricalFacts=true,topicPaths=paths,mode=MemorySearchMode.L2_INDEX)
        assertEquals(listOf("cat"),selected.map{it.id})
        assertFalse("flower" in documents)
        assertFalse("unclassified" in documents)
    }
}
