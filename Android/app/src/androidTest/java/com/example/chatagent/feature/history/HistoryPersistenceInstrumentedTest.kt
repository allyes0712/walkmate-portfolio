package com.example.chatagent.feature.history

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.chatagent.feature.history.data.storage.HistoryJsonCodec
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HistoryPersistenceInstrumentedTest {

    @Test fun routeAliasesAndOrderSurviveJsonRoundTrip() {
        val codec = HistoryJsonCodec()
        val original = codec.decode("""[{"id":"route","timestamp":1,"routePoints":[{"latitude":37.1,"longitude":127.2},{"lat":37.3,"lng":127.4}]}]""")
        assertEquals(listOf(LatLng(37.1, 127.2), LatLng(37.3, 127.4)), original.single().routePoints)
        assertEquals(original, codec.decode(codec.encode(original)))
    }

}
