package com.example.chatagent.feature.walking.application

import android.content.Context
import android.net.Uri
import com.example.chatagent.feature.walking.domain.ActiveWalkPhoto
import com.example.chatagent.feature.walking.domain.DailyColorFind
import com.example.chatagent.feature.walking.domain.PhotoColorMatch
import com.example.chatagent.platform.location.LocationCaptureHelper
import com.example.chatagent.platform.map.theme.MapPaletteExtractor
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 산책 사진을 저장하고 위치·테마·오늘의 색상 판별 결과를 연결한다. */
object WalkPhotoProcessor {
    suspend fun process(
        context: Context,
        imageUri: Uri,
        capturePos: LatLng
    ): ActiveWalkPhoto? {
        val savedPath = MapPaletteExtractor.saveImageLocally(context, imageUri)
            ?: if (imageUri.scheme == "file") imageUri.path else null
        if (savedPath != null) {
            val theme = MapPaletteExtractor.extractMapTheme(savedPath)
            val address = LocationCaptureHelper.getAddress(context, capturePos.latitude, capturePos.longitude)
            val targetHex = DailyColorFind.refresh(context).hex
            val matched = withContext(Dispatchers.IO) {
                PhotoColorMatch.matches(savedPath, targetHex)
            }
            return ActiveWalkPhoto(
                imagePath = savedPath,
                position = capturePos,
                address = address,
                themeMapJson = theme?.mapStyleJson,
                accentColorHex = theme?.accentColorHex,
                colorFindTargetHex = targetHex,
                colorFindMatched = matched
            )
        }
        return null
    }
}
