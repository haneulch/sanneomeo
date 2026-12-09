package today.devlab.sanneomeo

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

val PineGreen = Color(0xff18734f)

val Action
    @Composable get() = colorScheme.primary
val PageColor
    @Composable get() = colorScheme.background
val Ink
    @Composable get() = colorScheme.onBackground
val Soft
    @Composable get() = colorScheme.onSurfaceVariant
val Subtle
    @Composable get() = colorScheme.secondaryContainer
val Gold
    @Composable get() = colorScheme.tertiary
val Gutter = Modifier.padding(horizontal = 20.dp)

class MainActivity : ComponentActivity() {
    private val model: TrailModel by viewModels()

    private val passportAds by lazy { PassportAds(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars =
            SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            )
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        if (savedInstanceState == null) model.callback(intent.data)
        setContent { TrailApp(model, passportAds) }
        passportAds.requestConsent()
    }

    override fun onDestroy() {
        passportAds.close()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        model.callback(intent.data)
    }
}

@Composable
private fun TrailApp(model: TrailModel, ads: PassportAds) {
    MaterialTheme(
        colorScheme =
            if (isSystemInDarkTheme())
                darkColorScheme(
                    primary = Color(0xff77d3a4),
                    onPrimary = Color(0xff102d20),
                    primaryContainer = Color(0xff233e30),
                    onPrimaryContainer = Color(0xffb6edcb),
                    surfaceTint = Color.Transparent,
                    surfaceContainer = Color(0xff202329),
                    surfaceContainerHigh = Color(0xff292e33),
                    surfaceContainerHighest = Color(0xff34393e),
                    background = Color(0xff15171b),
                    onBackground = Color(0xfff2f4f6),
                    surface = Color(0xff202329),
                    onSurface = Color(0xfff2f4f6),
                    onSurfaceVariant = Color(0xffaab1bc),
                    secondaryContainer = Color(0xff2c3037),
                    tertiary = Color(0xffffba6a),
                    outlineVariant = Color(0xff363b42),
                )
            else
                lightColorScheme(
                    primary = PineGreen,
                    onPrimary = Color.White,
                    primaryContainer = Color(0xffe6f4eb),
                    onPrimaryContainer = Color(0xff174c36),
                    surfaceTint = Color.Transparent,
                    surfaceContainer = Color(0xfff2f4f6),
                    surfaceContainerHigh = Color(0xfff2f4f6),
                    surfaceContainerHighest = Color(0xffe8ebee),
                    background = Color(0xffffffff),
                    onBackground = Color(0xff191f28),
                    surface = Color.White,
                    onSurface = Color(0xff191f28),
                    onSurfaceVariant = Color(0xff586474),
                    secondaryContainer = Color(0xfff2f4f6),
                    tertiary = Color(0xffa25f17),
                    outlineVariant = Color(0xffe5e8eb),
                )
    ) {
        CompositionLocalProvider(LocalContentColor provides Ink) {
            key(model.account) {
                val screens = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
                var tab by rememberSaveable { mutableStateOf("tbDiscover") }
                var selected by rememberSaveable { mutableStateOf("") }
                var edit by rememberSaveable { mutableStateOf(false) }
                val onboard = !model.done || edit
                val mountain =
                    model.mountains.find { it.s("ko") == selected }
                        ?: model.cat.rows("mountains").find { it.s("ko") == selected }
                fun navigateTo(destination: String) {
                    val enteringPassport = destination == "tbPassport" && (tab != destination || selected.isNotBlank())
                    selected = ""
                    tab = destination
                    if (enteringPassport) ads.onPassportEntry()
                }
                BackHandler(edit || mountain != null || tab != "tbDiscover") {
                    when {
                        edit -> edit = false
                        mountain != null -> selected = ""
                        else -> tab = "tbDiscover"
                    }
                }
                Box(
                    Modifier.fillMaxSize().background(PageColor).safeDrawingPadding().imePadding(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Column(Modifier.widthIn(max = 414.dp).fillMaxSize()) {
                        val screen = if (onboard) "onboarding" else selected.ifBlank { tab }
                        Box(Modifier.weight(1f).fillMaxWidth().background(PageColor)) {
                            key(screen) {
                                screens.SaveableStateProvider(screen) {
                                    Column(
                                        Modifier.fillMaxSize()
                                            .background(PageColor)
                                            .verticalScroll(rememberScrollState())
                                            .padding(bottom = 20.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        when {
                                            onboard ->
                                                Onboarding(
                                                    model,
                                                    edit,
                                                    {
                                                        screens.removeState("onboarding")
                                                        edit = false
                                                    },
                                                ) {
                                                    model.done = true
                                                    model.saveTaste()
                                                    screens.removeState("onboarding")
                                                    edit = false
                                                }
                                            mountain != null ->
                                                Detail(model, mountain, { selected = "" }) {
                                                    navigateTo("tbPassport")
                                                }
                                            tab == "tbDiscover" ->
                                                Discover(
                                                    model,
                                                    { edit = true },
                                                    { selected = it },
                                                    { navigateTo("tbPassport") },
                                                )
                                            tab == "tbList" -> MountainList(model) { selected = it }
                                            else -> Passport(model, ads)
                                        }
                                    }
                                }
                            }
                        }
                        if (!onboard)
                            Surface(color = colorScheme.surface, shadowElevation = 1.dp) {
                                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                    listOf(
                                            "tbDiscover" to R.drawable.ic_trail,
                                            "tbList" to R.drawable.ic_routes,
                                            "tbPassport" to R.drawable.ic_pass,
                                        )
                                        .forEach { (key, glyph) ->
                                            val active = tab == key
                                            Column(
                                                Modifier.weight(1f)
                                                    .selectable(
                                                        active,
                                                        role = Role.Tab,
                                                        onClick = { navigateTo(key) },
                                                    )
                                                    .heightIn(min = 48.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.Center,
                                            ) {
                                                Icon(
                                                    painterResource(glyph),
                                                    null,
                                                    Modifier.size(22.dp),
                                                    tint = if (active) Action else Soft,
                                                )
                                                Text(
                                                    model.t(key),
                                                    color = if (active) Action else Soft,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 11.sp,
                                                    lineHeight = 15.sp,
                                                )
                                            }
                                        }
                                }
                            }
                    }
                }
            }
        }
        if (model.notice.isNotBlank())
            AlertDialog(
                onDismissRequest = { model.notice = "" },
                text = { Text(model.notice) },
                confirmButton = {
                    TextButton(onClick = { model.notice = "" }) { Text(model.t("shareClose")) }
                },
            )
    }
}

@Composable
fun Heading(title: String) =
    Text(
        title,
        fontSize = 23.sp,
        lineHeight = 29.sp,
        fontWeight = FontWeight.ExtraBold,
        color = Ink,
    )

@Composable
fun Caption(title: String, modifier: Modifier = Modifier) =
    Text(title, modifier, fontSize = 12.sp, lineHeight = 17.sp, color = Soft)

@Composable
fun Section(title: String) {
    Box(Gutter.padding(top = 12.dp)) { Heading(title) }
}

@Composable fun SectionDivider() = Spacer(Modifier.fillMaxWidth().height(8.dp).background(Subtle))

@Composable
fun Panel(modifier: Modifier = Gutter, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colorScheme.surface,
    ) {
        Column(
            Modifier.padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
            content = content,
        )
    }
}

@Composable
fun ChipText(label: String, selected: Boolean, modifier: Modifier = Modifier) {
    Text(
        label,
        modifier
            .background(if (selected) Action else Subtle, RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        color = if (selected) colorScheme.onPrimary else Soft,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.SemiBold,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Choices(
    options: List<String>,
    chosen: (Int) -> Boolean,
    scroll: Boolean = false,
    choose: (Int) -> Unit,
) {
    val chips: @Composable () -> Unit = {
        options.forEachIndexed { i, label ->
            Box(
                Modifier.selectable(chosen(i), role = Role.Button, onClick = { choose(i) })
                    .heightIn(min = 32.dp),
                contentAlignment = Alignment.Center,
            ) {
                ChipText(label, chosen(i))
            }
        }
    }
    if (scroll)
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            chips()
        }
    else
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            chips()
        }
}

@Composable
fun MountainRow(v: TrailModel, m: JSONObject, open: (String) -> Unit, extra: String = "") {
    Surface(
        modifier = Gutter.fillMaxWidth(),
        onClick = { open(m.s("ko")) },
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surface,
    ) {
        Row(
            Modifier.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier.size(38.dp).background(Subtle, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (v.has(m.s("ko"))) Text("✓", color = Action)
                else
                    Icon(
                        painterResource(R.drawable.ic_trail),
                        null,
                        Modifier.size(24.dp),
                        tint = Action,
                    )
            }
            Column(Modifier.weight(1f)) {
                Text(v.name(m), fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold)
                if (v.name(m) != m.s("ko")) Caption(m.s("ko"))
                Caption(
                    listOf(
                            extra,
                            v.province(m),
                            m.s("elev") + " m",
                            (if (m.optBoolean("est")) "≈" else "") + m.s("h") + " h",
                        )
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                )
            }
            val tint =
                when (m.s("d")) {
                    "hard" -> Color(0xffc96450)
                    "mod" -> Gold
                    else -> Action
                }
            Text(
                v.t("df_" + m.s("d")),
                Modifier.background(tint.copy(alpha = .16f), RoundedCornerShape(50))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                color = tint,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                lineHeight = 14.sp,
            )
            val ctx = androidx.compose.ui.platform.LocalContext.current
            TextButton(
                onClick = { openMap(ctx, v, m) },
                contentPadding = PaddingValues(0.dp),
                modifier =
                    Modifier.sizeIn(minWidth = 36.dp, minHeight = 36.dp)
                        .background(Subtle, RoundedCornerShape(10.dp)),
            ) {
                Icon(
                    painterResource(R.drawable.ic_pin),
                    v.t("dMap"),
                    Modifier.size(18.dp),
                    tint = Action,
                )
            }
        }
    }
}
