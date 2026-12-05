package com.example.chatagent.feature.history

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModelStore
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chatagent.feature.history.data.HistoryRepository
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.presentation.HistoryMutationViewModel
import java.io.File
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class HistoryPhotoEditingTest {
    @Test fun pendingCopyIsCleanedWhenEditorClosesButSavedCopySurvives() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val repository = withContext(Dispatchers.IO) { HistoryRepository.getInstance(context) }
        val id = "photo-editor-test-${System.nanoTime()}"
        val original = File.createTempFile("editor-source", ".png", context.cacheDir)
        Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).also { bitmap ->
            bitmap.eraseColor(android.graphics.Color.RED)
            original.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
        val item = HistoryItem(id = id)
        repository.addRecord(item)
        val firstStore = ViewModelStore()
        val secondStore = ViewModelStore()
        var savedCopy: String? = null
        try {
            val first = withContext(Dispatchers.Main) {
                HistoryMutationViewModel(repository).also {
                    firstStore.put("editor", it)
                    it.processPhoto(context, Uri.fromFile(original), item)
                }
            }
            suspend fun awaitCopy(editor: HistoryMutationViewModel): String = withTimeout(10_000) {
                withContext(Dispatchers.Main) {
                    while (editor.screenState.isProcessingExistingPhoto) delay(20)
                    requireNotNull(editor.screenState.eyedropperRecordTarget).photoPath
                }
            }
            val discarded = awaitCopy(first)
            assertTrue(File(discarded).exists())
            withContext(Dispatchers.Main) { firstStore.clear() }
            assertFalse(File(discarded).exists())
            assertTrue(original.exists())

            val second = withContext(Dispatchers.Main) {
                HistoryMutationViewModel(repository).also {
                    secondStore.put("editor", it)
                    it.processPhoto(context, Uri.fromFile(original), item)
                }
            }
            savedCopy = awaitCopy(second)
            withContext(Dispatchers.Main) { second.savePhoto(item.copy(photoPath = savedCopy)) }
            withTimeout(10_000) {
                while (repository.records.value.single { it.id == id }.photoPath != savedCopy) delay(20)
            }
            withContext(Dispatchers.Main) { secondStore.clear() }
            assertTrue(File(requireNotNull(savedCopy)).exists())
        } finally {
            withContext(Dispatchers.Main) { firstStore.clear(); secondStore.clear() }
            repository.deleteRecord(id)
            savedCopy?.let { File(it).delete() }
            original.delete()
        }
    }
}
