package com.example.chatagent.platform.ai.runtime

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chatagent.capability.ai.model.AndroidAiModelStore
import com.example.chatagent.feature.chat.application.EngineVisionTestRunner
import com.example.chatagent.feature.chat.application.gemmaVisionGgufModel
import com.example.chatagent.feature.chat.application.PhotoChatPrompt
import com.example.chatagent.capability.character.domain.CharacterCatalog
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class VisionTestImageCacheInstrumentedTest {
    @Test fun actualModelTokenizesOnePhotoWithMarkerInQuestion() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = AndroidAiModelStore(context)
        val model = gemmaVisionGgufModel(store.getAvailableModels())
        val projector = store.getProjectorFile()
        assumeTrue("격리 앱에 비전 모델과 mmproj가 필요합니다.",
            context.packageName.endsWith(".refactor") && model != null && projector != null)
        val source = File.createTempFile("vision-tokenize-", ".jpg", context.cacheDir)
        try {
            val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.RED)
            source.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            bitmap.recycle()
            // 사용자 문장에 예약 표기가 있어도 첨부 한 장의 위치만 토큰화해야 한다.
            val runner = EngineVisionTestRunner(LlamaEngineManager.getInstance(context))
            val result = withTimeout(120_000) {
                runner.run(requireNotNull(model), requireNotNull(projector), source,
                    PhotoChatPrompt("사진의 색을 한 단어로 답하세요. 참고 문자열: <__media__>"), null) {}
            }
            assertTrue("실제 모델 응답이 비어 있습니다.", result.text.isNotBlank())
        } finally {
            source.delete()
        }
    }

    @Test fun sharedCatPhotoGetsVisibleDetailWithoutAskingItsColor() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = AndroidAiModelStore(context)
        val model = gemmaVisionGgufModel(store.getAvailableModels())
        val projector = store.getProjectorFile()
        // 격리 앱의 files에 scikit-image 예제 chelsea.png를 넣어 실제 사진 공유를 검증한다.
        val photo = File(context.getExternalFilesDir(null), "chelsea.png")
        assumeTrue(context.packageName.endsWith(".refactor") && photo.isFile && model != null && projector != null)
        val prompt = PhotoChatPrompt("길 가다가 고양이를 만났어!", emptyList(),
            CharacterCatalog.resolve(CharacterCatalog.DEFAULT).stylePrompt)
        val answer = withTimeout(120_000) {
            EngineVisionTestRunner(LlamaEngineManager.getInstance(context))
                .run(requireNotNull(model), requireNotNull(projector), photo, prompt, null) {}.text
        }
        android.util.Log.i("PhotoGroundingTest", answer)
        assertTrue(answer, listOf("줄무늬", "줄무니", "얼룩", "갈색", "주황", "노란", "초록", "녹색", "연두", "황금", "수염", "분홍")
            .any(answer::contains))
        assertFalse(answer, Regex("(무슨|어떤|어느)\\s*(색|표정|무늬)").containsMatchIn(answer))
    }

    @Test fun copiedGalleryImageCanBeOpenedAsNativeFileDescriptor() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val source = File.createTempFile("vision-source-", ".jpg", context.cacheDir)
        var copied: File? = null
        try {
            val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.RED)
            source.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            bitmap.recycle()

            copied = VisionTestImageCache.copyFromGallery(context, Uri.fromFile(source))
            val path = copied.absolutePath
            assertTrue(path != source.absolutePath)
            context.contentResolver.openFileDescriptor(Uri.fromFile(copied), "r").use { descriptor ->
                assertTrue(descriptor != null && descriptor.statSize > 0L)
            }
            assertEquals(32, BitmapFactory.decodeFile(path).width)
        } finally {
            copied?.delete()
            source.delete()
        }
    }
}
