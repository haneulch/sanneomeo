package today.devlab.sanneomeo

import android.app.Application
import android.content.SharedPreferences
import android.net.Uri
import android.util.Base64
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.ExistingWorkPolicy
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.TimeZone
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

fun JSONArray.rows() = (0 until length()).mapNotNull { optJSONObject(it) }

fun JSONObject.rows(key: String) = optJSONArray(key)?.rows().orEmpty()

fun JSONObject.s(key: String) = optString(key).takeUnless { it == "null" }.orEmpty()

val languages = listOf("en", "ko", "ja", "zh")
val difficulties = listOf("easy", "mod", "hard")
val interests = listOf("chipGranite", "chipTemple", "chipFoliage", "chipSea", "chipSpring")

object TrailGps {
    const val VISIT_RADIUS_KM = 5

    fun distance(lat: Double, lng: Double, targetLat: Double, targetLng: Double): Double {
        val a =
            sin(Math.toRadians(lat - targetLat) / 2).pow(2) +
                cos(Math.toRadians(lat)) *
                    cos(Math.toRadians(targetLat)) *
                    sin(Math.toRadians(lng - targetLng) / 2).pow(2)
        return 12742 * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }

    fun valid(
        lat: Double,
        lng: Double,
        targetLat: Double,
        targetLng: Double,
        accuracy: Double,
        ageMs: Long,
        gps: Boolean,
        mock: Boolean,
    ): Boolean =
        gps &&
            !mock &&
            ageMs in 0..60000 &&
            accuracy > 0 &&
            accuracy <= 100 &&
            lat in -90.0..90.0 &&
            lng in -180.0..180.0 &&
            targetLat in 32.0..39.0 &&
            targetLng in 124.0..132.0 &&
            distance(lat, lng, targetLat, targetLng) + accuracy / 1000 <= VISIT_RADIUS_KM
}

@Suppress("DEPRECATION")
class TrailModel(app: Application) : AndroidViewModel(app) {
    private val uploads = (app as TrailApplication).uploads
    private val prefs = uploads.records
    private val secure = uploads.secure
    private val session get() = uploads.session
    val account get() = uploads.owner ?: "guest"
    private val lock = uploads.lock
    val cat = app.assets.open("trail.json").bufferedReader().use { JSONObject(it.readText()) }
    var mountains by
        mutableStateOf(
            prefs.getString("catalog", null)?.let(::JSONArray)?.rows() ?: cat.rows("mountains")
        )
    var lang by mutableStateOf("en")
    var diff by mutableIntStateOf(1)
    var duration by mutableIntStateOf(1)
    var likes by mutableStateOf(setOf("chipGranite", "chipTemple"))
    var done by mutableStateOf(false)
    var signed by mutableStateOf(session != null)
    var display by mutableStateOf("")
    var stamps by mutableStateOf(listOf<JSONObject>())
    var notice by mutableStateOf("")
    var busy by mutableStateOf(false)
    var syncing by mutableStateOf(false)

    var visits by mutableStateOf(listOf<JSONObject>())
        private set
    var pendingVisits by mutableStateOf(listOf<JSONObject>())
        private set
    private val stampListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        viewModelScope.launch {
            if (key == "pending:$account" || key == "stamps:$account") readStamps()
        }
    }

    private fun readStamps() {
        val confirmed = uploads.outbox.confirmed(account)
        val confirmedKeys = confirmed.mapTo(mutableSetOf()) { it.visitKey() }
        val queue = if (signed) uploads.outbox.pending(account) else emptyList()
        pendingVisits = queue.filterNot { it.visitKey() in confirmedKeys }
        visits = confirmed.sortedWith(compareBy({ it.s("date").take(10) }, { it.s("visitId") }))
        stamps = visits.distinctBy { it.s("mountain") }
    }

    override fun onCleared() {
        prefs.unregisterOnSharedPreferenceChangeListener(stampListener)
        secure.unregisterOnSharedPreferenceChangeListener(stampListener)
        super.onCleared()
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(stampListener)
        secure.registerOnSharedPreferenceChangeListener(stampListener)
        restore()
        if (Cloud.enabled)
            viewModelScope.launch {
                runCatching { Cloud.query("mountains") }
                    .getOrNull()
                    ?.let {
                        if (it.s("source") == "live" && it.rows("items").isNotEmpty()) {
                            mountains = it.rows("items")
                            prefs
                                .edit()
                                .putString("catalog", it.getJSONArray("items").toString())
                                .apply()
                        }
                    }
            }
        if (signed) sync()
    }

    private fun defaults() =
        JSONObject()
            .put("lang", "en")
            .put("diff", 1)
            .put("duration", 1)
            .put("likes", JSONArray(listOf("chipGranite", "chipTemple")))
            .put("done", false)

    private fun applyTaste(p: JSONObject) {
        lang = p.s("lang").takeIf { it in languages } ?: "en"
        diff = p.optInt("diff", 1).coerceIn(0, 2)
        duration = p.optInt("duration", 1).coerceIn(0, 2)
        val arr = p.optJSONArray("likes") ?: JSONArray()
        likes = (0 until arr.length()).map { arr.optString(it) }.filter { it in interests }.toSet()
        done = p.optBoolean("done")
    }

    private fun taste() =
        JSONObject()
            .put("lang", lang)
            .put("diff", diff)
            .put("duration", duration)
            .put("likes", JSONArray(likes.toList()))
            .put("done", done)

    private fun restore() {
        signed = session != null
        display =
            session
                ?.optJSONObject("user")
                ?.let {
                    it.optJSONObject("user_metadata")?.s("full_name")?.ifBlank { null }
                        ?: it.s("email")
                }
                .orEmpty()
        applyTaste(prefs.getString("taste:$account", null)?.let(::JSONObject) ?: defaults())
        readStamps()
    }

    private fun saveStamps(value: List<JSONObject>) {
        val confirmed = value.distinctBy { it.visitKey() }
        prefs.edit().putString("stamps:$account", JSONArray(confirmed).toString()).apply()
        readStamps()
    }

    fun saveTaste() {
        prefs
            .edit()
            .putString("taste:$account", taste().toString())
            .putBoolean("dirty:$account", true)
            .apply()
        if (signed) sync()
    }

    fun t(key: String) = cat.getJSONObject("strings").getJSONObject(lang).s(key)

    fun say(en: String, ko: String, ja: String, zh: String) =
        listOf(en, ko, ja, zh)[languages.indexOf(lang)]

    fun province(m: JSONObject) =
        cat.getJSONObject("provinces").optJSONObject(m.s("prov"))?.s(lang)?.ifBlank { null }
            ?: m.s("prov")

    fun has(m: String) = stamps.any { it.s("mountain") == m }

    fun score(m: JSONObject): Int {
        val d = abs(difficulties.indexOf(m.s("d")) - diff)
        val h = m.optDouble("h")
        val bucket = if (h <= 3.5) 0 else if (h <= 5) 1 else 2
        val score =
            (if (d == 0) 40 else if (d == 1) 15 else 0) +
                (if (bucket == duration) 20 else 0) +
                (if ("chipTemple" in likes && m.optBoolean("temple")) 25 else 0) +
                (m.s("ko").firstOrNull()?.code ?: 0) % 7
        return min(97, 70 + (score / 3.0).roundToInt())
    }

    fun invalidVisit(observation: VisitObservation, mountain: JSONObject): String {
        if (observation.mock) return say("Use your device’s real GPS location to collect a stamp.",
            "모의 위치로는 스탬프를 받을 수 없어요. 기기의 실제 GPS 위치로 다시 시도해 주세요.",
            "模擬位置ではスタンプを取得できません。端末の実際のGPS位置で再試行してください。",
            "模拟位置无法获得印章，请使用设备的真实 GPS 位置重试。")
        val distance = TrailGps.distance(observation.lat, observation.lng, mountain.optDouble("lat"), mountain.optDouble("lng"))
        if (distance.isFinite() && distance > TrailGps.VISIT_RADIUS_KM) {
            val km = java.text.NumberFormat.getNumberInstance().apply { maximumFractionDigits = 1 }.format(distance)
            return say("You are about $km km from this mountain. Try again within 5 km.",
                "이 산의 기준점에서 약 ${km}km 떨어져 있어요. 5km 이내에서 다시 시도해 주세요.",
                "山の基準点まで約${km}kmです。5km以内で再試行してください。", "距该山的参考点约 ${km} 公里，请在 5 公里范围内重试。")
        }
        return say(
            "Visit could not be verified. Use precise GPS within 5 km of the mountain.",
            "방문을 인증하지 못했습니다. 산에서 5km 이내에서 정밀 GPS로 다시 시도해 주세요.",
            "訪問を確認できません。山から5km以内で正確なGPSを使ってください。",
            "无法验证到访。请在山峰5公里内使用精确GPS重试。",
        )
    }

    fun name(m: JSONObject): String {
        val ko = m.s("ko")
        val translated = m.s(lang).takeIf { it.isNotBlank() && it != ko }
        return if (lang == "ko") ko else translated ?: m.s("en").ifBlank { ko }
    }

    fun offline() =
        say(
            "Cloud connection is not configured.",
            "운영 서버 연결 설정이 필요합니다.",
            "クラウド接続の設定が必要です。",
            "尚未配置云连接。",
        )

    private fun failed() =
        say(
            "Could not sync. Please retry.",
            "동기화하지 못했습니다. 다시 시도해 주세요.",
            "同期できませんでした。再試行してください。",
            "同步失败，请重试。",
        )

    private fun encoded(b: ByteArray) =
        Base64.encodeToString(b, Base64.NO_WRAP or Base64.NO_PADDING or Base64.URL_SAFE)

    fun begin(): Uri? {
        if (!Cloud.enabled) {
            notice = offline()
            return null
        }
        val verifier = encoded(ByteArray(48).apply { SecureRandom().nextBytes(this) })
        secure
            .edit()
            .putString("pkce", verifier)
            .putLong("pkceAt", System.currentTimeMillis())
            .commit()
        return Cloud.authorize(
            encoded(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        )
    }

    fun callback(uri: Uri?) {
        if (
            uri?.scheme != "today.devlab.sanneomeo" || uri.host != "auth" || uri.path != "/callback"
        )
            return
        val verifier = secure.getString("pkce", null) ?: return
        val age = System.currentTimeMillis() - secure.getLong("pkceAt", 0)
        secure.edit().remove("pkce").remove("pkceAt").apply()
        val code = uri.getQueryParameter("code")
        if (code.isNullOrBlank() || age !in 0..900000) {
            notice = failed()
            return
        }
        viewModelScope.launch {
            lock.withLock {
                runCatching {
                        val initial = taste()
                        val s =
                            Cloud.request(
                                "/auth/v1/token?grant_type=pkce",
                                "POST",
                                JSONObject().put("auth_code", code).put("code_verifier", verifier),
                            )
                        uploads.setSession(s)
                        restore()
                        uploads.resume(account, ExistingWorkPolicy.APPEND_OR_REPLACE)
                        if (
                            !prefs.contains("taste:$account") &&
                                s.getJSONObject("user")
                                    .optJSONObject("user_metadata")
                                    ?.optJSONObject("trail") == null
                        ) {
                            applyTaste(initial)
                            prefs
                                .edit()
                                .putString("taste:$account", initial.toString())
                                .putBoolean("dirty:$account", true)
                                .apply()
                        }
                        syncLocked()
                    }
                    .onFailure { notice = failed() }
            }
        }
    }

    fun logout() {
        viewModelScope.launch {
            lock.withLock {
                val previous = session
                secure.edit().remove("pkce").commit()
                uploads.setSession(null)
                restore()
                runCatching {
                    Cloud.request(
                        "/auth/v1/logout?scope=local",
                        "POST",
                        token = previous?.s("access_token"),
                    )
                }
            }
        }
    }

    fun deleteAccount() {
        if (!signed || busy) return
        val owner = account
        busy = true
        viewModelScope.launch {
            lock.withLock {
                try {
                    if (owner != account) return@withLock
                    Cloud.deleteAccount(uploads.token())
                    uploads.outbox.clear(owner)
                    prefs
                        .edit()
                        .remove("taste:$owner")
                        .remove("dirty:$owner")
                        .remove("stamps:$owner")
                        .apply()
                    secure.edit().remove("pkce").commit()
                    uploads.setSession(null)
                    restore()
                } catch (_: Exception) {
                    notice = failed()
                } finally {
                    busy = false
                }
            }
        }
    }

    private suspend fun syncLocked() {
        if (!signed) return
        val jwt = uploads.token()
        if (prefs.getBoolean("dirty:$account", false)) {
            val snapshot = taste().toString()
            Cloud.request(
                "/auth/v1/user",
                "PUT",
                JSONObject().put("data", JSONObject().put("trail", JSONObject(snapshot))),
                jwt,
            )
            if (taste().toString() == snapshot)
                prefs.edit().putBoolean("dirty:$account", false).apply()
        } else {
            val user = Cloud.request("/auth/v1/user", token = jwt)
            user
                .optJSONObject("user_metadata")
                ?.optJSONObject("trail")
                ?.takeIf { !prefs.getBoolean("dirty:$account", false) }
                ?.let {
                    applyTaste(it)
                    prefs.edit().putString("taste:$account", it.toString()).apply()
                }
        }
        val passport = Cloud.passport(jwt)
        val local = uploads.outbox.confirmed(account).associateBy { it.visitKey() }
        val remote = passport.rows(if (passport.has("visits")) "visits" else "stamps")
        for (row in remote) {
            val cached = local[row.visitKey()] ?: continue
            if (cached.has("note")) row.put("note", cached.s("note")).put("hasPhoto", cached.optBoolean("hasPhoto"))
        }
        saveStamps(remote)
    }

    fun sync() {
        if (signed) uploads.resume(account)
        viewModelScope.launch {
            lock.withLock {
                syncing = true
                try {
                    syncLocked()
                } catch (_: Exception) {
                    notice = failed()
                } finally {
                    syncing = false
                }
            }
        }
    }

    fun collect(m: JSONObject, observation: VisitObservation, photo: String?, note: String = "") {
        val name = m.s("ko")
        if (busy) return
        val checkedAt = System.currentTimeMillis()
        if (!observation.validFor(m, android.os.SystemClock.elapsedRealtimeNanos())) {
            notice = invalidVisit(observation, m)
            return
        }
        val owner = account
        busy = true
        viewModelScope.launch {
            lock.withLock {
                try {
                    if (owner != account) return@withLock
                    val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
                    formatter.timeZone = TimeZone.getTimeZone("Asia/Seoul")
                    val date = formatter.format(Date(observation.time))
                    val key = "${observation.time}-${java.util.UUID.randomUUID()}"
                    val record = JSONObject().put("mountain", name).put("date", date).put("visitId", key)
                        .put("note", note).put("hasPhoto", photo != null)
                    if (signed) {
                        val proof = observation.payload().put("mountain", name).put("checkedAt", checkedAt).put("account", owner)
                            .put("visitId", key).put("note", note)
                        if (photo != null) proof.put("photo", photo)
                        withContext(Dispatchers.IO) {
                            uploads.schedule(owner, key, ExistingWorkPolicy.APPEND_OR_REPLACE).result.get()
                            uploads.outbox.enqueue(owner, proof, date)
                        }
                        readStamps()
                        notice = pendingLabel()
                    } else {
                        val editor = prefs.edit().putString("stamps:guest", JSONArray(visits + record).toString())
                        if (photo != null) editor.putString("photo:guest:$key", photo)
                        withContext(Dispatchers.IO) { check(editor.commit()) }
                        readStamps()
                        notice = say("Visit saved", "방문 기록을 저장했어요.", "訪問を記録しました。", "到访记录已保存。")
                    }
                } catch (_: Exception) {
                    notice = failed()
                } finally {
                    busy = false
                }
            }
        }
    }

    fun pendingLabel() = say("Saved on device · Sync pending", "기기에 저장됨 · 동기화 대기", "端末に保存済み・同期待ち", "已存到设备 · 等待同步")
    fun isPending(name: String) = pendingVisits.any { it.s("mountain") == name && !it.optBoolean("rejected") }

    suspend fun visitDetails(owner: String, row: JSONObject): JSONObject = lock.withLock {
        check(owner == account)
        val key = row.visitKey()
        val pending = if (signed) uploads.outbox.proof(owner, key) else null
        when {
            pending != null -> JSONObject().put("note", row.s("note")).put("photo", pending.s("photo"))
            !signed -> JSONObject().put("note", row.s("note")).put("photo", prefs.getString("photo:guest:$key", ""))
            row.optBoolean("rejected") || (row.has("note") && !row.optBoolean("hasPhoto")) -> row
            else -> Cloud.record(uploads.token(), row)
        }
    }
}
