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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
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
import androidx.compose.ui.semantics.semantics
import app.seatcue.ui.kit.opticalPadding
import app.seatcue.ui.kit.opticalCentred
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
import app.seatcue.ui.motion.AuroraBackground
import app.seatcue.data.Ambience
import app.seatcue.ui.theme.LocalAppearance
import app.seatcue.ui.motion.PulseRings
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalSeatCueTokens
import app.seatcue.ui.theme.SeatCueTheme
import app.seatcue.ui.theme.SeatCueTokens
import app.seatcue.ui.theme.forAlarm
import java.time.Instant

/**
 * The alarm screen (mockup `journey.html` screen 6): shown over the lock screen by the alarm notification's full-screen intent.
 * Slide to book stops the ring and opens the booking page (after unlock, on a locked phone); "See seats first" stops it and opens
 * the match; "Dismiss" stops it and closes. singleTask: a second alarm while this one is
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
                content?.let { AlarmScreen(it, appearance.alarmStyle, onBook = ::book, onSeeSeats = ::openMatch, onDismiss = ::dismiss) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        AlarmContent.from(intent)?.let {
            content = it
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)   // the service rings again for the new alarm
        }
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
        startMatch(c)
    }

    private fun startMatch(c: AlarmContent) {
        startActivity(
            Intent(this, MainActivity::class.java).setData(Notifier.matchUri(c.alertId)).putExtra(MainActivity.EXTRA_ALERT_ID, c.alertId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        finish()
    }

    /**
     * The ring stops at once, and with it the screen no longer stays on; on a locked phone the booking page waits for the unlock,
     * and a cancelled unlock leaves this screen up.
     */
    private fun book() {
        val c = content ?: return
        AlarmService.dismiss(this)
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (!keyguard.isKeyguardLocked) return openBookingOrMatch(c)
        keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = openBookingOrMatch(c)
        })
    }

    /** No app can open the booking URL: fall back to the match, which has its own Book button. */
    private fun openBookingOrMatch(c: AlarmContent) {
        if (openBooking(this, c.bookingUrl)) finish() else startMatch(c)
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

/** Longest the ring's glow reaches past its edge: it stays clear of the title. */
internal fun haloReach() = 20.dp

private const val PULSE_SCALE = 1.55f

/** The alarm's full-screen aurora is a still frame: it rings for minutes with the screen held on, so only the (cheap, ~30 fps) pulse rings move. */
internal const val ALARM_AURORA_MOVING = false

/** How far the pulse rings reach past the ring's edge (the ring is 120 dp, so 0.55 x 60 dp, rounded up): the scroll area pads by it so they are not cut flat. */
internal fun pulseReach() = 34.dp

/** Mock "Screen 6 - Alarm": the glow is two static radials, the ring a drawn halo with pulse rings rippling out of it while motion is on. */
@OptIn(ExperimentalLayoutApi::class)
@androidx.compose.runtime.Composable
internal fun AlarmScreen(
    c: AlarmContent, style: AlarmStyle, onBook: () -> Unit, onSeeSeats: () -> Unit, onDismiss: () -> Unit, now: () -> Instant = rememberMinuteClock(),
) {
    val t = LocalSeatCueTokens.current.forAlarm(style)
    val chipText = Contrast.ensure(t.bg, t.accent)
    val themed = style == AlarmStyle.THEME
    // Mock phone bg #050807 is #0A0F0E at half; light themes keep their own bg.
    val bg = if (themed && t.isDark) lerp(t.bg, Color.Black, 0.5f) else t.bg
    val soft = if (t.isDark) Color(0xFFCFE0DA) else t.text
    val second = t.primaryStops.lastOrNull() ?: t.accent
    // Frost: the palette's aurora behind the alarm (its white-ink emphasis leaves the colour to the backdrop); other themes keep the two radial glows.
    val aurora = themed && t.isGlass
    // The ripples and the halo take the palette's first colour at full strength, so the ring glows in the app's colour while the ink stays white.
    val ringTint = if (aurora) t.glow.firstOrNull()?.color?.copy(alpha = 1f) ?: t.accent else if (themed) t.accent else Color.White
    Box(Modifier.fillMaxSize().background(bg).then(if (themed && !aurora) Modifier.drawBehind { alarmGlow(t.accent, second) } else Modifier)) {
    if (aurora) AuroraBackground(t.glow, emptyList(), Ambience.OFF, ALARM_AURORA_MOVING, Modifier.fillMaxSize())
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        // The content is centred in the space above the slider; when it does not fit (large text) it scrolls.
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            // Padding of the halo's reach: the scroll container clips, and must not cut the glow flat at the ring's edge.
            Column(Modifier.testTag("alarm-scroll").verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = pulseReach()), horizontalAlignment = Alignment.CenterHorizontally) {
                val ring = ringTint
                Box(Modifier.size(120.dp).testTag("alarm-ring").drawBehind { ringHalo(ring) }.border(3.dp, t.accent, CircleShape), contentAlignment = Alignment.Center) {
                    // Rings ripple out of the circle while motion is on (two static hairlines under reduced motion); they spill into the halo's reach.
                    PulseRings(3, ring, Modifier.matchParentSize().testTag("alarm-pulse"), maxScale = PULSE_SCALE)
                    Text("${c.count}", Modifier.testTag("alarm-count").opticalCentred(39.7.sp), color = t.accent, fontSize = 39.7.sp, fontWeight = FontWeight.ExtraBold)
                }
                Spacer(Modifier.height(28.dp))
                Text(
                    AlarmText.title(c.count), Modifier.testTag("alarm-title"), color = t.text, fontSize = 33.6.sp, letterSpacing = (-0.8).sp,
                    fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(9.dp))
                Text(c.movieLine, color = soft, fontSize = 16.sp, textAlign = TextAlign.Center)
                // The ticket follows the alarm's own tokens (high contrast included) and sits on the alarm's own background.
                if (c.startsAtMs > 0) CompositionLocalProvider(LocalSeatCueTokens provides t) {
                    ShowTicket(Instant.ofEpochMilli(c.startsAtMs), c.venueName, c.screen, c.format, now, Modifier.padding(top = 12.dp), stubScale = 1.2f)
                }
                FlowRow(
                    Modifier.padding(vertical = 21.dp), horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    SeatSelection.sortedIds(c.seatIds).forEach {
                        // 47.9 dp tall as before (9 dp + a 1.3 x 23 sp line + 9 dp); the 15.6 dp above the capitals and below the baseline are visible gaps.
                        Box(Modifier.testTag("seat-chip").semantics(mergeDescendants = true) {}.clip(RoundedCornerShape(15.dp, 15.dp, 7.6.dp, 7.6.dp)).background(t.accent)) {
                            Text(
                                it, Modifier.opticalPadding(top = 15.6.dp, bottom = 15.6.dp, fontSize = 23.sp, start = 15.dp, end = 15.dp).testTag("seat-chip-text"),
                                color = chipText, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1,
                            )
                        }
                    }
                }
                if (c.areaLine.isNotEmpty()) Text(c.areaLine, Modifier.testTag("alarm-area"), color = t.muted, fontSize = 14.5.sp, textAlign = TextAlign.Center)
            }
        }
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            GlowTrailKnob(
                onBook, accent = t.accent, text = t.text, muted = t.muted, knobBrush = t.primaryBrush, onKnob = t.onPrimary, label = "Slide to book",
                actionLabel = "Book on BookMyShow", glow = themed,
            )
            // Wraps (the second link drops to its own line) when large text leaves no room for both side by side.
            FlowRow(Modifier.padding(top = 8.dp).testTag("alarm-links"), horizontalArrangement = Arrangement.Center, itemVerticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AlarmLink("See seats first", t.muted, onSeeSeats)
                    Text("·", color = t.muted, fontSize = 15.3.sp)
                }
                AlarmLink("Dismiss", t.muted, onDismiss)
            }
        }
    }
    }
}

@androidx.compose.runtime.Composable
private fun AlarmLink(label: String, color: Color, onClick: () -> Unit) {
    Box(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
        Text(label, Modifier.testTag("alarm-link-text").opticalCentred(15.3.sp), color = color, fontSize = 15.3.sp, textAlign = TextAlign.Center)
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

/** Static ring glow: a radial fade and one soft disc, both inside [haloReach] of the ring's edge. */
private fun DrawScope.ringHalo(color: Color) {
    val r = size.minDimension / 2f
    val reach = haloReach().toPx()
    drawCircle(Brush.radialGradient(0f to color.copy(alpha = 0.35f), 1f to Color.Transparent, center = center, radius = r + reach), radius = r + reach)
    drawCircle(color.copy(alpha = 0.08f), r + reach * 0.4f)
}
