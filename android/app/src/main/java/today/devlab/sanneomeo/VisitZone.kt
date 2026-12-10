package today.devlab.sanneomeo

import android.Manifest
import android.content.Intent
import android.location.Location
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import java.text.NumberFormat
import kotlin.math.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun VisitZone(v: TrailModel, lat: Double, lng: Double) {
    val ctx = LocalContext.current
    val activity = LocalActivity.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var fix by remember { mutableStateOf<Location?>(null) }
    var permitted by remember { mutableStateOf(ctx.hasLocationPermission(false)) }
    var checking by remember { mutableStateOf(false) }
    var needsSettings by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        needsSettings = !granted && activity?.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION) == false
        refresh++
    }
    LaunchedEffect(lifecycle, refresh) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            permitted = ctx.hasLocationPermission(false)
            fix = null
            checking = false
            if (permitted) {
                while (isActive) {
                    checking = true
                    fix = ctx.foregroundFix(precise = false)
                    checking = false
                    delay(60000)
                }
            }
        }
    }
    Panel {
        val radius = TrailGps.VISIT_RADIUS_KM
        Heading(v.say("Stamp zone", "스탬프 인증 구역", "スタンプ認証エリア", "印章验证区域"))
        Caption(v.say("Within $radius km of the mountain reference point", "산 기준점 반경 ${radius}km",
            "山の基準点から半径${radius}km", "以山峰参考点为中心，半径 ${radius} 公里"))
        ZoneMap(v, lat, lng, fix)
        val point = fix
        when {
            point != null -> Text(zoneDistanceLabel(v, point, lat, lng))
            checking -> Caption(v.t("stampChecking"))
            else -> {
                if (permitted) Caption(v.say("Location unavailable.", "현재 위치를 확인할 수 없어요.", "現在地を取得できません。", "无法获取当前位置。"))
                TextButton(onClick = {
                    when {
                        permitted -> refresh++
                        needsSettings -> ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)))
                        else -> permission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    }
                }) {
                    Text(if (needsSettings && !permitted) v.say("Location settings", "위치 권한 설정", "位置情報の設定", "定位权限设置")
                         else v.say("Check distance from my location", "내 위치에서 거리 확인", "現在地からの距離を確認", "查看距当前位置的距离"))
                }
            }
        }
    }
}

private fun zoneDistanceLabel(v: TrailModel, fix: Location, lat: Double, lng: Double): String {
    val gap = TrailGps.distance(fix.latitude, fix.longitude, lat, lng) - TrailGps.VISIT_RADIUS_KM
    if (!fix.hasAccuracy() || abs(gap) <= fix.accuracy / 1000.0)
        return v.say("Location accuracy is too low to tell which side of the boundary you’re on.",
            "위치 오차 때문에 인증 구역 안팎을 구분하기 어려워요.", "位置情報の誤差によりエリア内外を判別できません。", "受定位误差影响，暂时无法判断是否在区域内。")
    if (gap < 0) return v.say("Inside the stamp zone", "현재 위치는 인증 구역 안이에요.", "現在地は認証エリア内です。", "当前位置在验证区域内。")
    val distance = if (gap < 1) "${(gap * 1000).roundToInt()} m"
        else NumberFormat.getNumberInstance().apply { maximumFractionDigits = 1 }.format(gap) + " km"
    return v.say("About $distance straight to the zone", "인증 구역까지 직선거리 약 $distance",
        "認証エリアまでの直線距離は約 $distance", "距验证区域的直线距离约 $distance")
}

private const val ZOOM = 11
private const val WORLD_TILES = 1 shl ZOOM
private fun tileX(lng: Double) = (lng + 180) / 360 * WORLD_TILES
private fun tileY(lat: Double) = (1 - asinh(tan(Math.toRadians(lat.coerceIn(-85.05, 85.05)))) / PI) / 2 * WORLD_TILES

@Composable
private fun ZoneMap(v: TrailModel, lat: Double, lng: Double, fix: Location?) {
    val ctx = LocalContext.current
    val uri = LocalUriHandler.current
    val centerTileX = tileX(lng)
    val centerTileY = tileY(lat)
    val radiusTiles = TrailGps.VISIT_RADIUS_KM * WORLD_TILES / (2 * PI * 6371 * cos(Math.toRadians(lat)))
    BoxWithConstraints(Modifier.fillMaxWidth().height(204.dp).clip(RoundedCornerShape(12.dp)).background(Subtle)) {
        val tileSize = (minOf(maxWidth, maxHeight) * .36f) / radiusTiles.toFloat()
        val halfWidthTiles = maxWidth / tileSize / 2
        val halfHeightTiles = maxHeight / tileSize / 2
        var tileLoadFailed = false
        for (x in floor(centerTileX - halfWidthTiles).toInt() until ceil(centerTileX + halfWidthTiles).toInt()) {
            for (y in floor(centerTileY - halfHeightTiles).toInt() until ceil(centerTileY + halfHeightTiles).toInt()) {
                val request = remember(ctx, x, y) {
                    ImageRequest.Builder(ctx).data("https://tile.openstreetmap.org/$ZOOM/$x/$y.png")
                        .setHeader("User-Agent", "Sanneomeo/${BuildConfig.VERSION_NAME} (+https://github.com/haneulch/sanneomeo)")
                        .size(256, 256).build()
                }
                val painter = rememberAsyncImagePainter(request)
                if (painter.state is AsyncImagePainter.State.Error) tileLoadFailed = true
                Canvas(Modifier.matchParentSize()) {
                    val side = tileSize.toPx()
                    translate(center.x + ((x - centerTileX) * side).toFloat(), center.y + ((y - centerTileY) * side).toFloat()) {
                        with(painter) { draw(Size(side + 0.5f, side + 0.5f)) }
                    }
                }
            }
        }
        Canvas(Modifier.matchParentSize()) {
            val side = tileSize.toPx()
            val radius = (radiusTiles * side).toFloat()
            drawCircle(PineGreen.copy(alpha = .18f), radius)
            drawCircle(PineGreen, radius, style = Stroke(2.dp.toPx()))
            drawCircle(Color.White, 5.dp.toPx())
            drawCircle(PineGreen, 3.dp.toPx())
            fix?.let {
                val position = center + Offset(((tileX(it.longitude) - centerTileX) * side).toFloat(), ((tileY(it.latitude) - centerTileY) * side).toFloat())
                drawCircle(Color.White, 6.dp.toPx(), position)
                drawCircle(Color(0xff2463a7), 4.dp.toPx(), position)
            }
        }
        if (tileLoadFailed) Text(v.say("Map tiles unavailable", "배경 지도를 불러올 수 없어요", "背景地図を取得できません", "无法加载底图"),
            Modifier.align(Alignment.TopStart).background(Color.White).padding(horizontal = 4.dp), color = Color.Black, fontSize = 12.sp)
        Text("© OpenStreetMap contributors", Modifier.align(Alignment.BottomEnd).background(Color.White)
            .clickable { uri.openUri("https://www.openstreetmap.org/copyright") }.padding(horizontal = 5.dp),
            color = Color.DarkGray, fontSize = 11.sp, lineHeight = 16.sp)
    }
}
