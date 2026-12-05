package com.example.chatagent.feature.history

import com.example.chatagent.capability.music.CapturedMedia
import com.example.chatagent.feature.history.data.*
import com.example.chatagent.feature.history.data.backup.HistoryBackupArchive
import com.example.chatagent.feature.history.data.maintenance.HistoryWeatherEnricher
import com.example.chatagent.feature.history.data.storage.HistoryJsonCodec
import com.example.chatagent.feature.history.data.storage.HistoryJsonStorage
import com.example.chatagent.feature.history.data.storage.JsonHistoryRecordStore
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.domain.RoutePointTiming
import com.example.chatagent.feature.history.domain.RouteSubRoute
import com.example.chatagent.platform.weather.WeatherInfo
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

private class MemoryJson(var json: String? = null) : HistoryJsonStorage {
    var fail = false
    override fun read() = json
    override fun write(json: String) { check(!fail); this.json = json }
}

@OptIn(ExperimentalCoroutinesApi::class)
class HistoryPersistenceTest {
    @org.junit.Rule @JvmField val temporary = org.junit.rules.TemporaryFolder()
    private fun archive(json: String): java.io.InputStream {
        val bytes = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(bytes).use { zip ->
            zip.putNextEntry(java.util.zip.ZipEntry("photos/photo.jpg")); zip.write(byteArrayOf(1, 2, 3)); zip.closeEntry()
            zip.putNextEntry(java.util.zip.ZipEntry("records.json")); zip.write(json.toByteArray()); zip.closeEntry()
        }
        return bytes.toByteArray().inputStream()
    }

    @Test fun zipRestoreRemapsPhotosWithoutOverwritingExistingFile() {
        val photos = temporary.newFolder("photos")
        val existing = java.io.File(photos, "photo.jpg").apply { writeText("keep") }
        val store = JsonHistoryRecordStore(MemoryJson())
        val json = HistoryJsonCodec().encode(listOf(HistoryItem(id = "one", photoPath = "/old/photo.jpg")))
        val result = HistoryBackupArchive().restore(archive(json), photos, java.io.File(temporary.root, "staging"), store, true)
        assertEquals(1, result.restoredPhotos)
        assertEquals("keep", existing.readText())
        assertArrayEquals(byteArrayOf(1, 2, 3), java.io.File(store.records.value.single().photoPath!!).readBytes())
        assertFalse(java.io.File(temporary.root, "staging").exists())
    }

    @Test fun malformedZipJsonNeverOverwritesLivePhotosOrRecords() {
        val photos = temporary.newFolder("photos")
        val existing = java.io.File(photos, "photo.jpg").apply { writeText("keep") }
        val store = JsonHistoryRecordStore(MemoryJson())
        store.addRecord(HistoryItem(id = "existing"))
        assertTrue(runCatching { HistoryBackupArchive().restore(archive("broken"), photos, java.io.File(temporary.root, "staging"), store, true) }.isFailure)
        assertEquals("keep", existing.readText())
        assertEquals("existing", store.records.value.single().id)
        assertEquals(1, photos.listFiles()!!.size)
    }

    @Test fun malformedNestedArraysAreRejectedRatherThanSilentlyDropped() {
        assertTrue(runCatching { HistoryJsonCodec().decode("""[{"playlist":"broken"}]""") }.isFailure)
        assertTrue(runCatching { HistoryJsonCodec().decode("""[{"routePoints":["broken"]}]""") }.isFailure)
    }

    @Test fun codecPreservesPersistedFieldsAndRepresentativeTie() {
        val codec = HistoryJsonCodec()
        val track = CapturedMedia(title = "first", artist = "artist", album = "album", appName = "player",
            sourcePackage = "package", artworkUrl = "/photos/art.jpg", externalTrackId = 42,
            collectionId = 10, trackViewUrl = "track", previewUrl = "preview", genre = "genre",
            releaseDate = "date", metadataSource = "ITUNES", durationMs = 123456, playCount = 3)
        val item = HistoryItem(id = "one", timestamp = 1000, note = "메모", latitude = 37.0, longitude = 127.0,
            locationAddress = "서울", photoPath = "/photos/one.jpg", themeMapJson = "{}", accentColorHex = "#123456",
            colorFindTargetHex = "#F05A69", colorFindMatched = false,
            isWalkRecord = true, walkDurationSeconds = 60, walkDistanceMeters = 42f,
            walkStepCount = 123L,
            weather = "맑음", temperature = 20f, humidity = 50f,
            mediaTitle = "first", mediaArtist = "artist", mediaAppName = "player",
            playlist = listOf(track, track.copy(title = "second")))
        val restored = codec.decode(codec.encode(listOf(item))).single()
        assertEquals(item, restored)
        assertEquals("first", restored.mediaTitle)
    }

    @Test fun legacyMediaAndRouteAliasesStillDecode() {
        val restored = HistoryJsonCodec().decode("""[{"id":"legacy","timestamp":1,"mediaTitle":"song","mediaArtist":"artist"}]""").single()
        assertEquals("song", restored.playlist.single().title)
        assertNull(restored.playlist.single().durationMs)
        assertNull(restored.colorFindMatched)
        assertNull(restored.walkStepCount)
    }

    @Test fun codecPreservesRoutePointSpeedAndLeavesLegacyPointUntimed() {
        val codec = HistoryJsonCodec()
        val timed = HistoryItem(
            id = "timed",
            routePoints = listOf(com.google.android.gms.maps.model.LatLng(37.0, 127.0),
                com.google.android.gms.maps.model.LatLng(37.001, 127.001)),
            routePointTimings = listOf(RoutePointTiming(1_700_000_000_000L, 123_456L, 1.4f, 4.5f),
                RoutePointTiming(1_700_000_060_000L, 183_456L, 1.6f, 4.0f)),
            subRoutes = listOf(RouteSubRoute("slow", 0.0, 1.0,
                1_700_000_000_000L, 1_700_000_060_000L, 1, 0)),
            isWalkRecord = true
        )
        assertEquals(timed, codec.decode(codec.encode(listOf(timed))).single())

        val legacy = codec.decode(
            """[{"id":"legacy-route","routePoints":[{"lat":37.0,"lng":127.0}]}]"""
        ).single()
        assertEquals(listOf(null), legacy.routePointTimings)

        val previouslyTimed = codec.decode(
            """[{"id":"old-timing","routePoints":[{"lat":37.0,"lng":127.0,"recordedAtEpochMs":1000,"elapsedRealtimeMs":500}]}]"""
        ).single()
        assertEquals(listOf(RoutePointTiming(1000L, 500L)), previouslyTimed.routePointTimings)
    }

    @Test fun corruptSourceIsNotSeededOrOverwritten() {
        val raw = MemoryJson("broken")
        var seeded = false
        val store = JsonHistoryRecordStore(raw, seed = { seeded = true; emptyList() })
        assertNotNull(store.loadError.value)
        assertFalse(seeded)
        assertTrue(runCatching { store.clearAll() }.isFailure)
        assertEquals("broken", raw.json)
    }

    @Test fun clearAllDoesNotSeedOnRestart() {
        val raw = MemoryJson()
        var seeds = 0
        val seed = { seeds++; listOf(HistoryItem(id = "seed")) }
        JsonHistoryRecordStore(raw, seed = seed).clearAll()
        assertTrue(JsonHistoryRecordStore(raw, seed = seed).records.value.isEmpty())
        assertEquals(1, seeds)
    }

    @Test fun mergeKeepsExistingAndOverwriteReplaces() {
        val store = JsonHistoryRecordStore(MemoryJson())
        store.addRecord(HistoryItem(id = "one", note = "keep"))
        store.importRecords(listOf(HistoryItem(id = "one", note = "incoming"), HistoryItem(id = "two")), false)
        assertEquals(listOf("two", "one"), store.records.value.map { it.id })
        assertEquals("keep", store.records.value.last().note)
        store.importRecords(listOf(HistoryItem(id = "three")), true)
        assertEquals("three", store.records.value.single().id)
    }

    @Test fun failedWriteDoesNotPublishAndDuplicatesAreRejected() {
        val raw = MemoryJson()
        val store = JsonHistoryRecordStore(raw)
        raw.fail = true
        assertTrue(runCatching { store.addRecord(HistoryItem(id = "one")) }.isFailure)
        assertTrue(store.records.value.isEmpty())
        raw.fail = false
        assertTrue(runCatching { store.importRecords(listOf(HistoryItem(id = "one"), HistoryItem(id = "one")), true) }.isFailure)
    }

    @Test fun patchUsesLatestAndDoesNotResurrectDeletedRecord() {
        val store = JsonHistoryRecordStore(MemoryJson())
        store.addRecord(HistoryItem(id = "one"))
        store.updateRecord("one") { it.copy(note = "edited") }
        store.updateRecord("one") { it.copy(photoPath = "photo") }
        assertEquals("edited", store.records.value.single().note)
        store.deleteRecord("one")
        store.updateRecord("one") { it.copy(note = "late") }
        assertTrue(store.records.value.isEmpty())
    }

    @Test fun weatherPreservesConcurrentMemoAndPhotoEdits() = runTest {
        val store = JsonHistoryRecordStore(MemoryJson())
        store.addRecord(HistoryItem(id = "one", timestamp = 1000, latitude = 37.0, longitude = 127.0))
        val response = CompletableDeferred<WeatherInfo?>()
        val weather = HistoryWeatherEnricher(store, backgroundScope, fetch = { response.await() }, configured = { true })
        weather.refresh(); runCurrent()
        store.updateRecord("one") { it.copy(note = "edited", photoPath = "photo") }
        response.complete(WeatherInfo("맑음", 20f)); runCurrent()
        val item = store.records.value.single()
        assertEquals("edited", item.note); assertEquals("photo", item.photoPath); assertEquals("맑음", item.weather)
    }

    @Test fun weatherDoesNotApplyToChangedCoordinates() = runTest {
        val store = JsonHistoryRecordStore(MemoryJson())
        store.addRecord(HistoryItem(id = "one", timestamp = 1000, latitude = 37.0, longitude = 127.0))
        val response = CompletableDeferred<WeatherInfo?>()
        HistoryWeatherEnricher(store, backgroundScope, fetch = { response.await() }, configured = { true }).enrich("one")
        runCurrent(); store.updateRecord("one") { it.copy(latitude = 35.0) }
        response.complete(WeatherInfo("맑음", 20f)); runCurrent()
        assertNull(store.records.value.single().weather)
    }

}
