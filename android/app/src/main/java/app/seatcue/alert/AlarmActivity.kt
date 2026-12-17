package app.seatcue.alert

import android.app.KeyguardManager
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.MainActivity
import app.seatcue.appGraph
import app.seatcue.data.AlarmStyle
import app.seatcue.data.Appearance
import app.seatcue.ui.components.ShowTicket
import app.seatcue.ui.components.rememberMinuteClock
import app.seatcue.ui.create.SeatSelection
import app.seatcue.ui.motion.GlowTrailKnob
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalSeatCueTokens
import app.seatcue.ui.theme.SeatCueTheme
import app.seatcue.ui.theme.SeatCueTokens
import app.seatcue.ui.theme.forAlarm
import java.time.Instant

/**
 * The alarm screen (mockup `journey.html` screen 6): shown over the lock screen by the alarm notification's full-screen intent.
 * Slide to open stops the ring and opens the match; "Dismiss" stops it and closes. singleTask: a second alarm while this one is
 * up arrives in [onNewIntent] and only changes the text.
 */
class AlarmActivity : ComponentActivity() {
    private var content by mutableStateOf<AlarmContent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        content = AlarmContent.from(intent)
        if (content == null) { finish(); return }
        setContent {
            val appearance by appGraph.prefs.appearance.collectAsState(Appearance())
            SeatCueTheme(appearance.forAlarm()) {
                content?.let { AlarmScreen(it, appearance.alarmStyle, onOpen = ::openMatch, onDismiss = ::dismiss) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        AlarmContent.from(intent)?.let { content = it }
    }

    private fun dismiss() {
        AlarmService.dismiss(this)
        finish()
    }

    private fun openMatch() {
        val c = content ?: return
        AlarmService.dismiss(this)
        // Over a locked screen the app only shows once the user has unlocked; the system asks for the PIN/fingerprint first.
        getSystemService(KeyguardManager::class.java).requestDismissKeyguard(this, null)
        startActivity(
            Intent(this, MainActivity::class.java).setData(Notifier.matchUri(c.alertId)).putExtra(MainActivity.EXTRA_ALERT_ID, c.alertId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        finish()
    }
}

/** High contrast: black, white text, a white ring and white chips, whatever the theme. */
private fun SeatCueTokens.forAlarm(style: AlarmStyle): SeatCueTokens = when (style) {
    AlarmStyle.THEME -> this
    AlarmStyle.HIGH_CONTRAST -> copy(
        bg = Color.Black, text = Color.White, muted = Color.White, accent = Color.White, hairline = Color.White,
        primaryBrush = SolidColor(Color.White), primaryStops = listOf(Color.White), onPrimary = Color.Black, isDark = true,
    )
}

/** Mock "Screen 6 - Alarm": the glow is two static radials (the pulse is parked), the ring a drawn halo. */
@OptIn(ExperimentalLayoutApi::class)
@androidx.compose.runtime.Composable
internal fun AlarmScreen(c: AlarmContent, style: AlarmStyle, onOpen: () -> Unit, onDismiss: () -> Unit, now: () -> Instant = rememberMinuteClock()) {
    val t = LocalSeatCueTokens.current.forAlarm(style)
    val chipText = Contrast.ensure(t.bg, t.accent)
    val themed = style == AlarmStyle.THEME
    // Mock phone bg #050807 is Borealis's #0A0F0E at half; light themes keep their own bg.
    val bg = if (themed && t.isDark) lerp(t.bg, Color.Black, 0.5f) else t.bg
    val soft = if (t.isDark) Color(0xFFCFE0DA) else t.text
    val second = t.primaryStops.lastOrNull() ?: t.accent
    Box(Modifier.fillMaxSize().background(bg).then(if (themed) Modifier.drawBehind { alarmGlow(t.accent, second) } else Modifier)) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 220.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(70.dp))
            val ring = if (themed) t.accent else Color.White
            Box(Modifier.size(137.dp).drawBehind { ringHalo(ring) }.border(3.dp, t.accent, CircleShape), contentAlignment = Alignment.Center) {
                Text("${c.count}", Modifier.testTag("alarm-count"), color = t.accent, fontSize = 39.7.sp, fontWeight = FontWeight.ExtraBold)
            }
            Spacer(Modifier.height(21.dp))
            Text(AlarmText.title(c.count), color = t.text, fontSize = 33.6.sp, letterSpacing = (-0.8).sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(9.dp))
            Text(c.movieLine, color = soft, fontSize = 16.sp, lineHeight = 24.sp, textAlign = TextAlign.Center)
            // The ticket follows the alarm's own tokens (high contrast included) and sits on the alarm's own background.
            if (c.startsAtMs > 0) CompositionLocalProvider(LocalSeatCueTokens provides t) {
                ShowTicket(Instant.ofEpochMilli(c.startsAtMs), c.venueName, c.screen, c.format, now, Modifier.padding(top = 12.dp), surface = bg)
            }
            FlowRow(
                Modifier.padding(vertical = 21.dp), horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                SeatSelection.sortedIds(c.seatIds).take(6).forEach {
                    Text(
                        it, Modifier.testTag("seat-chip").clip(RoundedCornerShape(15.dp, 15.dp, 7.6.dp, 7.6.dp)).background(t.accent).padding(horizontal = 15.dp, vertical = 9.dp),
                        color = chipText, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1,
                    )
                }
            }
            if (c.areaLine.isNotEmpty()) Text(c.areaLine, Modifier.testTag("alarm-area"), color = t.muted, fontSize = 14.5.sp, textAlign = TextAlign.Center)
        }
        Column(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = 31.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            GlowTrailKnob(
                onOpen, accent = t.accent, text = t.text, muted = t.muted, knobBrush = t.primaryBrush, onKnob = t.onPrimary, glow = themed,
                knob = 58.dp, trackHeight = 85.dp, labelSize = 16.sp, glyphSize = 26.sp, labelStartGap = 21.dp,
            )
            Spacer(Modifier.height(33.dp))
            Text(
                "Dismiss · stop ringing", Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onDismiss).padding(vertical = 12.dp),
                color = t.muted, fontSize = 15.3.sp, textAlign = TextAlign.Center,
            )
        }
    }
}

/** Mock glow overlay: radial 70% x 45% at (50%, 38%) in the accent at .35, and 90% x 40% at (50%, 100%) in the second colour at .25; each clear by 70%. */
private fun DrawScope.alarmGlow(accent: Color, second: Color) {
    fun blob(color: Color, cy: Float, rx: Float, ry: Float) {
        val c = Offset(size.width / 2f, size.height * cy); val r = size.width * rx
        scale(1f, size.height * ry / r, pivot = c) { drawCircle(Brush.radialGradient(0f to color, 0.7f to Color.Transparent, center = c, radius = r), radius = r, center = c) }
    }
    blob(accent.copy(alpha = 0.35f), 0.38f, 0.70f, 0.45f)
    blob(second.copy(alpha = 0.25f), 1f, 0.90f, 0.40f)
}

/** Mock ring shadows: 15 dp at .08, 33.6 dp at .05, and a 61 dp blur glow at .5, all in the ring colour. */
private fun DrawScope.ringHalo(color: Color) {
    val r = size.minDimension / 2f
    drawCircle(Brush.radialGradient(0f to color.copy(alpha = 0.35f), 1f to Color.Transparent, center = center, radius = r + 61.dp.toPx()), radius = r + 61.dp.toPx())
    drawCircle(color.copy(alpha = 0.05f), r + 33.6.dp.toPx())
    drawCircle(color.copy(alpha = 0.08f), r + 15.dp.toPx())
}
