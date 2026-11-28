package labs.hongducdev.magickit.service

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.annotation.RequiresApi
import labs.hongducdev.magickit.core.honor.GlowPalette

/**
 * Full-screen non-touchable overlay rendering a YOYO-inspired luminous edge aura
 * rising smoothly from the bottom navigation pill using AGSL RuntimeShader (API 33+, 120fps)
 * with a Canvas gradient fallback on API 30-32.
 */
class YoyoGlowOverlayView(context: Context) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var progress: Float = 0f
    private var timeSec: Float = 0f
    private var burstAlpha: Float = 1f
    private var palette: GlowPalette = GlowPalette.GOOGLE_AURORA

    private var activeAnimator: ValueAnimator? = null

    private val agslShader: RuntimeShader? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(YOYO_GLOW_AGSL) }.getOrNull()
        } else {
            null
        }

    fun setPalette(newPalette: GlowPalette) {
        palette = newPalette
        invalidate()
    }

    fun startHoldProgress(durationMs: Long) {
        activeAnimator?.cancel()
        burstAlpha = 1f
        activeAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs.coerceAtLeast(180L)
            interpolator = DecelerateInterpolator(1.3f)
            addUpdateListener { anim ->
                progress = anim.animatedValue as Float
                timeSec = anim.currentPlayTime / 1000f
                invalidate()
            }
            start()
        }
    }

    fun playTriggerBurst(onFinished: () -> Unit) {
        activeAnimator?.cancel()
        val startProgress = progress.coerceAtLeast(0.85f)
        activeAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 320L
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { anim ->
                val f = anim.animatedValue as Float
                progress = startProgress + f * 0.45f
                burstAlpha = (1f - f).coerceIn(0f, 1f)
                timeSec += 0.03f
                invalidate()
            }
            addListener(
                object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        progress = 0f
                        burstAlpha = 1f
                        invalidate()
                        onFinished()
                    }
                },
            )
            start()
        }
    }

    fun cancelGlow(onFinished: () -> Unit) {
        activeAnimator?.cancel()
        val startProgress = progress
        if (startProgress <= 0.01f) {
            progress = 0f
            invalidate()
            onFinished()
            return
        }
        activeAnimator = ValueAnimator.ofFloat(startProgress, 0f).apply {
            duration = 160L
            addUpdateListener { anim ->
                progress = anim.animatedValue as Float
                invalidate()
            }
            addListener(
                object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        progress = 0f
                        invalidate()
                        onFinished()
                    }
                },
            )
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (progress <= 0.005f || width <= 0 || height <= 0) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && agslShader != null) {
            drawAgsl(canvas, agslShader)
        } else {
            drawFallbackCanvas(canvas)
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun drawAgsl(canvas: Canvas, shader: RuntimeShader) {
        val colors = paletteColors(palette)
        shader.setFloatUniform("uResolution", width.toFloat(), height.toFloat())
        shader.setFloatUniform("uProgress", progress)
        shader.setFloatUniform("uAlpha", burstAlpha)
        shader.setFloatUniform("uTime", timeSec)
        shader.setFloatUniform("uColorA", colors[0], colors[1], colors[2])
        shader.setFloatUniform("uColorB", colors[3], colors[4], colors[5])
        shader.setFloatUniform("uColorC", colors[6], colors[7], colors[8])
        paint.shader = shader
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.shader = null
    }

    private fun drawFallbackCanvas(canvas: Canvas) {
        val radius = width * (0.45f + progress * 0.55f)
        val alphaInt = (progress.coerceAtMost(1f) * burstAlpha * 185f).toInt().coerceIn(0, 255)
        val centerColor = when (palette) {
            GlowPalette.GOOGLE_AURORA -> Color.argb(alphaInt, 66, 133, 244)
            GlowPalette.YOYO_CYAN -> Color.argb(alphaInt, 0, 212, 255)
            GlowPalette.MONOCHROME -> Color.argb(alphaInt, 240, 244, 255)
        }
        val midColor = when (palette) {
            GlowPalette.GOOGLE_AURORA -> Color.argb((alphaInt * 0.65f).toInt(), 168, 85, 247)
            GlowPalette.YOYO_CYAN -> Color.argb((alphaInt * 0.65f).toInt(), 59, 130, 246)
            GlowPalette.MONOCHROME -> Color.argb((alphaInt * 0.45f).toInt(), 180, 190, 210)
        }
        paint.shader = RadialGradient(
            width / 2f,
            height.toFloat(),
            radius.coerceAtLeast(1f),
            intArrayOf(centerColor, midColor, Color.TRANSPARENT),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, height - radius, width.toFloat(), height.toFloat(), paint)
        paint.shader = null
    }

    private fun paletteColors(p: GlowPalette): FloatArray = when (p) {
        GlowPalette.GOOGLE_AURORA -> floatArrayOf(
            0.26f, 0.52f, 0.96f, // Google Blue
            0.66f, 0.33f, 0.97f, // Gemini Violet
            0.06f, 0.78f, 0.95f, // Cyan highlight
        )
        GlowPalette.YOYO_CYAN -> floatArrayOf(
            0.00f, 0.85f, 1.00f, // YOYO Cyan
            0.22f, 0.48f, 1.00f, // Honor Royal Blue
            0.55f, 0.92f, 1.00f, // Ice glow
        )
        GlowPalette.MONOCHROME -> floatArrayOf(
            0.95f, 0.97f, 1.00f,
            0.70f, 0.76f, 0.86f,
            0.85f, 0.88f, 0.95f,
        )
    }

    companion object {
        private const val YOYO_GLOW_AGSL = """
            uniform float2 uResolution;
            uniform float uProgress;
            uniform float uAlpha;
            uniform float uTime;
            uniform float3 uColorA;
            uniform float3 uColorB;
            uniform float3 uColorC;

            half4 main(float2 fragCoord) {
                float2 uv = fragCoord / uResolution;
                float p = clamp(uProgress, 0.0, 1.5);

                // Bottom-center luminous dome rising from the navigation pill
                float2 center = float2(0.5, 1.02);
                float2 d = (uv - center) * float2(1.0, uResolution.y / uResolution.x);
                float dist = length(d);
                float domeRadius = 0.18 + p * 0.42;
                float dome = exp(-pow(dist / max(domeRadius, 0.01), 2.2)) * smoothstep(0.0, 0.15, p);

                // Edge rim aura climbing left/right/bottom borders like YOYO / Gemini
                float bottomDist = 1.0 - uv.y;
                float sideDist = min(uv.x, 1.0 - uv.x);
                float rimHeight = clamp(p * 0.72, 0.0, 0.85);
                float sideMask = smoothstep(0.0, 0.18, rimHeight - bottomDist);
                float sideGlow = exp(-sideDist * 28.0) * sideMask * 0.65;
                float bottomRim = exp(-bottomDist * 22.0) * (0.4 + 0.6 * smoothstep(0.0, 0.3, p));

                // Animated aurora color sweep across X
                float wave = 0.5 + 0.5 * sin(uv.x * 5.2 + uTime * 3.8);
                float wave2 = 0.5 + 0.5 * cos(uv.x * 3.4 - uTime * 2.6 + uv.y * 2.0);
                float3 col = mix(uColorA, uColorB, wave);
                col = mix(col, uColorC, wave2 * 0.45);

                float intensity = clamp(dome * 0.9 + bottomRim * 0.75 + sideGlow, 0.0, 1.0);
                float finalAlpha = intensity * clamp(uAlpha, 0.0, 1.0) * 0.82;
                return half4(col * finalAlpha, finalAlpha);
            }
        """
    }
}
