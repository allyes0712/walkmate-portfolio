package com.example.chatagent.platform.ai.runtime

/** Error categories reported by the native vision inference adapter. */
enum class VisionInferenceFailure(val logCode: String) {
    IMAGE_PATH_DELIVERY_FAILURE("IMAGE_PATH_DELIVERY_FAILURE"),
    VISION_UNSUPPORTED("VISION_UNSUPPORTED"),
    IMAGE_INFERENCE_FAILURE("IMAGE_INFERENCE_FAILURE")
}

object VisionInferenceError {
    fun classify(message: String): VisionInferenceFailure {
        val normalized = message.lowercase()
        return when {
            listOf("vision", "multimodal", "mmproj", "mtmd", "clip model", "not support image", "image input not supported")
                .any(normalized::contains) -> VisionInferenceFailure.VISION_UNSUPPORTED
            listOf("open image", "image fd", "image_fds", "image path", "no such file", "permission denied",
                "decode image", "invalid image", "load image")
                .any(normalized::contains) -> VisionInferenceFailure.IMAGE_PATH_DELIVERY_FAILURE
            else -> VisionInferenceFailure.IMAGE_INFERENCE_FAILURE
        }
    }
}
