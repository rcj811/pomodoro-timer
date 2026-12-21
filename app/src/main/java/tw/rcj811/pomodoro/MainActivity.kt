package tw.rcj811.pomodoro

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner
import kotlinx.coroutines.delay

private val Cream = Color(0xFFFFF6EC)
private val Ink = Color(0xFF2B2420)

private fun phaseBg(p: Phase) = when (p) {
    Phase.FOCUS -> Color(0xFFC9483B)
    Phase.SHORT_BREAK -> Color(0xFF2F8F83)
    Phase.LONG_BREAK -> Color(0xFF3E5FA8)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Notifications.ensureChannels(this)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFFC9483B))) {
                App()
            }
        }
    }
}

@Composable
private fun App() {
    var showSettings by remember { mutableStateOf(false) }
    if (showSettings) {
        BackHandler { showSettings = false }
        SettingsScreen(onBack = { showSettings = false })
    } else {
        TimerScreen(onOpenSettings = { showSettings = true })
    }
}

/* ───────────────────────── 計時主畫面 ───────────────────────── */

@Composable
private fun TimerScreen(onOpenSettings: () -> Unit) {
    val ctx = LocalContext.current
    var st by remember { mutableStateOf(Store.state(ctx)) }
    var s by remember { mutableStateOf(Store.settings(ctx)) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var resumeTick by remember { mutableIntStateOf(0) }

    // 回到前景時重新讀取（例如在背景時鬧鐘已經響過）
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) resumeTick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    LaunchedEffect(resumeTick) {
        s = Store.settings(ctx)
        while (true) {
            st = Store.state(ctx)
            now = System.currentTimeMillis()
            delay(250)
        }
    }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    fun ensureNotifPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    fun refresh() { st = Store.state(ctx); now = System.currentTimeMillis() }

    val total = TimerEngine.durationMs(st.phase, s).toFloat()
    val remaining = TimerEngine.remaining(st, s, now)
    val progress = if (st.status == Status.IDLE) 0f else (1f - remaining / total).coerceIn(0f, 1f)
    val bg by animateColorAsState(phaseBg(st.phase), tween(600), label = "bg")
    val today = if (st.todayKey == Store.today()) st.todayCount else 0
    // 主畫面字體最多放大 1.1 倍，避免手機設了大字體時版面爆掉
    val sysDensity = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(sysDensity.density, sysDensity.fontScale.coerceAtMost(1.1f))
    ) {
    Box(Modifier.fillMaxSize().background(bg)) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 頂列
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("POMODORO", color = Cream.copy(alpha = .7f), fontSize = 11.sp,
                        letterSpacing = 4.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text("今天完成 $today 顆 🍅", color = Cream, fontSize = 15.sp, maxLines = 1)
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Filled.Settings, contentDescription = "設定", tint = Cream)
                }
            }

            Spacer(Modifier.height(10.dp))

            // 階段切換（三格等寬，不會換行）
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = .14f)).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Phase.entries.forEach { p ->
                    val sel = p == st.phase
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(50))
                            .background(if (sel) Cream else Color.Transparent)
                            .clickable { TimerController.selectPhase(ctx, p); refresh() }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            p.label,
                            color = if (sel) phaseBg(st.phase) else Cream,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                            fontSize = 14.sp, maxLines = 1, softWrap = false
                        )
                    }
                }
            }

            // 圓環：自動填滿剩下的空間
            BoxWithConstraints(
                Modifier.weight(1f).fillMaxWidth().padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                val side = minOf(maxWidth, maxHeight, 300.dp)
                val d = LocalDensity.current
                val bigSp = with(d) { (side * 0.22f).toSp() }
                val midSp = with(d) { (side * 0.056f).toSp() }
                val smallSp = with(d) { (side * 0.045f).toSp() }
                Box(Modifier.size(side), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val stroke = size.width * 0.048f
                        val inset = stroke / 2
                        val arcSize = Size(size.width - stroke, size.height - stroke)
                        drawArc(Color.Black.copy(alpha = .15f), 0f, 360f, false,
                            topLeft = Offset(inset, inset), size = arcSize, style = Stroke(stroke))
                        drawArc(Cream, -90f, 360f * (1f - progress), false,
                            topLeft = Offset(inset, inset), size = arcSize,
                            style = Stroke(stroke, cap = StrokeCap.Round))
                        // 刻度
                        val r = size.width / 2 - stroke * 2.2f
                        val c = Offset(size.width / 2, size.height / 2)
                        for (i in 0 until 60) {
                            val a = Math.toRadians(i * 6.0 - 90)
                            val len = if (i % 5 == 0) size.width * 0.034f else size.width * 0.014f
                            val p1 = Offset(c.x + (r * Math.cos(a)).toFloat(), c.y + (r * Math.sin(a)).toFloat())
                            val p2 = Offset(c.x + ((r - len) * Math.cos(a)).toFloat(), c.y + ((r - len) * Math.sin(a)).toFloat())
                            drawLine(Cream.copy(alpha = if (i % 5 == 0) .55f else .25f), p1, p2, size.width * 0.007f)
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            if (st.phase == Phase.FOCUS) s.taskName else "休息一下",
                            color = Cream.copy(alpha = .85f), fontSize = midSp, maxLines = 1,
                            modifier = Modifier.widthIn(max = side * 0.62f), textAlign = TextAlign.Center
                        )
                        Text(
                            TimerEngine.format(remaining),
                            color = Cream, maxLines = 1,
                            style = TextStyle(fontSize = bigSp, fontWeight = FontWeight.Light,
                                fontFamily = FontFamily.SansSerif, fontFeatureSettings = "tnum")
                        )
                        Text(
                            when (st.status) {
                                Status.RUNNING -> "進行中"
                                Status.PAUSED -> "已暫停"
                                Status.IDLE -> "準備好了"
                            },
                            color = Cream.copy(alpha = .7f), fontSize = smallSp, letterSpacing = 2.sp, maxLines = 1
                        )
                    }
                }
            }

            // 本輪進度點
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                val rounds = s.rounds.coerceIn(1, 12)
                for (i in 0 until rounds) {
                    val done = i < st.completedInCycle
                    Box(
                        Modifier.size(11.dp).clip(CircleShape)
                            .background(if (done) Cream else Color.Transparent)
                            .border(2.dp, Cream.copy(alpha = .8f), CircleShape)
                    )
                }
            }
            Text("每 ${s.rounds} 顆番茄後長休息", color = Cream.copy(alpha = .65f), fontSize = 12.sp,
                maxLines = 1, modifier = Modifier.padding(top = 4.dp))

            Spacer(Modifier.height(14.dp))

            // 主按鈕
            val mainLabel = when (st.status) {
                Status.RUNNING -> "暫停"
                Status.PAUSED -> "繼續"
                Status.IDLE -> "開始${st.phase.label}"
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Cream)
                    .clickable {
                        when (st.status) {
                            Status.RUNNING -> TimerController.pause(ctx)
                            Status.PAUSED -> TimerController.resume(ctx)
                            Status.IDLE -> {
                                ensureNotifPermission()
                                AlarmService.stop(ctx)
                                ctx.getSystemService(NotificationManager::class.java).cancel(Notifications.ID_ALERT)
                                TimerController.start(ctx)
                            }
                        }
                        refresh()
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(mainLabel, color = phaseBg(st.phase), fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp, maxLines = 1)
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GhostButton("重設", Modifier.weight(1f)) { TimerController.reset(ctx); refresh() }
                GhostButton("跳過", Modifier.weight(1f)) { TimerController.skip(ctx); refresh() }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
    }
}

@Composable
private fun GhostButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .height(48.dp)
            .clip(RoundedCornerShape(16.dp))
            .border(1.5.dp, Cream.copy(alpha = .6f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(text, color = Cream, fontSize = 16.sp, maxLines = 1) }
}

/* ───────────────────────── 設定畫面 ───────────────────────── */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var s by remember { mutableStateOf(Store.settings(ctx)) }
    fun update(n: Settings) { s = n; Store.saveSettings(ctx, n) }

    val ringer = remember { Ringer(ctx) }
    var previewing by remember { mutableStateOf(false) }
    LaunchedEffect(previewing) {
        if (previewing) { delay(4000); ringer.stop(); previewing = false }
    }
    DisposableEffect(Unit) { onDispose { ringer.stop() } }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val uri: Uri? = pickedUri(res.data)
        if (res.resultCode == android.app.Activity.RESULT_OK) {
            val name = uri?.let { runCatching { RingtoneManager.getRingtone(ctx, it)?.getTitle(ctx) }.getOrNull() }
            update(s.copy(ringtoneUri = uri?.toString(), ringtoneName = name ?: "預設鬧鐘鈴聲"))
        }
    }

    val bg = Color(0xFFFBF4EC)
    Column(Modifier.fillMaxSize().background(bg).systemBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = Ink) }
            Text("設定", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink)
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding()
                .padding(horizontal = 18.dp)
        ) {
            Section("⏱ 時間（分鐘）") {
                Stepper("專注", s.focusMin, 1, 180, "分") { update(s.copy(focusMin = it)) }
                Stepper("短休息", s.shortMin, 1, 60, "分") { update(s.copy(shortMin = it)) }
                Stepper("長休息", s.longMin, 1, 120, "分") { update(s.copy(longMin = it)) }
                Stepper("幾顆番茄後長休息", s.rounds, 1, 12, "顆") { update(s.copy(rounds = it)) }
                SwitchRow("時間到自動開始下一段", s.autoNext) { update(s.copy(autoNext = it)) }
            }

            Section("✏️ 提醒文字") {
                OutlinedTextField(s.taskName, { update(s.copy(taskName = it.take(30))) },
                    label = { Text("專注時顯示的任務名稱") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(s.focusEndText, { update(s.copy(focusEndText = it.take(120))) },
                    label = { Text("專注結束時的提醒") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(s.breakEndText, { update(s.copy(breakEndText = it.take(120))) },
                    label = { Text("休息結束時的提醒") }, modifier = Modifier.fillMaxWidth())
                SwitchRow("時間到用語音念出提醒文字", s.speak) { update(s.copy(speak = it)) }
            }

            Section("🔔 聲音") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("音量", color = Ink, modifier = Modifier.width(48.dp))
                    Slider(
                        value = s.volume.toFloat(), onValueChange = { update(s.copy(volume = it.toInt())) },
                        valueRange = 0f..100f, modifier = Modifier.weight(1f)
                    )
                    Text("${s.volume}%", color = Ink, modifier = Modifier.width(48.dp), textAlign = TextAlign.End)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("鈴聲", color = Ink)
                        Text(s.ringtoneName, color = Ink.copy(alpha = .6f), fontSize = 13.sp, maxLines = 1)
                    }
                    TextButton(onClick = {
                        val i = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM or RingtoneManager.TYPE_NOTIFICATION)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "選擇提醒鈴聲")
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, s.ringtoneUri?.let { Uri.parse(it) })
                        runCatching { picker.launch(i) }
                    }) { Text("更換") }
                    Button(onClick = {
                        if (previewing) { ringer.stop(); previewing = false }
                        else { ringer.start(s, null); previewing = true }
                    }) { Text(if (previewing) "停止" else "試聽") }
                }
                Stepper("響鈴長度", s.ringSeconds, 3, 120, "秒", step = if (s.ringSeconds >= 30) 10 else 5) {
                    update(s.copy(ringSeconds = it))
                }
                SwitchRow("震動", s.vibrate) { update(s.copy(vibrate = it)) }
                Text("音量會在響鈴時暫時套用到手機的「鬧鐘音量」，響完自動調回原本的大小。",
                    fontSize = 12.sp, color = Ink.copy(alpha = .55f))
            }

            Section("📱 背景提醒") {
                val notifOn = Notifications.canPost(ctx)
                val exactOn = TimerController.canExact(ctx)
                StatusRow("通知權限", notifOn) {
                    ctx.startActivity(Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, ctx.packageName))
                }
                StatusRow("準時鬧鐘權限", exactOn) {
                    if (Build.VERSION.SDK_INT >= 31) runCatching {
                        ctx.startActivity(Intent(AndroidSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            Uri.parse("package:${ctx.packageName}")))
                    }
                }
                TextButton(onClick = {
                    runCatching { ctx.startActivity(Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                }) { Text("把「番茄鐘」設為不最佳化電池（部分手機需要）") }
            }

            Section("ℹ️ 關於") {
                Text("番茄鐘 v${BuildConfig.VERSION_NAME}", color = Ink, fontWeight = FontWeight.Bold)
                TextButton(onClick = {
                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://portaly.cc/rcj811/support"))) }
                }) { Text("☕ 支持作者") }
                TextButton(onClick = {
                    TimerController.resetAll(ctx)
                }) { Text("重設本輪進度（回到第 1 顆）") }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color(0xFFC9483B),
        modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White).padding(14.dp),
        content = content
    )
}

@Composable
private fun Stepper(label: String, value: Int, min: Int, max: Int, unit: String, step: Int = 1, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Ink, modifier = Modifier.weight(1f))
        RoundBtn("−") { onChange((value - step).coerceAtLeast(min)) }
        Text("$value $unit", color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center, modifier = Modifier.width(72.dp))
        RoundBtn("+") { onChange((value + step).coerceAtMost(max)) }
    }
}

@Composable
private fun RoundBtn(t: String, onClick: () -> Unit) {
    Box(
        Modifier.size(38.dp).clip(CircleShape).background(Color(0xFFF3E4D7)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(t, fontSize = 20.sp, color = Color(0xFFC9483B), fontWeight = FontWeight.Bold) }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Ink, modifier = Modifier.weight(1f))
        Switch(checked, onChange)
    }
}

@Composable
private fun StatusRow(label: String, ok: Boolean, onFix: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Ink, modifier = Modifier.weight(1f))
        if (ok) Text("✅ 已開啟", color = Color(0xFF2F8F83))
        else TextButton(onClick = onFix) { Text("⚠️ 去開啟") }
    }
}

@Suppress("DEPRECATION")
private fun pickedUri(data: Intent?): Uri? {
    if (data == null) return null
    return if (Build.VERSION.SDK_INT >= 33)
        data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
    else data.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
}
