package com.example.chatagent.feature.chat.performance

import com.example.chatagent.capability.ai.performance.PerformanceStage
import com.example.chatagent.capability.ai.performance.PipelinePerformance

import org.junit.Assert.*
import org.junit.Test

class PipelinePerformanceTest {
    @Test fun selectionWaitIsExcludedFromProcessingButIncludedInE2e() {
        var clock = 100L
        val recorder = PipelinePerformance { clock }
        val id = recorder.begin("chat", "test")
        recorder.phase(id, "search")
        clock = 150
        recorder.phase(id, "selection", waiting = true)
        clock = 1150
        recorder.phase(id, "answer")
        clock = 1200
        recorder.finish(id)
        val run = recorder.runs.value.single()
        assertEquals(1100L, run.elapsed(clock))
        assertEquals(1000L, run.waitingMs(clock))
        assertEquals(100L, run.processingMs(clock))
        clock = 9999
        assertEquals(1100L, run.elapsed(clock))
    }
    @Test fun lateCallbacksCannotAttachToNewRequestOrChangeFinishedRun() {
        var clock = 10L
        val recorder = PipelinePerformance { clock }
        val old = recorder.begin("chat", "old")
        clock = 20
        val new = recorder.begin("chat", "new")
        recorder.inference(old, PerformanceStage("late", 10, 25, inference = true, tokens = 3))
        assertEquals(new, recorder.active("chat"))
        assertTrue(recorder.runs.value.first { it.id == old }.stages.isEmpty())
        recorder.finish(new, "취소", 0)
        clock = 100
        recorder.finish(new)
        assertEquals("취소", recorder.runs.value.first().outcome)
        assertEquals(20L, recorder.runs.value.first().endedMs)
    }
    @Test fun nestedInferenceDoesNotDoubleCountElapsedTime() {
        var clock = 0L
        val recorder = PipelinePerformance { clock }
        val id = recorder.begin("graph", "test", "작업")
        recorder.phase(id, "classification")
        clock = 100
        recorder.inference(id, PerformanceStage("LLM", 20, 80, inference = true, tokens = 8))
        recorder.finish(id, units = 4)
        val run = recorder.runs.value.single()
        assertEquals(100L, run.processingMs(clock))
        assertEquals(4, run.units)
        assertEquals(8, run.stages.single { it.inference }.tokens)
    }
    @Test fun boundedHistoryKeepsChannelsIndependent() {
        val recorder = PipelinePerformance { 0L }
        val chat = recorder.begin("chat", "chat")
        val graph = recorder.begin("graph", "graph")
        assertEquals(chat, recorder.active("chat"))
        assertEquals(graph, recorder.active("graph"))
        repeat(25) { recorder.finish(recorder.begin("graph", "batch")) }
        assertEquals(20, recorder.runs.value.size)
    }
}
