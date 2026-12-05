package com.example.chatagent

import android.app.Application
import android.util.Log
import com.example.chatagent.feature.history.data.backup.FullBackupArchive
import com.example.chatagent.feature.walking.domain.DailyColorFind
import com.example.chatagent.platform.map.engine.kakaoMapUnavailableReason
import com.kakao.vectormap.KakaoMapSdk
import com.walkmate.BuildConfig

class ChatAgentApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        runCatching { FullBackupArchive.applyPendingRestore(this) }
            .onFailure {
                com.example.chatagent.platform.database.AppDatabaseProvider.startupFailure = it
                Log.e("ChatAgentApplication", "Pending full restore failed", it)
            }
        DailyColorFind.refresh(this)
        if (kakaoMapUnavailableReason() == null) {
            KakaoMapSdk.init(this, BuildConfig.KAKAO_NATIVE_APP_KEY)
        }
    }
}
