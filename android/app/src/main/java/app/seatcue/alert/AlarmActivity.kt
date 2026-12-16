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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.MainActivity
import kotlin.math.roundToInt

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
            MaterialTheme {
                content?.let { AlarmScreen(it, onOpen = ::openMatch, onDismiss = ::dismiss) }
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

private val Mint = Color(0xFF9FE3CF)
private val Lilac = Color(0xFFB9A8F5)
private val Ink = Color(0xFF08120F)

@androidx.compose.runtime.Composable
private fun AlarmScreen(c: AlarmContent, onOpen: () -> Unit, onDismiss: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0xFF050807))) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(96.dp))
            Box(Modifier.size(96.dp).border(2.dp, Mint, CircleShape), contentAlignment = Alignment.Center) {
                Text("${c.count}", color = Mint, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
            }
            Spacer(Modifier.height(20.dp))
            Text(AlarmText.title(c.count), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(c.movieLine, color = Color(0xFFCFE0DA), fontSize = 15.sp, textAlign = TextAlign.Center)
            Text(c.whenLine, color = Color(0xFFCFE0DA), fontSize = 15.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                c.seatIds.take(6).forEach {
                    Text(
                        it, color = Ink, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp, 10.dp, 5.dp, 5.dp)).background(Mint).padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp, vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            SlideToOpen(onOpen)
            Text(
                "Dismiss · stop ringing", color = Color(0xFF8FA39D), fontSize = 14.sp,
                modifier = Modifier.padding(top = 12.dp).clickable(onClick = onDismiss).padding(12.dp),
            )
        }
    }
}

@androidx.compose.runtime.Composable
private fun SlideToOpen(onOpen: () -> Unit) {
    val knob = 46.dp
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(27.dp)).background(Color.White.copy(alpha = 0.07f))
            .border(1.dp, Mint.copy(alpha = 0.25f), RoundedCornerShape(27.dp)).padding(4.dp),
    ) {
        val travel = with(LocalDensity.current) { (maxWidth - knob).toPx() }
        var dragged by remember { mutableFloatStateOf(0f) }
        Text("Slide to open", color = Color(0xFF8FA39D), fontSize = 14.sp, modifier = Modifier.align(Alignment.Center))
        Box(
            Modifier.offset { IntOffset(dragged.roundToInt(), 0) }.size(knob).clip(CircleShape)
                .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Mint, Lilac)))
                .pointerInput(travel) {
                    detectHorizontalDragGestures(
                        onDragEnd = { if (dragged >= travel * 0.8f) onOpen() else dragged = 0f },
                        onDragCancel = { dragged = 0f },
                    ) { _, delta -> dragged = (dragged + delta).coerceIn(0f, travel) }
                },
            contentAlignment = Alignment.Center,
        ) { Text("›", color = Ink, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold) }
    }
}
