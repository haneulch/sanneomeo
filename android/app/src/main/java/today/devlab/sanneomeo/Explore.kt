package today.devlab.sanneomeo

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.location.Location
import androidx.activity.compose.LocalActivity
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable
fun gpsRequest(precise: Boolean = true, onResult: (Location?) -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val result by rememberUpdatedState(onResult)
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    val measure = {
        job?.cancel()
        job = scope.launch { result(ctx.foregroundFix(precise)) }
    }
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (ctx.hasLocationPermission(precise)) measure() else result(null)
        }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && job?.isActive == true) {
                job?.cancel()
                result(null)
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            job?.cancel()
        }
    }
    return {
        if (ctx.hasLocationPermission(precise)) measure()
        else
            permission.launch(
                if (precise) arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
                else arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION)
            )
    }
}

@Composable
private fun HomeBar(v: TrailModel) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Gutter.fillMaxWidth().heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            "산너머",
            color = Ink,
            fontSize = 19.sp,
            lineHeight = 25.sp,
            fontWeight = FontWeight.ExtraBold,
        )
        Box {
            TextButton(onClick = { menu = true }) {
                Text(v.lang.uppercase() + " ▾", color = Soft, fontSize = 13.sp)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                v.cat.rows("languages").forEachIndexed { i, l ->
                    DropdownMenuItem(
                        text = { Text(l.s("name")) },
                        onClick = {
                            v.lang = languages[i]
                            v.saveTaste()
                            menu = false
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun Onboarding(v: TrailModel, editing: Boolean, back: () -> Unit, finish: () -> Unit) {
    var difficulty by rememberSaveable { mutableIntStateOf(v.diff) }
    var duration by rememberSaveable { mutableIntStateOf(v.duration) }
    var likes by rememberSaveable { mutableStateOf(v.likes.toList()) }
    HomeBar(v)
    Column(Gutter, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            v.t("obTitle"),
            color = Ink,
            fontSize = 27.sp,
            lineHeight = 34.sp,
            fontWeight = FontWeight.Bold,
        )
        Caption(v.t("obSub"))
    }
    Column(Gutter.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Heading(v.t("obQ1"))
        (1..3).forEach { n ->
            val selected = difficulty == n - 1
            Surface(
                onClick = { difficulty = n - 1 },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                border =
                    BorderStroke(
                        1.dp,
                        if (selected) Action else MaterialTheme.colorScheme.outlineVariant,
                    ),
                color = if (selected) Subtle else MaterialTheme.colorScheme.surface,
            ) {
                Row(
                    Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            v.t("obD" + n),
                            fontSize = 14.sp,
                            lineHeight = 18.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Caption(v.t("obD" + n + "s"))
                    }
                    if (selected) Text("✓", color = Action, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
    Column(Gutter.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Heading(v.t("obQ2"))
        Choices((1..3).map { v.t("obT" + it) }, { it == duration }) { duration = it }
    }
    Column(Gutter.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Heading(v.t("obQ3"))
        Choices(interests.map(v::t), { interests[it] in likes }) {
            val k = interests[it]
            likes = if (k in likes) likes - k else likes + k
        }
    }
    val save = {
        v.diff = difficulty
        v.duration = duration
        v.likes = likes.toSet()
        finish()
    }
    Button(onClick = save, modifier = Gutter.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
        Text(v.t(if (editing) "obSave" else "obCta"))
    }
    TextButton(onClick = if (editing) back else save, modifier = Modifier.fillMaxWidth()) {
        Text(v.t(if (editing) "obBack" else "obSkip"))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Discover(v: TrailModel, edit: () -> Unit, open: (String) -> Unit, passport: () -> Unit) {
    HomeBar(v)
    val month = Calendar.getInstance(TimeZone.getTimeZone("Asia/Seoul")).get(Calendar.MONTH) + 1
    val fallback =
        v.cat.getJSONObject("seasons").optJSONArray(month.toString())?.rows()
            ?: v.cat.rows("defaultSeason")
    val season by
        produceState(fallback, v.lang, month) {
            value = fallback
            if (Cloud.enabled)
                runCatching { Cloud.query("seasonal?lang=" + v.lang).rows("items") }
                    .getOrNull()
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { value = it }
        }
    val catalog = v.mountains + v.cat.rows("mountains")
    val seasonal =
        season.mapNotNull { pick ->
            catalog.find { it.s("en") == pick.s("mountain") }?.let { it to pick }
        }
    var allSeasonal by rememberSaveable { mutableStateOf(false) }
    if (seasonal.isNotEmpty()) {
        Section(v.t("nowTitle"))
        Column(Gutter.fillMaxWidth()) {
            val visible = if (allSeasonal) seasonal else seasonal.take(2)
            visible.forEachIndexed { index, (m, pick) ->
                Row(
                    Modifier.fillMaxWidth().clickable { open(m.s("ko")) }.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        Modifier.size(if (index == 0) 72.dp else 54.dp)
                            .clip(RoundedCornerShape(13.dp))
                    ) {
                        MountainPhoto(v, m, if (index == 0) 72.dp else 54.dp, thumbnail = true)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            pick.getJSONObject("title").s(v.lang),
                            fontSize = if (index == 0) 18.sp else 16.sp,
                            lineHeight = 23.sp,
                            fontWeight = FontWeight.Bold,
                            color = Ink,
                        )
                        Caption(v.name(m) + " · " + pick.getJSONObject("tag").s(v.lang))
                    }
                    Text("›", fontSize = 20.sp, color = Soft)
                }
            }
            if (seasonal.size > 2)
                TextButton(
                    onClick = { allSeasonal = !allSeasonal },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.textButtonColors(contentColor = Soft),
                ) {
                    Text(
                        if (allSeasonal) v.say("Show less", "접기", "閉じる", "收起")
                        else v.say("See all", "모두 보기", "すべて見る", "查看全部") + " (" + seasonal.size + ")"
                    )
                }
        }
    }
    SectionDivider()
    Row(
        Gutter.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Heading(v.t("recTitle"))
            Caption(
                (listOf(v.t("df_" + difficulties[v.diff])) +
                        interests.filter { it in v.likes }.map(v::t))
                    .joinToString(" · ")
            )
        }
        TextButton(onClick = edit) { Text(v.t("tasteEdit"), fontSize = 14.sp) }
    }
    val famous = setOf("설악산", "북한산", "지리산", "한라산", "무등산")
    v.mountains
        .filterNot { it.s("ko") in famous }
        .sortedByDescending(v::score)
        .take(3)
        .forEach { m ->
            Row(
                Gutter.fillMaxWidth().clickable { open(m.s("ko")) }.padding(vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(v.name(m), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Ink)
                    Caption(
                        listOf(v.province(m), v.t("df_" + m.s("d")), m.s("h") + " h")
                            .joinToString(" · ")
                    )
                }
                Text(
                    v.score(m).toString() + "% " + v.t("matchWord"),
                    color = Soft,
                    fontSize = 12.sp,
                )
                Text("›", color = Soft)
            }
        }
    SectionDivider()
    Row(
        Gutter.fillMaxWidth().clickable(onClick = passport).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(painterResource(R.drawable.ic_pass), null, tint = Soft)
        Column(Modifier.weight(1f)) {
            Text(v.t("b100Title"), color = Ink, fontWeight = FontWeight.Bold)
            Caption(v.t("b100Sub").replace("{n}", v.stamps.size.toString()))
        }
        Text("›", color = Soft)
    }
}

@Composable
fun MountainList(v: TrailModel, open: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var region by rememberSaveable { mutableIntStateOf(0) }
    var difficulty by rememberSaveable { mutableIntStateOf(0) }
    var sort by rememberSaveable { mutableIntStateOf(0) }
    var lat by rememberSaveable { mutableDoubleStateOf(37.5665) }
    var lng by rememberSaveable { mutableDoubleStateOf(126.978) }
    var located by rememberSaveable { mutableStateOf(false) }
    val ctx = LocalContext.current
    val activity = LocalActivity.current
    var checking by remember { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val locate = gpsRequest(precise = false) { fix ->
        checking = false
        showSettings = sort == 1 && !ctx.hasLocationPermission(false) &&
            activity?.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION) == false
        located = fix != null
        lat = fix?.latitude ?: 37.5665
        lng = fix?.longitude ?: 126.978
    }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (sort == 1 && ctx.hasLocationPermission(false)) {
            checking = true
            locate()
        }
    }
    val regions = listOf("all", "seoul", "gangwon", "chungcheong", "jeolla", "gyeongsang", "jeju")
    val filtered =
        v.mountains.filter { m ->
            (region == 0 || m.s("r") == regions[region]) &&
                (difficulty == 0 || m.s("d") == difficulties[difficulty - 1]) &&
                languages.any { m.s(it).contains(query.trim(), ignoreCase = true) }
        }
    fun distance(m: JSONObject) =
        if (m.optDouble("lat") in 32.0..39.0 && m.optDouble("lng") in 124.0..132.0)
            TrailGps.distance(lat, lng, m.optDouble("lat"), m.optDouble("lng"))
        else Double.POSITIVE_INFINITY
    val rows =
        when (sort) {
            1 -> filtered.sortedBy(::distance)
            2 -> filtered.sortedByDescending { it.optInt("elev") }
            else -> filtered
        }
    Column(Gutter.padding(top = 26.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            v.t("tbList"),
            fontSize = 28.sp,
            lineHeight = 35.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-1).sp,
            color = Ink,
        )
        Caption(
            rows.size.toString() +
                " " +
                v.t("cntSuffix") +
                when {
                    sort != 1 -> ""
                    checking -> " · " + v.t("stampChecking")
                    else -> " · 📍 " + v.t(if (located) "locYou" else "locSeoul")
                }
        )
    }
    OutlinedTextField(
        query,
        { query = it },
        modifier = Gutter.fillMaxWidth(),
        singleLine = true,
        placeholder = { Caption(v.t("searchPlaceholder")) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), null, tint = Soft) },
        trailingIcon =
            if (query.isEmpty()) null
            else {
                { TextButton(onClick = { query = "" }) { Text("✕") } }
            },
        shape = RoundedCornerShape(14.dp),
        colors =
            OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = Subtle,
                unfocusedBorderColor = Color.Transparent,
            ),
    )
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Choices(regions.map { v.t("rg_" + it) }, { region == it }, true) { region = it }
        Choices(
            listOf(v.t("rg_all")) + difficulties.map { v.t("df_" + it) },
            { difficulty == it },
            true,
        ) {
            difficulty = it
        }
        Choices(listOf("srtRec", "srtDist", "srtElev").map(v::t), { sort == it }, true) {
            sort = it
            if (it == 1 && !checking && (!located || !ctx.hasLocationPermission(false))) {
                located = false
                checking = true
                locate()
            }
        }
    }
    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            text = { Text(v.say("Allow location in app settings to sort from your location.",
                "내 위치를 기준으로 정렬하려면 앱 설정에서 위치 권한을 허용해 주세요.",
                "現在地から近い順に並べるには、アプリの設定で位置情報を許可してください。",
                "如需按当前位置排序，请在应用设置中允许访问位置信息。")) },
            confirmButton = {
                TextButton(onClick = {
                    showSettings = false
                    settings.launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)))
                }) { Text(v.say("App settings", "앱 설정", "アプリの設定", "应用设置")) }
            },
            dismissButton = { TextButton(onClick = { showSettings = false }) { Text(v.t("shareClose")) } },
        )
    }
    rows.forEach { m ->
        MountainRow(
            v,
            m,
            open,
            if (sort == 1 && !checking && distance(m).isFinite()) distance(m).roundToInt().toString() + " km"
            else "",
        )
    }
}
