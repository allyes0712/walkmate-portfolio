package com.example.chatagent.platform.map.engine

import android.os.Build
import com.walkmate.BuildConfig

/** Kakao Maps ships an ARM64 native library and requires a registered app key. */
internal fun kakaoMapUnavailableReason(): String? = when {
    Build.SUPPORTED_ABIS.firstOrNull() != "arm64-v8a" -> "실시간 카카오 지도는 ARM64 기기에서 사용할 수 있습니다."
    BuildConfig.KAKAO_NATIVE_APP_KEY.isBlank() -> "실시간 지도를 사용하려면 카카오 네이티브 앱 키를 설정해 주세요."
    else -> null
}
