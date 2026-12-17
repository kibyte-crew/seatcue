package app.seatcue.ui.motion

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.platform.testTag
import app.seatcue.data.Ambience
import app.seatcue.ui.components.DriftBackground
import app.seatcue.ui.components.LocalHazeState
import app.seatcue.ui.components.tintGlow
import app.seatcue.ui.kit.MockGlow
import app.seatcue.ui.theme.GlowBlob
import app.seatcue.ui.theme.LocalSeatCueTokens
import dev.chrisbanes.haze.hazeSource

/** Test tags telling which branch [AuroraBackground] took. */
object AuroraTags { const val SHADER = "aurora-shader"; const val FALLBACK = "aurora-fallback" }

internal fun auroraSupported(sdk: Int = Build.VERSION.SDK_INT) = sdk >= Build.VERSION_CODES.TIRAMISU

/**
 * Living aurora (spec 5.8): on API 33+ an AGSL [RuntimeShader] paints three flowing noise bands (3-octave value noise, each band
 * a Gaussian curtain whose height sways with the noise) in the theme's glow colours, tinted toward the poster per [ambience].
 * The time uniform advances (capped at ~30 fps) only while motion is enabled and [moving]; otherwise one static frame is drawn.
 * API 30-32 get the drifting glow blobs. Also the Haze source for glass surfaces when a [LocalHazeState] is provided.
 */
@Composable
fun AuroraBackground(glow: List<GlowBlob>, posterColors: List<Color>, ambience: Ambience, moving: Boolean, modifier: Modifier = Modifier) {
    if (motionParked) MockGlow(modifier)
    else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) AuroraShader(glow, posterColors, ambience, moving, modifier.testTag(AuroraTags.SHADER))
    else DriftBackground(glow, posterColors, ambience, moving, modifier.testTag(AuroraTags.FALLBACK))
}

private const val StaticTime = 14f
private const val FrameStepMs = 33L

/**
 * The aurora's time in seconds: advances (capped at ~30 fps) only while continuous motion is running and [moving]; otherwise it
 * rests on one static frame.
 */
@Composable
internal fun rememberAuroraClock(moving: Boolean): State<Float> {
    val running = rememberMotionRunning() && moving
    val time = remember { mutableFloatStateOf(StaticTime) }
    LaunchedEffect(running) {
        if (!running) { time.floatValue = StaticTime; return@LaunchedEffect }
        val origin = time.floatValue
        var start = -1L
        var last = -1L
        while (true) withInfiniteAnimationFrameMillis { now ->
            if (start < 0) start = now
            if (last < 0 || now - last >= FrameStepMs) { last = now; time.floatValue = origin + (now - start) / 1000f }
        }
    }
    return time
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun AuroraShader(glow: List<GlowBlob>, posterColors: List<Color>, ambience: Ambience, moving: Boolean, modifier: Modifier) {
    val blobs = remember(glow, posterColors, ambience) { tintGlow(glow, posterColors, ambience) }
    val bg = LocalSeatCueTokens.current.bg
    val time = rememberAuroraClock(moving)
    val hazeState = LocalHazeState.current
    // Rebuilt only when the colours change; the per-frame work is one uniform write and one drawRect.
    val draw = remember(blobs, bg) {
        Modifier.drawWithCache {
            val shader = runCatching { RuntimeShader(AURORA_AGSL) }.getOrNull()
            if (shader != null) {
                shader.setFloatUniform("uRes", size.width, size.height)
                shader.setFloatUniform("uBg", bg.red, bg.green, bg.blue)
                val fallback = GlowBlob(Color.White, 0f, 0f, 0f)
                val names = arrayOf("uC0", "uC1", "uC2")
                val alphas = FloatArray(3)
                for (k in 0 until 3) {
                    val b = if (blobs.isEmpty()) fallback else blobs[k % blobs.size]
                    shader.setFloatUniform(names[k], b.color.red, b.color.green, b.color.blue)
                    alphas[k] = (b.color.alpha * 1.6f).coerceAtMost(0.85f)
                }
                shader.setFloatUniform("uA", alphas[0], alphas[1], alphas[2])
            }
            val brush = shader?.let { ShaderBrush(it) }
            onDrawBehind {
                if (shader != null && brush != null) {
                    shader.setFloatUniform("uTime", time.value)
                    drawRect(brush)
                } else drawRect(bg)
            }
        }
    }
    Box((if (hazeState != null) modifier.hazeSource(hazeState) else modifier).fillMaxSize().then(draw))
}

private const val AURORA_AGSL = """
uniform float2 uRes;
uniform float uTime;
uniform float3 uBg;
uniform float3 uC0;
uniform float3 uC1;
uniform float3 uC2;
uniform float3 uA;

float hash(float2 p) { return fract(sin(dot(p, float2(127.1, 311.7))) * 43758.5453); }

float noise(float2 p) {
  float2 i = floor(p);
  float2 f = fract(p);
  float2 u = f * f * (3.0 - 2.0 * f);
  return mix(mix(hash(i), hash(i + float2(1.0, 0.0)), u.x),
             mix(hash(i + float2(0.0, 1.0)), hash(i + float2(1.0, 1.0)), u.x), u.y);
}

float fbm(float2 p) {
  float v = 0.0;
  float a = 0.5;
  for (int i = 0; i < 3; i++) {
    v += a * noise(p);
    p = p * 2.03 + float2(17.0, 9.0);
    a *= 0.5;
  }
  return v;
}

float band(float2 uv, float t, float seed, float y0, float speed) {
  float sway = fbm(float2(uv.x * 3.0 + seed, t * speed + seed)) - 0.5;
  float d = uv.y - (y0 + sway * 0.6);
  float core = exp(-d * d * 36.0);
  float curtain = 0.55 + 0.45 * fbm(float2(uv.x * 9.0 + seed * 3.0, t * speed * 2.0 + d * 2.0));
  return core * curtain;
}

half4 main(float2 fc) {
  float2 uv = fc / uRes;
  float3 col = uBg;
  col = mix(col, uC0, clamp(band(uv, uTime, 1.0, 0.20, 0.045) * uA.x, 0.0, 1.0));
  col = mix(col, uC1, clamp(band(uv, uTime, 4.0, 0.42, 0.035) * uA.y, 0.0, 1.0));
  col = mix(col, uC2, clamp(band(uv, uTime, 7.0, 0.66, 0.055) * uA.z, 0.0, 1.0));
  return half4(half3(col), 1.0);
}
"""
