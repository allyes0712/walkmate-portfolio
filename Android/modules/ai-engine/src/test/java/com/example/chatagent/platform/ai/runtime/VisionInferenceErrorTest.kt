package com.example.chatagent.platform.ai.runtime

import org.junit.Assert.assertEquals
import org.junit.Test

/** Engine-level error classification remains testable without the app module. */
class VisionInferenceErrorTest {
    @Test fun distinguishesUnreadableImageFromUnsupportedVision() {
        assertEquals(
            VisionInferenceFailure.IMAGE_PATH_DELIVERY_FAILURE,
            VisionInferenceError.classify("Failed to open image FD: permission denied")
        )
        assertEquals(
            VisionInferenceFailure.VISION_UNSUPPORTED,
            VisionInferenceError.classify("model does not support vision / missing mmproj")
        )
        assertEquals(
            VisionInferenceFailure.IMAGE_INFERENCE_FAILURE,
            VisionInferenceError.classify("native inference failed")
        )
    }
}
