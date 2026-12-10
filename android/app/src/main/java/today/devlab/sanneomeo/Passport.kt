package today.devlab.sanneomeo

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun shareCard(title: String, count: Int, caption: String, names: List<String>): Bitmap {
    val bmp = Bitmap.createBitmap(720, 900, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawColor(0xfff2f4f6.toInt())
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    fun line(text: String, y: Float, size: Float, color: Int) {
        paint.color = color
        paint.textSize = size
        val width = paint.measureText(text)
        if (width > 640) paint.textSize = size * 640 / width
        canvas.drawText(text, 360f, y, paint)
    }
    val ink = 0xff191f28.toInt()
    val accent = PineGreen.toArgb()
    line("산너머", 130f, 68f, ink)
    line("SanNeomeo", 178f, 24f, 0xff586474.toInt())
    line(title, 320f, 40f, ink)
    line(count.toString() + " / 100", 485f, 104f, accent)
    line(caption, 550f, 30f, ink)
    names.take(4).forEachIndexed { index, name -> line(name, 620f + index * 48, 28f, ink) }
    return bmp
}

@Composable
fun Passport(v: TrailModel, ads: PassportAds) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val title = if (v.signed) v.t("ppTitle").replace("{name}", v.display) else v.t("ppTitleGuest")
    val names =
        v.stamps.map { row ->
            val ko = row.s("mountain")
            v.mountains.find { it.s("ko") == ko }?.let(v::name) ?: ko
        }
    var showCard by rememberSaveable { mutableStateOf(false) }
    val caption = v.t("h100Title")
    val card =
        remember(showCard, title, names, caption) {
            if (showCard) shareCard(title, names.size, caption, names) else null
        }
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var confirmDeletion by remember { mutableStateOf(false) }
    val deleteLabel = v.say("Delete account", "계정 삭제", "アカウントを削除", "删除账户")
    var hint by remember { mutableStateOf("") }
    val save =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri
            ->
            val image = card
            if (uri != null && image != null)
                scope.launch {
                    val ok =
                        withContext(Dispatchers.IO) {
                            runCatching {
                                    ctx.contentResolver.openOutputStream(uri)?.use {
                                        image.compress(Bitmap.CompressFormat.PNG, 100, it)
                                    } == true
                                }
                                .getOrDefault(false)
                        }
                    if (!ok)
                        v.notice =
                            v.say(
                                "Could not save image.",
                                "이미지를 저장하지 못했습니다.",
                                "画像を保存できませんでした。",
                                "图片保存失败。",
                            )
                }
        }
    val templeCount = v.stamps.count { it.s("kind") == "temple" }
    Column(Gutter.padding(top = 22.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Caption(
                if (v.signed) v.t("signedInAs").replace("{name}", v.display)
                else v.say("Guest", "게스트", "ゲスト", "访客"),
                Modifier.weight(1f),
            )
            if (v.signed) {
                TextButton(onClick = v::sync, enabled = !v.syncing) {
                    Text(v.say("Sync", "동기화", "同期", "同步"))
                }
                TextButton(onClick = v::logout, enabled = !v.busy) { Text(v.t("signOut")) }
            } else
                OutlinedButton(
                    onClick = {
                        v.begin()?.let { uri ->
                            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                                .onFailure { v.notice = v.t("signIn") }
                        }
                    }
                ) {
                    Text(v.t("signIn"))
                }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Heading(title) }
            OutlinedButton(
                onClick = { showCard = true },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Text(v.t("shareBtn"), fontSize = 12.sp)
            }
        }
    }
    Column(
        Gutter.fillMaxWidth().background(Subtle, RoundedCornerShape(18.dp)).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(v.t("h100Title"), fontSize = 14.sp, color = Soft, fontWeight = FontWeight.SemiBold)
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                names.size.toString(),
                fontSize = 36.sp,
                lineHeight = 42.sp,
                fontWeight = FontWeight.Bold,
                color = Ink,
            )
            Text("/ 100", Modifier.padding(bottom = 3.dp), fontSize = 18.sp, color = Soft)
        }
        ProgressBar(names.size, 100, Action, MaterialTheme.colorScheme.outlineVariant)
        Caption(v.t("h100Desc"))
    }
    val openPhoto: (org.json.JSONObject) -> Unit = { stamp ->
        scope.launch {
            val bitmap =
                runCatching {
                        val raw = v.photo(stamp.s("mountain"))
                        if (raw.isBlank()) null
                        else
                            withContext(Dispatchers.Default) {
                                val bytes = Base64.decode(raw, Base64.DEFAULT)
                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            }
                    }
                    .getOrNull()
            if (bitmap != null) photo = bitmap
            else
                v.notice =
                    v.say("No photo available.", "표시할 사진이 없습니다.", "表示できる写真がありません。", "没有可显示的照片。")
        }
    }
    v.pendingVisits.forEach { visit ->
        val name = visit.s("mountain")
        Column(Gutter.fillMaxWidth().clickable { openPhoto(visit) }.padding(vertical = 4.dp)) {
            Text(v.mountains.find { it.s("ko") == name }?.let(v::name) ?: name)
            val status = if (visit.optBoolean("rejected"))
                v.say("Please verify again at the mountain.", "서버 인증 실패 · 산에서 다시 인증해 주세요.",
                    "山で再度認証してください。", "请到山上重新验证。")
            else if (visit.optBoolean("needsSignIn"))
                v.say("Sign in again to sync", "다시 로그인하면 동기화돼요.", "再ログインして同期", "重新登录后同步")
            else v.pendingLabel()
            Caption(visit.s("date") + " · " + status)
        }
    }
    Column(Gutter, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        names.indices.chunked(3).forEach { indices ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                indices.forEach { index ->
                    Column(
                        Modifier.weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Subtle)
                            .clickable { openPhoto(v.stamps[index]) }
                            .padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(painterResource(R.drawable.ic_trail), null, tint = Action)
                        Text(
                            names[index],
                            textAlign = TextAlign.Center,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Caption(v.stamps[index].s("date").take(10))
                    }
                }
                repeat(3 - indices.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    Section(v.t("bdgTitle"))
    val hidden = v.cat.rows("hidden")
    val badges =
        listOf(
            "bdg1" to names.isNotEmpty(),
            "bdg2" to hidden.any { v.has(it.s("ko")) },
            "bdgPilgrim" to (templeCount >= 3),
            "bdg4" to (names.size >= 100),
        )
    Column(Gutter, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            badges.forEach { (label, earned) ->
                Medal(if (earned) "🏅" else "🔒", v.t(label), Modifier.weight(1f))
            }
        }
        hidden
            .filterNot { v.has(it.s("ko")) }
            .chunked(4)
            .forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { h ->
                        Medal(
                            "?",
                            v.t("bdgHintTap"),
                            Modifier.weight(1f).clickable {
                                hint = h.getJSONObject("hint").s(v.lang)
                            },
                        )
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
    }
    Section(v.t("chSecTitle"))
    Challenge(v.t("ch0Title"), names.size.coerceAtMost(1), 1)
    Challenge(v.t("ch2Title"), templeCount.coerceAtMost(3), 3)
    Challenge(v.t("ch3Title"), names.size, 100)
    v.mountains
        .filter { it.s("prov").isNotBlank() }
        .groupBy(v::province)
        .forEach { (province, ms) ->
            Challenge(province + " " + v.t("chCircuit"), ms.count { v.has(it.s("ko")) }, ms.size)
        }
    if (v.signed)
        TextButton(onClick = { confirmDeletion = true }, enabled = !v.busy, modifier = Gutter) {
            Text(deleteLabel)
        }
    if (ads.privacyOptionsRequired) {
        TextButton(onClick = ads::showPrivacyOptions, modifier = Gutter) {
            Text(v.say("Ad privacy options", "광고 개인정보 설정", "広告のプライバシー設定", "广告隐私设置"))
        }
    }
    val policyLabel = v.say("Privacy policy", "개인정보처리방침", "プライバシーポリシー", "隐私政策")
    TextButton(
        onClick = {
            val uri = android.net.Uri.parse("https://haneulch.github.io/sanneomeo/privacy/")
            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                .onFailure { v.notice = policyLabel }
        }
    ) {
        Text(policyLabel)
    }
    if (confirmDeletion)
        AlertDialog(
            onDismissRequest = { confirmDeletion = false },
            title = { Text(deleteLabel) },
            text = {
                Text(
                    v.say(
                        "Permanently delete your SanNeomeo account, preferences, stamps and photos?",
                        "산너머 계정과 취향, 스탬프, 사진을 영구 삭제할까요?",
                        "アカウント、設定、スタンプと写真を完全に削除しますか？",
                        "永久删除账户、偏好、印章和照片？",
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDeletion = false
                        v.deleteAccount()
                    }
                ) {
                    Text(deleteLabel)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeletion = false }) { Text(v.t("shareClose")) }
            },
        )
    if (hint.isNotEmpty())
        AlertDialog(
            onDismissRequest = { hint = "" },
            title = { Text(v.t("hintTitle")) },
            text = { Text(hint) },
            confirmButton = { TextButton(onClick = { hint = "" }) { Text(v.t("shareClose")) } },
        )
    photo?.let { img ->
        AlertDialog(
            onDismissRequest = { photo = null },
            title = { Text(v.t("summitPhoto")) },
            text = { Image(img.asImageBitmap(), v.t("summitPhoto"), Modifier.fillMaxWidth()) },
            confirmButton = { TextButton(onClick = { photo = null }) { Text(v.t("shareClose")) } },
        )
    }
    card?.let { img ->
        AlertDialog(
            onDismissRequest = { showCard = false },
            title = { Text(v.t("shareTitle")) },
            text = {
                Image(img.asImageBitmap(), title, Modifier.fillMaxWidth().heightIn(max = 320.dp))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            runCatching {
                                    val file =
                                        withContext(Dispatchers.IO) {
                                            val dir =
                                                File(ctx.cacheDir, "shared-passports").apply {
                                                    mkdirs()
                                                }
                                            File.createTempFile("passport-", ".png", dir).also { f
                                                ->
                                                f.outputStream().use {
                                                    img.compress(Bitmap.CompressFormat.PNG, 100, it)
                                                }
                                            }
                                        }
                                    val uri =
                                        FileProvider.getUriForFile(
                                            ctx,
                                            ctx.packageName + ".files",
                                            file,
                                        )
                                    val send =
                                        Intent(Intent.ACTION_SEND)
                                            .setType("image/png")
                                            .putExtra(Intent.EXTRA_STREAM, uri)
                                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    ctx.startActivity(Intent.createChooser(send, v.t("shareTitle")))
                                }
                                .onFailure { v.notice = v.t("shareTitle") }
                        }
                    }
                ) {
                    Text(v.t("shareBtn"))
                }
            },
            dismissButton = {
                TextButton(onClick = { save.launch("sanneomeo-passport.png") }) {
                    Text(v.t("shareSave"))
                }
            },
        )
    }
}

@Composable
private fun Medal(symbol: String, label: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(42.dp).background(Subtle, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(symbol, fontSize = 19.sp)
        }
        Text(
            label,
            Modifier.padding(top = 4.dp),
            color = Soft,
            textAlign = TextAlign.Center,
            fontSize = 11.sp,
            lineHeight = 14.sp,
        )
    }
}

@Composable
private fun ProgressBar(count: Int, total: Int, color: Color, track: Color = Subtle) {
    Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(track)) {
        Box(
            Modifier.fillMaxWidth((count.toFloat() / total).coerceIn(0f, 1f))
                .fillMaxHeight()
                .background(color)
        )
    }
}

@Composable
private fun Challenge(title: String, count: Int, total: Int) {
    Panel {
        Row {
            Text(title, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Caption("$count / $total")
        }
        ProgressBar(count, total, Action)
    }
}
