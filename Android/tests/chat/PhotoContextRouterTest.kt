package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.context.PhotoContextRouter
import com.example.chatagent.feature.chat.domain.ChatMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhotoContextRouterTest {
    private val photo = "content://photos/cat"
    private val conversation = listOf(
        ChatMessage(text = "길에서 고양이를 봤어", isUser = true, photoUri = photo),
        ChatMessage(text = "갈색 줄무늬가 있네", isUser = false, photoUri = photo)
    )

    @Test fun explicitAttachmentWinsAndFollowUpsReuseIt() {
        assertEquals("new", PhotoContextRouter.resolve("내일 날씨", "new", photo, conversation))
        for (question in listOf("", "왼쪽은?", "고양이는?", "이 사진에 어울리는 음악 추천해줘")) {
            assertEquals(question, photo, PhotoContextRouter.resolve(question, null, photo, conversation))
        }
    }

    @Test fun unrelatedRequestLeavesPhotoAndOnlyExplicitReturnRestoresIt() {
        for (question in listOf("내일 산책 코스 추천해줘", "사진 말고 다른 이야기 하자", "오늘 뭐 먹지?", "잠이 안 와")) {
            assertNull(question, PhotoContextRouter.resolve(question, null, photo, conversation))
        }
        val afterSwitch = conversation + ChatMessage(text = "내일 날씨는?", isUser = true)
        assertNull(PhotoContextRouter.resolve("왼쪽은?", null, null, afterSwitch))
        assertEquals(photo, PhotoContextRouter.resolve("아까 그 사진 다시 봐줘", null, null, afterSwitch))
        assertNull(PhotoContextRouter.resolve("아까 사진은?", null, null, emptyList()))
    }
}
