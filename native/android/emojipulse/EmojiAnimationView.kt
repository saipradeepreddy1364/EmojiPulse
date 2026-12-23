package com.emojipulse.app.emojipulse

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

class EmojiAnimationView(
    context: Context,
    private val onAllFinished: () -> Unit
) : View(context) {

    private data class Particle(
        val emoji: String,
        val style: String,
        val startTime: Long,
        val durationMs: Long,
        val startX: Float,
        val startY: Float,
        val vx: Float,
        val vy: Float,
        val gravity: Float,
        val baseSizePx: Float,
        val swayAmpPx: Float,
        val swayFreq: Float,
        val swayPhase: Float,
        val startRotation: Float,
        val spinSpeed: Float,
        val isHero: Boolean = false
    )

    private data class RingWave(
        val startTime: Long,
        val durationMs: Long,
        val cx: Float,
        val cy: Float,
        val maxRadius: Float,
        val color: Int
    )

    private val particles = mutableListOf<Particle>()
    private val rings = mutableListOf<RingWave>()
    private val emojiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT
        color = Color.WHITE
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }

    private var isAnimating = false
    private val maxParticles = 140
    private val density = resources.displayMetrics.density

    fun spawn(emoji: String, style: String, intensity: String, sizeScale: String) {
        val w = if (width > 0) width.toFloat() else resources.displayMetrics.widthPixels.toFloat()
        val h = if (height > 0) height.toFloat() else resources.displayMetrics.heightPixels.toFloat()
        val now = SystemClock.uptimeMillis()

        val countMultiplier = when (intensity) {
            "light" -> 0.55f
            "party" -> 1.65f
            else -> 1.0f
        }
        val sizeMultiplier = when (sizeScale) {
            "small" -> 0.78f
            "large" -> 1.32f
            else -> 1.0f
        }

        // Prevent particle buildup if someone triggers rapidly
        while (particles.size > maxParticles - 28 && particles.isNotEmpty()) {
            particles.removeAt(0)
        }

        when (style) {
            "rain" -> spawnRain(emoji, w, h, now, countMultiplier, sizeMultiplier)
            "burst" -> spawnBurst(emoji, w, h, now, countMultiplier, sizeMultiplier)
            "bounce" -> spawnBounce(emoji, w, h, now, countMultiplier, sizeMultiplier)
            else -> spawnRise(emoji, w, h, now, countMultiplier, sizeMultiplier)
        }

        if (!isAnimating) {
            isAnimating = true
            postInvalidateOnAnimation()
        }
    }

    private fun spawnRain(
        emoji: String,
        w: Float,
        h: Float,
        now: Long,
        countMul: Float,
        sizeMul: Float
    ) {
        val count = (22 * countMul).toInt().coerceIn(10, 40)
        for (i in 0 until count) {
            val delay = Random.nextLong(0, 750)
            val duration = Random.nextLong(1700, 2900)
            val sizeSp = Random.nextFloat() * 20f + 24f
            particles.add(
                Particle(
                    emoji = emoji,
                    style = "rain",
                    startTime = now + delay,
                    durationMs = duration,
                    startX = Random.nextFloat() * w * 0.92f + w * 0.04f,
                    startY = -80f * density - Random.nextFloat() * 140f * density,
                    vx = 0f,
                    vy = h + 180f * density,
                    gravity = 0f,
                    baseSizePx = sizeSp * density * sizeMul,
                    swayAmpPx = (Random.nextFloat() * 28f + 10f) * density,
                    swayFreq = Random.nextFloat() * 2.2f + 1.0f,
                    swayPhase = Random.nextFloat() * (2f * PI.toFloat()),
                    startRotation = Random.nextFloat() * 30f - 15f,
                    spinSpeed = Random.nextFloat() * 90f - 45f
                )
            )
        }
    }

    private fun spawnBurst(
        emoji: String,
        w: Float,
        h: Float,
        now: Long,
        countMul: Float,
        sizeMul: Float
    ) {
        val cx = w * 0.5f
        val cy = h * 0.58f
        val count = (24 * countMul).toInt().coerceIn(12, 42)

        rings.add(
            RingWave(
                startTime = now,
                durationMs = 620L,
                cx = cx,
                cy = cy,
                maxRadius = w * 0.42f * sizeMul,
                color = Color.argb(170, 255, 198, 92)
            )
        )

        for (i in 0 until count) {
            val angle = (i.toFloat() / count) * (2f * PI.toFloat()) + Random.nextFloat() * 0.35f
            val speed = (Random.nextFloat() * 340f + 160f) * density
            val sizeSp = Random.nextFloat() * 18f + 22f
            particles.add(
                Particle(
                    emoji = emoji,
                    style = "burst",
                    startTime = now + Random.nextLong(0, 90),
                    durationMs = Random.nextLong(1150, 1750),
                    startX = cx,
                    startY = cy,
                    vx = cos(angle) * speed,
                    vy = sin(angle) * speed - 240f * density,
                    gravity = 640f * density,
                    baseSizePx = sizeSp * density * sizeMul,
                    swayAmpPx = 0f,
                    swayFreq = 0f,
                    swayPhase = 0f,
                    startRotation = Random.nextFloat() * 40f - 20f,
                    spinSpeed = Random.nextFloat() * 240f - 120f
                )
            )
        }
    }

    private fun spawnBounce(
        emoji: String,
        w: Float,
        h: Float,
        now: Long,
        countMul: Float,
        sizeMul: Float
    ) {
        val cx = w * 0.5f
        val cy = h * 0.48f

        rings.add(
            RingWave(
                startTime = now,
                durationMs = 560L,
                cx = cx,
                cy = cy,
                maxRadius = w * 0.36f * sizeMul,
                color = Color.argb(150, 139, 92, 246)
            )
        )

        // Hero spring-pop emoji in center
        particles.add(
            Particle(
                emoji = emoji,
                style = "bounce",
                startTime = now,
                durationMs = 1450L,
                startX = cx,
                startY = cy,
                vx = 0f,
                vy = 0f,
                gravity = 0f,
                baseSizePx = 112f * density * sizeMul,
                swayAmpPx = 0f,
                swayFreq = 0f,
                swayPhase = 0f,
                startRotation = 0f,
                spinSpeed = 0f,
                isHero = true
            )
        )

        // Smaller orbiting mini-emojis
        val count = (14 * countMul).toInt().coerceIn(8, 24)
        for (i in 0 until count) {
            val angle = (i.toFloat() / count) * (2f * PI.toFloat())
            val dist = (Random.nextFloat() * 140f + 100f) * density * sizeMul
            particles.add(
                Particle(
                    emoji = emoji,
                    style = "bounce",
                    startTime = now + Random.nextLong(40, 180),
                    durationMs = Random.nextLong(1000, 1500),
                    startX = cx,
                    startY = cy,
                    vx = cos(angle) * dist,
                    vy = sin(angle) * dist,
                    gravity = 0f,
                    baseSizePx = (Random.nextFloat() * 14f + 22f) * density * sizeMul,
                    swayAmpPx = 0f,
                    swayFreq = 0f,
                    swayPhase = 0f,
                    startRotation = Random.nextFloat() * 30f - 15f,
                    spinSpeed = Random.nextFloat() * 140f - 70f,
                    isHero = false
                )
            )
        }
    }

    private fun spawnRise(
        emoji: String,
        w: Float,
        h: Float,
        now: Long,
        countMul: Float,
        sizeMul: Float
    ) {
        val count = (18 * countMul).toInt().coerceIn(8, 34)
        for (i in 0 until count) {
            val delay = Random.nextLong(0, 680)
            val duration = Random.nextLong(1600, 2600)
            val sizeSp = Random.nextFloat() * 20f + 24f
            particles.add(
                Particle(
                    emoji = emoji,
                    style = "rise",
                    startTime = now + delay,
                    durationMs = duration,
                    startX = Random.nextFloat() * w * 0.88f + w * 0.06f,
                    startY = h + 40f * density + Random.nextFloat() * 60f * density,
                    vx = 0f,
                    vy = -(h * (Random.nextFloat() * 0.35f + 0.65f)),
                    gravity = 0f,
                    baseSizePx = sizeSp * density * sizeMul,
                    swayAmpPx = (Random.nextFloat() * 32f + 12f) * density,
                    swayFreq = Random.nextFloat() * 2.0f + 1.0f,
                    swayPhase = Random.nextFloat() * (2f * PI.toFloat()),
                    startRotation = Random.nextFloat() * 20f - 10f,
                    spinSpeed = Random.nextFloat() * 50f - 25f
                )
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = SystemClock.uptimeMillis()

        // Draw expanding shockwave rings
        val ringIter = rings.iterator()
        while (ringIter.hasNext()) {
            val r = ringIter.next()
            val elapsed = now - r.startTime
            if (elapsed < 0) continue
            val t = elapsed.toFloat() / r.durationMs.toFloat()
            if (t >= 1f) {
                ringIter.remove()
                continue
            }
            val eased = 1f - (1f - t) * (1f - t) * (1f - t)
            val radius = r.maxRadius * eased
            val alpha = ((1f - t) * Color.alpha(r.color)).toInt().coerceIn(0, 255)
            ringPaint.color = Color.argb(alpha, Color.red(r.color), Color.green(r.color), Color.blue(r.color))
            ringPaint.strokeWidth = (10f * (1f - t) + 2f) * density
            canvas.drawCircle(r.cx, r.cy, radius, ringPaint)
        }

        // Draw emoji particles
        val iter = particles.iterator()
        while (iter.hasNext()) {
            val p = iter.next()
            val elapsed = now - p.startTime
            if (elapsed < 0) continue
            val t = elapsed.toFloat() / p.durationMs.toFloat()
            if (t >= 1f) {
                iter.remove()
                continue
            }

            val sec = elapsed / 1000f
            var x = p.startX
            var y = p.startY
            var scale = 1f
            var alpha = 1f
            var rot = p.startRotation + p.spinSpeed * sec

            when (p.style) {
                "rain" -> {
                    x += sin(t * p.swayFreq * 2f * PI.toFloat() + p.swayPhase) * p.swayAmpPx
                    y += p.vy * t
                    scale = 0.9f + 0.15f * sin(t * PI.toFloat())
                    alpha = when {
                        t < 0.08f -> t / 0.08f
                        t > 0.78f -> (1f - t) / 0.22f
                        else -> 1f
                    }
                }
                "burst" -> {
                    val drag = 1f - (1f - exp(-2.2f * sec)) * 0.45f
                    x += p.vx * sec * drag
                    y += p.vy * sec + 0.5f * p.gravity * sec * sec
                    scale = when {
                        t < 0.12f -> 0.4f + (t / 0.12f) * 0.75f
                        else -> 1.15f - t * 0.45f
                    }
                    alpha = if (t > 0.65f) (1f - t) / 0.35f else 1f
                }
                "bounce" -> {
                    if (p.isHero) {
                        val pop = if (t < 0.38f) {
                            val u = t / 0.38f
                            1f + sin(u * PI.toFloat() * 1.5f) * 0.32f * (1f - u)
                        } else {
                            1f - ((t - 0.38f) / 0.62f) * 0.18f
                        }
                        scale = pop
                        y += -24f * density * t
                        rot = sin(t * 4f * PI.toFloat()) * 10f * (1f - t)
                        alpha = when {
                            t < 0.08f -> t / 0.08f
                            t > 0.72f -> (1f - t) / 0.28f
                            else -> 1f
                        }
                    } else {
                        val eased = 1f - (1f - t) * (1f - t) * (1f - t)
                        x += p.vx * eased
                        y += p.vy * eased
                        scale = (1f - t * 0.45f).coerceAtLeast(0.3f)
                        alpha = when {
                            t < 0.1f -> t / 0.1f
                            t > 0.6f -> (1f - t) / 0.4f
                            else -> 1f
                        }
                    }
                }
                else -> { // "rise"
                    x += sin(t * p.swayFreq * 2f * PI.toFloat() + p.swayPhase) * p.swayAmpPx
                    y += p.vy * (1f - (1f - t) * (1f - t))
                    scale = when {
                        t < 0.16f -> 0.45f + (t / 0.16f) * 0.7f
                        else -> 1.15f - t * 0.32f
                    }
                    alpha = when {
                        t < 0.1f -> t / 0.1f
                        t > 0.72f -> (1f - t) / 0.28f
                        else -> 1f
                    }
                }
            }

            emojiPaint.textSize = (p.baseSizePx * scale).coerceAtLeast(8f)
            emojiPaint.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
            val textOffsetY = (emojiPaint.descent() + emojiPaint.ascent()) / 2f

            canvas.save()
            canvas.translate(x, y)
            canvas.rotate(rot)
            canvas.drawText(p.emoji, 0f, -textOffsetY, emojiPaint)
            canvas.restore()
        }

        if (particles.isNotEmpty() || rings.isNotEmpty()) {
            postInvalidateOnAnimation()
        } else {
            isAnimating = false
            onAllFinished()
        }
    }
}
