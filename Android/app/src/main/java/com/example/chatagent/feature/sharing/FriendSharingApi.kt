package com.example.chatagent.feature.sharing

import android.content.Context
import android.os.SystemClock
import android.util.AtomicFile
import android.util.Base64
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.walking.domain.LiveWalkFix
import com.google.android.gms.maps.model.LatLng
import com.walkmate.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class WalkFriend(val id: String, val name: String)
internal data class FriendInvite(val code: String, val expiresAt: Long)
data class SharedWalk(val id: String, val ownerId: String, val timestamp: Long, val meters: Double, val seconds: Long)
data class FriendLocation(val friend: WalkFriend, val position: LatLng, val validUntilElapsed: Long)
internal data class LocationSnapshot(val cursor: String, val locations: List<FriendLocation>)
internal class SharingError(val status: Int, message: String) : IOException(message)

internal interface LiveLocationPublisher {
    suspend fun open(friend: WalkFriend): String
    suspend fun publish(session: String, fix: LiveWalkFix)
    suspend fun close(session: String)
}

private fun JSONObject.friend() = WalkFriend(getString("id"), getString("name"))
private fun <T> JSONArray.objects(map: (JSONObject) -> T) = List(length()) { map(getJSONObject(it)) }

private val HistoryItem.savedPosition: LatLng?
    get() {
        val lat = latitude ?: return null
        val lng = longitude ?: return null
        return if (lat in -90.0..90.0 && lng in -180.0..180.0) LatLng(lat, lng) else null
    }

internal val HistoryItem.canShareMovement: Boolean
    get() = isWalkRecord || routePoints.isNotEmpty() || savedPosition != null

/** 친구에게 동의한 경로·요약만 전송한다. 구버전 좌표도 순서와 양 끝점을 유지한다. */
internal fun HistoryItem.sharedPayload(): JSONObject {
    val points = JSONArray()
    val route = routePoints.ifEmpty { listOfNotNull(savedPosition) }
    val count = minOf(route.size, MAX_SHARED_POINTS)
    repeat(count) { index ->
        val source = if (count <= 1) 0 else (index.toLong() * route.lastIndex / (count - 1)).toInt()
        val point = route[source]
        points.put(JSONArray().put(point.latitude).put(point.longitude))
    }
    return JSONObject().put("timestamp", timestamp).put("meters", walkDistanceMeters.toDouble())
        .put("seconds", walkDurationSeconds).put("points", points)
}

private const val MAX_SHARED_POINTS = 8192

internal class FriendSharingApi(context: Context, endpoint: String) : LiveLocationPublisher {
    private val base = endpoint.trim().toHttpUrlOrNull()?.takeIf { url ->
        (url.isHttps || (BuildConfig.DEBUG && url.host == "127.0.0.1")) &&
            url.username.isEmpty() && url.password.isEmpty() && url.query == null && url.fragment == null
    }
    val configured get() = base != null
    // 설치별 비밀키는 자동 백업·기기 이전에서 제외하고, 서버 주소가 바뀌면 다른 키를 사용한다.
    private val identityFile = AtomicFile(File(context.noBackupFilesDir,
        "walk-friend-${UUID.nameUUIDFromBytes(base.toString().toByteArray())}.json"))
    var needsNewProfile = false
        private set
    @Volatile private var identity = try {
        JSONObject(identityFile.readFully().toString(Charsets.UTF_8))
    } catch (_: FileNotFoundException) { JSONObject() }
    catch (_: JSONException) {
        needsNewProfile = true
        JSONObject()
    } catch (_: IOException) {
        needsNewProfile = true
        JSONObject()
    }
    private val registration = Mutex()
    private val _profile = MutableStateFlow(identity.optJSONObject("profile")?.let {
        if (it.optString("id").isNotBlank() && it.optString("name").isNotBlank() && identity.has("token")) it.friend() else null
    })
    val profile = _profile.asStateFlow()
    private val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .connectTimeout(5, TimeUnit.SECONDS).readTimeout(28, TimeUnit.SECONDS).build()

    private fun saveIdentity(value: JSONObject) {
        val stream = identityFile.startWrite()
        try {
            stream.write(value.toString().toByteArray())
            identityFile.finishWrite(stream)
            identity = value
        } catch (failure: IOException) {
            identityFile.failWrite(stream)
            throw failure
        }
    }

    suspend fun register(name: String) = withContext(Dispatchers.IO) {
        registration.withLock {
            if (!identity.has("token")) {
                val bytes = ByteArray(32).also(SecureRandom()::nextBytes)
                val token = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
                saveIdentity(JSONObject().put("token", token))
            }
            // Persist the credential first so a lost registration response can be retried.
            val registered = request("POST", "profiles", JSONObject().put("name", name.trim()))
            saveIdentity(JSONObject().put("token", identity.getString("token")).put("profile", registered))
            needsNewProfile = false
            _profile.value = registered.friend()
        }
    }

    suspend fun friends() = request("GET", "friends").getJSONArray("friends").objects { it.friend() }
    suspend fun invite(): FriendInvite = request("POST", "invites").let {
        FriendInvite(it.getString("code"), it.getLong("expiresAt"))
    }
    suspend fun accept(code: String) { request("POST", "invites/accept", JSONObject().put("code", code.trim())) }
    suspend fun remove(friend: WalkFriend) { request("DELETE", "friends/${friend.id}") }

    suspend fun walks(friend: WalkFriend) = request("GET", "friends/${friend.id}/walks").getJSONArray("walks").objects {
        SharedWalk(it.getString("id"), it.getString("ownerId"), it.getLong("timestamp"), it.getDouble("meters"), it.getLong("seconds"))
    }

    suspend fun share(friend: WalkFriend, record: HistoryItem) = withContext(Dispatchers.IO) {
        // Legacy local IDs may contain path characters. A stable key also makes sharing retries idempotent.
        val id = UUID.nameUUIDFromBytes(record.id.toByteArray())
        request("PUT", "friends/${friend.id}/walks/sent/$id", record.sharedPayload())
        Unit
    }

    suspend fun revoke(friend: WalkFriend, walk: SharedWalk) {
        request("DELETE", "friends/${friend.id}/walks/sent/${walk.id}")
    }

    suspend fun route(friend: WalkFriend, walk: SharedWalk): List<LatLng> = withContext(Dispatchers.Default) {
        val direction = if (walk.ownerId == friend.id) "received" else "sent"
        val points = request("GET", "friends/${friend.id}/walks/$direction/${walk.id}").getJSONArray("points")
        List(points.length()) { index -> points.getJSONArray(index).let { LatLng(it.getDouble(0), it.getDouble(1)) } }
    }

    override suspend fun open(friend: WalkFriend): String = request("POST", "friends/${friend.id}/live")
        .optString("session").ifEmpty { throw IOException("위치 공유 세션 응답을 읽을 수 없습니다.") }
    override suspend fun publish(session: String, fix: LiveWalkFix) {
        request("PUT", "live/$session", JSONObject().put("lat", fix.position.latitude)
            .put("lng", fix.position.longitude).put("recordedAt", fix.recordedAtMillis))
    }
    override suspend fun close(session: String) { request("DELETE", "live/$session") }

    suspend fun locations(since: String?): LocationSnapshot {
        val response = request("GET", "live", since = since)
        val serverTime = response.getLong("serverTime")
        val elapsed = SystemClock.elapsedRealtime()
        return LocationSnapshot(response.getString("cursor"), response.getJSONArray("locations").objects {
            FriendLocation(WalkFriend(it.getString("friendId"), it.getString("name")),
                LatLng(it.getDouble("lat"), it.getDouble("lng")), elapsed + (it.getLong("expiresAt") - serverTime))
        })
    }

    private suspend fun request(method: String, path: String, data: JSONObject? = null, since: String? = null): JSONObject {
        val url = (base ?: throw IOException("걷기 공유 서버 주소를 설정해 주세요.")).newBuilder()
            .addPathSegment("v1").addPathSegments(path).apply { if (since != null) addQueryParameter("since", since) }.build()
        val body = if (method == "POST" || method == "PUT")
            (data?.toString() ?: "{}").toRequestBody("application/json".toMediaType()) else null
        val token = identity.optString("token").ifEmpty { throw IOException("먼저 공유 프로필을 만들어 주세요.") }
        val call = client.newCall(Request.Builder().url(url).header("Authorization", "Bearer $token").method(method, body).build())
        call.timeout().timeout(if (since == null) 8L else 28L, TimeUnit.SECONDS)
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)
                override fun onResponse(call: Call, response: Response) {
                    try {
                        val value = response.use {
                            val raw = it.body?.string().orEmpty()
                            if (!it.isSuccessful) {
                                // 서버를 다시 구성한 경우에도 앱 데이터를 지우지 않고 기기를 재등록한다.
                                if (it.code == 401) _profile.value = null
                                val message = runCatching { JSONObject(raw).getString("message") }.getOrNull()
                                throw SharingError(it.code, message ?: "공유 서버 오류 (${it.code})")
                            }
                            if (raw.isBlank()) JSONObject() else JSONObject(raw)
                        }
                        continuation.resume(value)
                    } catch (failure: Exception) {
                        continuation.resumeWithException(if (failure is IOException) failure else IOException("공유 서버 응답 오류", failure))
                    }
                }
            })
        }
    }
}
