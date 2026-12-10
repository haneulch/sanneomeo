package today.devlab.sanneomeo

import android.content.Intent
import android.location.LocationManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import java.io.ByteArrayOutputStream
import org.json.JSONObject

@Composable
private fun lookup(path: String): JSONObject {
    val data by
        produceState(JSONObject(), path) {
            value = JSONObject()
            if (Cloud.enabled && path.isNotEmpty())
                runCatching { Cloud.query(path) }.getOrNull()?.let { value = it }
        }
    return data
}

@Composable
fun MountainPhoto(v: TrailModel, m: JSONObject, height: Dp, thumbnail: Boolean = false) {
    val photo = lookup("photo?m=" + Uri.encode(m.s("ko")))
    val url = photo.s("image").replaceFirst("http://", "https://")
    Box(
        Modifier.fillMaxWidth().height(height).background(Subtle),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(R.drawable.ic_trail),
            null,
            Modifier.size(if (thumbnail) 24.dp else 42.dp),
            tint = Soft,
        )
        if (url.startsWith("https://")) {
            AsyncImage(
                model = url,
                contentDescription = null,
                modifier = Modifier.matchParentSize(),
                contentScale = ContentScale.Crop,
            )
            if (!thumbnail)
                Text(
                    v.t("photoCredit") + " " + photo.s("copyright"),
                    Modifier.align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .background(Color.Black.copy(alpha = .6f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 4.dp),
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    color = Color.White,
                )
        }
    }
}

fun openMap(ctx: android.content.Context, v: TrailModel, m: JSONObject) {
    val uri =
        Uri.parse("https://www.google.com/maps/search/")
            .buildUpon()
            .appendQueryParameter("api", "1")
            .appendQueryParameter("query", m.s("ko") + " " + m.s("en") + " South Korea")
            .build()
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
        .onFailure { v.notice = v.t("dMap") }
}

@Composable
private fun SafetyCell(label: String, value: String, modifier: Modifier) {
    Column(modifier.background(Subtle, RoundedCornerShape(12.dp)).padding(10.dp)) {
        Caption(label)
        Text(value, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Entries(v: TrailModel, title: String, source: String, lines: List<String>) {
    if (lines.isNotEmpty())
        Panel {
            Heading(v.t(title))
            lines.forEachIndexed { i, line ->
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(line, fontSize = 13.sp, lineHeight = 19.sp)
            }
            Caption(v.t(source))
        }
}

private fun JSONObject.line(vararg fields: String) =
    fields.map(::s).filter { it.isNotBlank() }.joinToString(" · ")

@Composable
fun Detail(v: TrailModel, m: JSONObject, back: () -> Unit, passport: () -> Unit) {
    val ctx = LocalContext.current
    val name = m.s("ko")
    val coordinate = "lat=" + m.s("lat") + "&lng=" + m.s("lng")
    val hasCoords = m.optDouble("lat") in 32.0..39.0 && m.optDouble("lng") in 124.0..132.0
    val nearby = lookup(if (hasCoords) "nearby?" + coordinate + "&lang=" + v.lang else "")
    val festivals = lookup(if (hasCoords) "festivals?" + coordinate + "&lang=" + v.lang else "")
    val safety = lookup(if (hasCoords) "safety?" + coordinate else "")
    val transit = lookup("transit?m=" + Uri.encode(name))
    val poi = lookup("poi?m=" + Uri.encode(name))
    val templeQuery = v.cat.getJSONObject("templeMap").optJSONObject(name)
    val temple =
        remember(name) {
            templeQuery?.let { q ->
                v.cat
                    .rows("temples")
                    .filter {
                        it.s("name").contains(q.s("q")) && it.s("addr").contains(q.s("addr"))
                    }
                    .maxByOrNull { it.s("history").length }
            }
        }
    TextButton(onClick = back, modifier = Modifier.padding(start = 12.dp)) {
        Text("‹ " + v.say("Back", "뒤로", "戻る", "返回"))
    }
    Column(Gutter, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            v.name(m),
            color = Ink,
            fontSize = 28.sp,
            lineHeight = 35.sp,
            fontWeight = FontWeight.Bold,
        )
        Caption(
            listOf(name.takeIf { it != v.name(m) }.orEmpty(), v.province(m), m.s("elev") + " m")
                .filter(String::isNotBlank)
                .joinToString(" · ")
        )
    }
    Box(Gutter.clip(RoundedCornerShape(15.dp))) { MountainPhoto(v, m, 144.dp) }
    Row(Gutter.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val stats =
            listOf(
                v.t("df_" + m.s("d")) to v.t(if (m.optBoolean("est")) "estimated" else "lblDiff"),
                (if (m.optBoolean("est")) "≈ " else "") + m.s("h") + " h" to v.t("stRound"),
                "≈ " + (m.optDouble("h") * 2) + " km" to v.t("stDist"),
            )
        stats.forEach { (value, label) ->
            Surface(Modifier.weight(1f), shape = RoundedCornerShape(14.dp), color = Subtle) {
                Column(
                    Modifier.padding(horizontal = 4.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(value, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Caption(label)
                }
            }
        }
    }
    if (hasCoords) VisitZone(v, m.optDouble("lat"), m.optDouble("lng"))
    else Box(Gutter) {
        Caption(v.say("Stamp zone coordinates unavailable.", "산의 기준 좌표가 없어 인증 구역을 표시할 수 없어요.",
            "基準座標がないため認証エリアを表示できません。", "缺少山峰坐标，无法显示验证区域。"))
    }
    VisitButton(v, m, passport)
    OutlinedButton(
        onClick = { openMap(ctx, v, m) },
        modifier = Gutter.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Text(v.t("dMap"))
    }
    Panel {
        Heading(v.t("pnSafety"))
        val unknown = v.say("Unavailable", "정보 없음", "情報なし", "暂无信息")
        val weather = safety.optJSONObject("weather")
        val alert =
            when (safety.optJSONObject("alert")?.s("type")) {
                "rain" -> v.t("sfAlertRain")
                "heat" -> v.t("sfAlertHeat")
                else -> if (weather == null) unknown else v.t("sfNone")
            }
        val season =
            when (safety.s("accessReason")) {
                "spring" -> v.t("sfSpring")
                "fall" -> v.t("sfFall")
                else -> ""
            }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SafetyCell(v.t("sfSunset"), safety.s("sunset").ifBlank { unknown }, Modifier.weight(1f))
            SafetyCell(
                v.t("sfAlert"),
                alert +
                    weather
                        ?.s("tempC")
                        ?.takeIf(String::isNotBlank)
                        ?.let { " · " + it + "°C" }
                        .orEmpty(),
                Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SafetyCell(v.t("sfAccess"), season.ifBlank { unknown }, Modifier.weight(1f))
            SafetyCell(v.t("sfEmg"), "119", Modifier.weight(1f))
        }
    }
    Entries(v, "pnPeaks", "poiSrc", poi.rows("peaks").map { it.line("name", "elev") })
    Entries(v, "pnTrailPoi", "poiSrc", poi.rows("features").map { it.line("name", "type") })
    val hub = transit.optJSONObject("hub")
    val trains =
        transit.rows("trains").map {
            it.line("dep", "arr", "type") +
                it.s("fare")
                    .takeIf { fare -> fare.isNotBlank() }
                    ?.let { fare -> " · ₩" + fare }
                    .orEmpty()
        }
    Entries(
        v,
        "pnTransit",
        "tagoSrc",
        if (trains.isEmpty() || hub == null) trains
        else listOf("Seoul → " + hub.s(if (v.lang == "ko") "ko" else "en")) + trains,
    )
    Entries(v, "pnTransit", "poiSrc", transit.rows("poi").map { it.line("name", "type") })
    Entries(v, "pnAfter", "nearbySrc", nearby.rows("food").map { it.line("title", "addr") })
    Entries(
        v,
        "pnFestival",
        "festSrc",
        festivals.rows("items").map {
            it.line("title", "start", "end") + " · " + it.s("distKm") + " km"
        },
    )
    Entries(v, "pnNearby", "nearbySrc", nearby.rows("items").map { it.line("title", "addr") })
    if (temple != null)
        Entries(
            v,
            "pnStory",
            "storySrc",
            listOf(temple.line("name", "founded"), temple.s("history")),
        )
}

@Composable
private fun VisitButton(v: TrailModel, m: JSONObject, passport: () -> Unit) {
    var checking by remember { mutableStateOf(false) }
    var ask by rememberSaveable { mutableStateOf(false) }
    var proof by remember { mutableStateOf<VisitObservation?>(null) }
    var pendingPhoto by rememberSaveable { mutableStateOf<String?>(null) }
    var note by rememberSaveable { mutableStateOf("") }
    var completing by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val already = v.has(m.s("ko"))
    val pending = v.isPending(m.s("ko"))
    val locate = gpsRequest { fix ->
        checking = false
        val observation = fix?.observation()
        if (observation == null) {
            if (completing) ask = true
            v.notice = when {
                !ctx.hasLocationPermission(true) -> v.say("Allow precise location in app settings to verify your visit.",
                    "방문을 인증하려면 앱 설정에서 정확한 위치를 허용해 주세요.", "訪問確認にはアプリ設定で正確な位置情報を許可してください。", "请在应用设置中允许精确位置以验证到访。")
                !ctx.getSystemService(LocationManager::class.java).isProviderEnabled(LocationManager.GPS_PROVIDER) ->
                    v.say("Turn on device location and try again.", "기기의 위치 기능을 켠 뒤 다시 시도해 주세요.",
                        "端末の位置情報をオンにして再試行してください。", "请开启设备定位后重试。")
                else -> v.say("Could not get an accurate GPS fix. Try again outdoors.", "정확한 GPS 신호를 받지 못했어요. 탁 트인 곳에서 다시 시도해 주세요.",
                    "正確なGPS信号を受信できませんでした。屋外で再試行してください。", "未能获取准确的 GPS 信号，请在开阔处重试。")
            }
        } else if (!observation.validFor(m, SystemClock.elapsedRealtimeNanos())) {
            if (completing) ask = true
            v.notice = v.invalidVisit(observation, m)
        } else if (completing) {
            v.collect(m, observation, pendingPhoto, note.trim())
        } else {
            proof = observation
            ask = true
        }
        completing = false
    }
    fun submit(photo: String?) {
        ask = false
        val current = proof
        proof = null
        if (current != null && current.validFor(m, SystemClock.elapsedRealtimeNanos())) v.collect(m, current, photo, note.trim())
        else {
            checking = true
            completing = true
            pendingPhoto = photo
            locate()
        }
    }
    val camera =
        rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
            if (bmp != null) {
                val bytes = ByteArrayOutputStream()
                if (bmp.compress(Bitmap.CompressFormat.JPEG, 82, bytes) && bytes.size() <= 180000)
                    pendingPhoto = Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
                else {
                    v.notice = v.t("photoSkip")
                }
            }
        }
    Button(
        onClick = {
            note = ""
            pendingPhoto = null
            checking = true
            locate()
        },
        enabled = !checking && !v.busy,
        modifier = Gutter.fillMaxWidth(),
    ) {
        if (checking || v.busy) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = LocalContentColor.current)
            Spacer(Modifier.width(8.dp))
        }
        Text(when {
            checking -> v.t("stampChecking")
            v.busy -> v.say("Saving stamp…", "스탬프 저장 중…", "スタンプを保存中…", "正在保存印章…")
            already || pending -> v.say("Verify another visit", "재방문 인증하기", "再訪問を認証", "验证再次到访")
            else -> v.say("Verify visit", "방문 인증하기", "訪問を認証", "验证到访")
        })
    }
    if (already || pending) TextButton(onClick = passport, modifier = Gutter.fillMaxWidth()) {
        Text(v.t("tbPassport"))
    }
    if (ask)
        AlertDialog(
            onDismissRequest = { ask = false; proof = null },
            title = { Text(v.say("Visit log", "방문 기록", "訪問記録", "到访记录")) },
            text = {
                Column {
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it.replace(Regex("[\\r\\n]+"), " ").take(160) },
                        label = { Text(v.say("Short note (optional)", "한 줄 메모 (선택)", "ひとこと（任意）", "一句话备注（可选）")) },
                        singleLine = true,
                    )
                    TextButton(onClick = {
                        runCatching { camera.launch(null) }.onFailure { v.notice = v.t("photoSkip") }
                    }) {
                        Text(if (pendingPhoto == null) v.t("photoTake")
                            else v.say("Retake photo", "사진 다시 찍기", "写真を撮り直す", "重新拍照"))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { submit(pendingPhoto) }) {
                Text(v.say("Save visit", "방문 기록 저장", "記録を保存", "保存记录"))
            } },
            dismissButton = { TextButton(onClick = { ask = false; proof = null }) { Text(v.t("shareClose")) } },
        )
}
