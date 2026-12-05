package com.example.chatagent.feature.memory.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.chatagent.feature.memory.application.MemoryRuntime
import com.example.chatagent.feature.memory.application.cleanMemoryGraph
import com.example.chatagent.feature.memory.application.processNextPendingExtraction
import com.example.chatagent.feature.memory.application.processPendingMemoryUpdates
import com.example.chatagent.feature.memory.application.rebuildMemoryGraphFromAtomic
import com.example.chatagent.feature.memory.application.reclassifyMemoryProfiles
import com.example.chatagent.feature.memory.application.reclassifyMemoryTopics
import com.example.chatagent.feature.memory.application.refreshMemoryInspector
import com.example.chatagent.feature.memory.application.refreshMemoryProfiles
import com.example.chatagent.feature.memory.application.retryFailedMemoryUpdates

/** UI adapter only. Work is owned by the application runtime, not this screen. */
class MemoryManagementViewModel(private val runtime: MemoryRuntime) : ViewModel() {
    val uiState = runtime.uiState
    fun refresh() = runtime.refreshMemoryInspector()
    fun processPending() = runtime.processPendingMemoryUpdates()
    fun processNext() = runtime.processNextPendingExtraction()
    fun cleanGraph() = runtime.cleanMemoryGraph()
    fun rebuildGraph() = runtime.rebuildMemoryGraphFromAtomic()
    fun refreshProfiles() = runtime.refreshMemoryProfiles()
    fun reclassifyProfiles() = runtime.reclassifyMemoryProfiles()
    fun reclassifyTopics() = runtime.reclassifyMemoryTopics()
    fun retryFailed() = runtime.retryFailedMemoryUpdates()
    fun deleteExtractedMemory() = runtime.deleteExtractedMemory()

    companion object {
        fun factory(runtime: MemoryRuntime) = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass == MemoryManagementViewModel::class.java)
                @Suppress("UNCHECKED_CAST")
                return MemoryManagementViewModel(runtime) as T
            }
        }
    }
}
