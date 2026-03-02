package com.abc.game_elective

import android.animation.*
import android.content.Context
import android.graphics.*
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.util.DisplayMetrics
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View

/**
 * Main game canvas.
 * All sizes are computed in dp → px so the game looks correct on every screen.
 */
class GameView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    // ─── Game states ──────────────────────────────────────────────────────────
    enum class State { MENU, DIFFICULTY, PLAYING, PAUSED, GAME_OVER, LEADERBOARD }

    // ─── Density helper ───────────────────────────────────────────────────────
    private val dm: DisplayMetrics = context.resources.displayMetrics
    private fun dp(v: Float) = v * dm.density

    // Responsive helpers – sized relative to screen once onSizeChanged fires
    // sp = scale-independent pixel clamped to readable range
    private fun sp(fraction: Float): Float =       // fraction of screenW
        (screenW * fraction / dm.scaledDensity * dm.scaledDensity)
            .coerceIn(dp(10f), dp(32f))
    private fun sw(fraction: Float) = screenW * fraction   // fraction of width
    private fun sh(fraction: Float) = screenH * fraction   // fraction of height

    // ─── Gameplay objects ─────────────────────────────────────────────────────
    private val ball       = GameBall()
    private val obstacles  = mutableListOf<Obstacle>()
    private val particles  = ParticleSystem()
    private val difficulty = DifficultyManager()
    private val scores     = ScoreManager(context)

    // ─── Game state ───────────────────────────────────────────────────────────
    private var state          = State.MENU
    private var score          = 0
    private var level          = 1
    private var hitCount       = 0          // total hits this level cycle
    private var transitioning  = false
    private var newBestScore   = false

    // Level-up flash
    private var levelFlashAlpha = 0f
    private var levelFlashText  = ""

    // ─── UI metrics (set once in onSizeChanged) ───────────────────────────────
    private var screenW = 0
    private var screenH = 0

    // positions used by touch for difficulty buttons
    private val diffButtonRects = Array(4) { RectF() }

    // ─── Screen shake ─────────────────────────────────────────────────────────
    private var shakeAmt  = 0f
    private var shakeX    = 0f
    private var shakeY    = 0f

    // ─── Colours / palette ────────────────────────────────────────────────────
    private val obstaclePalette = intArrayOf(
        0xFF2196F3.toInt(), 0xFF4CAF50.toInt(), 0xFFFF9800.toInt(),
        0xFFE91E63.toInt(), 0xFF00BCD4.toInt(), 0xFFFFEB3B.toInt(),
        0xFF9C27B0.toInt(), 0xFFFF5722.toInt(), 0xFF00E676.toInt(),
        0xFFFF4081.toInt()
    )

    // ─── Paints (reused, never re-allocated per frame) ────────────────────────
    private val p   = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp  = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val rp  = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
    }

    // ─── Gesture ──────────────────────────────────────────────────────────────
    private val gesture = GestureDetector(context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent,
                                 vx: Float, vy: Float): Boolean {
                if (state == State.PLAYING && ball.dragging) {
                    ball.applyFling(vx, vy)
                }
                return true
            }
        })

    // ─── Handler for deferred work ────────────────────────────────────────────
    private val handler = Handler(Looper.getMainLooper())

    // ─── Background gradient (built once in onSizeChanged) ───────────────────
    private var bgGradient: LinearGradient? = null
    private var menuBg:     LinearGradient? = null

    // ─── Init ─────────────────────────────────────────────────────────────────
    init { setLayerType(LAYER_TYPE_HARDWARE, null) }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        screenW = w; screenH = h

        // Resolution-independent ball radius: ~5% of the shorter side
        ball.radius = (w.coerceAtMost(h) * 0.055f).coerceIn(dp(22f), dp(38f))

        bgGradient = LinearGradient(0f, 0f, 0f, h.toFloat(),
            intArrayOf(0xFF0D0D1A.toInt(), 0xFF0A1628.toInt(), 0xFF0D0D1A.toInt()),
            null, Shader.TileMode.CLAMP)

        menuBg = LinearGradient(0f, 0f, 0f, h.toFloat(),
            intArrayOf(0xFF0D47A1.toInt(), 0xFF1565C0.toInt(), 0xFF0A0A2E.toInt()),
            null, Shader.TileMode.CLAMP)

        buildDiffButtonRects()

        // Seed ball in middle
        if (ball.x == 0f) { ball.x = w / 2f; ball.y = h * 0.72f }
    }

    private fun buildDiffButtonRects() {
        if (screenW == 0 || screenH == 0) return
        // Button width = 80% of screen, height = 9% of screen height
        val bw     = sw(0.80f)
        val bh     = sh(0.09f).coerceIn(dp(48f), dp(72f))
        val bx     = (screenW - bw) / 2f
        val startY = sh(0.36f)
        val gap    = sh(0.016f)
        diffButtonRects.forEachIndexed { i, r ->
            val top = startY + i * (bh + gap)
            r.set(bx, top, bx + bw, top + bh)
        }
    }

    // ─── Main draw ────────────────────────────────────────────────────────────
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (screenW == 0) { invalidate(); return }

        // Screen shake
        if (shakeAmt > 0.5f) {
            shakeX = ((Math.random() - 0.5) * shakeAmt).toFloat()
            shakeY = ((Math.random() - 0.5) * shakeAmt).toFloat()
            shakeAmt *= 0.8f
        } else { shakeX = 0f; shakeY = 0f; shakeAmt = 0f }
        canvas.translate(shakeX, shakeY)

        when (state) {
            State.MENU        -> drawMenu(canvas)
            State.DIFFICULTY  -> drawDifficulty(canvas)
            State.PLAYING     -> drawGame(canvas)
            State.PAUSED      -> { drawGame(canvas); drawPause(canvas) }
            State.GAME_OVER   -> drawGameOver(canvas)
            State.LEADERBOARD -> drawLeaderboard(canvas)
        }

        invalidate()
    }

    // ─── MENU ─────────────────────────────────────────────────────────────────
    private fun drawMenu(canvas: Canvas) {
        p.shader = menuBg; p.alpha = 255
        canvas.drawRect(0f, 0f, screenW.toFloat(), screenH.toFloat(), p)
        p.shader = null
        drawStars(canvas)

        val cx  = sw(0.5f)
        val cy  = sh(0.30f)
        tp.typeface = Typeface.DEFAULT_BOLD

        // Title shadow
        tp.textSize = sw(0.085f).coerceIn(dp(26f), dp(52f))
        tp.color = 0x44000000; tp.alpha = 100
        canvas.drawText("ANIMATION", cx + dp(3f), cy, tp)
        tp.textSize = sw(0.14f).coerceIn(dp(38f), dp(72f))
        canvas.drawText("MINI GAME", cx + dp(3f), cy + sw(0.11f), tp)

        // Title
        tp.textSize = sw(0.085f).coerceIn(dp(26f), dp(52f))
        tp.color = 0xFF64B5F6.toInt(); tp.alpha = 255
        canvas.drawText("ANIMATION", cx, cy, tp)
        tp.textSize = sw(0.14f).coerceIn(dp(38f), dp(72f))
        tp.color = 0xFFFFFFFF.toInt()
        canvas.drawText("MINI GAME", cx, cy + sw(0.11f), tp)

        // Subtitle
        tp.typeface = Typeface.DEFAULT
        tp.textSize = sw(0.038f).coerceIn(dp(12f), dp(20f))
        tp.color = 0xFFB0BEC5.toInt()
        canvas.drawText("Spring  •  Fling  •  Collision", cx, cy + sw(0.19f), tp)

        // Best score card
        val cardTop = sh(0.52f)
        val cardBot = cardTop + sh(0.10f)
        drawCard(canvas, sw(0.12f), cardTop, sw(0.88f), cardBot, 0x22FFFFFF)
        tp.textSize = sw(0.032f).coerceIn(dp(11f), dp(18f))
        tp.color = 0xFF90A4AE.toInt()
        canvas.drawText("BEST SCORE", cx, cardTop + (cardBot - cardTop) * 0.35f, tp)
        tp.typeface = Typeface.DEFAULT_BOLD
        tp.textSize = sw(0.062f).coerceIn(dp(20f), dp(36f))
        tp.color = 0xFFFFD700.toInt()
        canvas.drawText("${scores.getBestScore()}", cx, cardTop + (cardBot - cardTop) * 0.78f, tp)

        // Tap to start – pulse
        val pulse = (0.6f + 0.4f * kotlin.math.sin(System.currentTimeMillis() * 0.003).toFloat())
        tp.typeface = Typeface.DEFAULT_BOLD
        tp.textSize = sw(0.042f).coerceIn(dp(14f), dp(24f))
        tp.color = 0xFF4CAF50.toInt(); tp.alpha = (pulse * 255).toInt()
        canvas.drawText("▶   TAP TO START", cx, sh(0.76f), tp)
        tp.alpha = 255
    }

    // ─── DIFFICULTY ───────────────────────────────────────────────────────────
    private val diffColors = intArrayOf(
        0xFF43A047.toInt(), 0xFF1E88E5.toInt(),
        0xFFE53935.toInt(), 0xFF6A1B9A.toInt()
    )
    private val diffLabels = arrayOf("🟢  EASY", "🟡  NORMAL", "🔴  HARD", "⚫  EXTREME")
    private val diffSubs   = arrayOf(
        "2 targets • slow ball",
        "3 targets • medium ball",
        "4 targets • fast ball",
        "5 targets • very fast"
    )

    private fun drawDifficulty(canvas: Canvas) {
        p.shader = bgGradient; p.alpha = 255
        canvas.drawRect(0f, 0f, screenW.toFloat(), screenH.toFloat(), p)
        p.shader = null
        drawStars(canvas)

        val cx = sw(0.5f)
        tp.typeface = Typeface.DEFAULT_BOLD
        tp.textSize = sw(0.062f).coerceIn(dp(18f), dp(32f))
        tp.color = 0xFFFFFFFF.toInt(); tp.alpha = 255
        canvas.drawText("SELECT DIFFICULTY", cx, sh(0.16f), tp)

        tp.typeface = Typeface.DEFAULT
        tp.textSize = sw(0.034f).coerceIn(dp(11f), dp(18f))
        tp.color = 0xFF78909C.toInt()
        canvas.drawText("Choose your challenge", cx, sh(0.16f) + sw(0.058f), tp)

        diffButtonRects.forEachIndexed { i, r ->
            val col = diffColors[i]
            val cornerR = (r.height() * 0.3f).coerceIn(dp(10f), dp(20f))

            // shadow
            p.color = 0x33000000; p.alpha = 80
            canvas.drawRoundRect(r.left + dp(3f), r.top + dp(4f),
                r.right + dp(3f), r.bottom + dp(4f), cornerR, cornerR, p)
            // gradient fill
            p.shader = LinearGradient(r.left, r.top, r.right, r.bottom,
                lightenColor(col, 0.25f), darkenColor(col, 0.2f), Shader.TileMode.CLAMP)
            p.alpha = 255
            canvas.drawRoundRect(r, cornerR, cornerR, p)
            p.shader = null
            // rim
            rp.color = lightenColor(col, 0.5f)
            rp.strokeWidth = dp(1.5f); rp.alpha = 120
            canvas.drawRoundRect(r, cornerR, cornerR, rp)

            // Main label – ~35% of button height
            val labelSize = (r.height() * 0.34f).coerceIn(dp(14f), dp(26f))
            tp.typeface = Typeface.DEFAULT_BOLD
            tp.textSize = labelSize; tp.color = 0xFFFFFFFF.toInt(); tp.alpha = 255
            canvas.drawText(diffLabels[i], cx, r.centerY() - r.height() * 0.08f, tp)

            // Sub label – ~20% of button height
            val subSize = (r.height() * 0.22f).coerceIn(dp(10f), dp(16f))
            tp.typeface = Typeface.DEFAULT
            tp.textSize = subSize; tp.color = 0xDDFFFFFF.toInt()
            canvas.drawText(diffSubs[i], cx, r.centerY() + r.height() * 0.26f, tp)
        }

        // Back hint
        tp.typeface = Typeface.DEFAULT
        tp.textSize = sw(0.030f).coerceIn(dp(10f), dp(16f))
        tp.color = 0xFF546E7A.toInt(); tp.alpha = 180
        canvas.drawText("← Tap below to go back", cx, sh(0.96f), tp)
        tp.alpha = 255
    }

    // ─── GAME ─────────────────────────────────────────────────────────────────
    private fun drawGame(canvas: Canvas) {
        // Background
        p.shader = bgGradient; p.alpha = 255
        canvas.drawRect(0f, 0f, screenW.toFloat(), screenH.toFloat(), p)
        p.shader = null
        drawGrid(canvas)

        // Update
        if (state == State.PLAYING) {
            ball.update(screenW, screenH, difficulty.friction(), difficulty.restitution())
            obstacles.forEach { it.update() }
            particles.update()

            // Ball trail at high speed
            if (ball.speed() > dp(5f)) {
                particles.createTrail(ball.x, ball.y, ball.baseColor)
            }

            checkCollisions()
        }

        // Draw
        particles.draw(canvas, p)
        obstacles.forEach { it.draw(canvas, dm.density) }
        ball.draw(canvas, p)

        // HUD
        drawHUD(canvas)

        // Level flash
        if (levelFlashAlpha > 0f) {
            tp.typeface = Typeface.DEFAULT_BOLD
            tp.textSize = sw(0.08f).coerceIn(dp(24f), dp(44f))
            tp.color = 0xFFFFFFFF.toInt()
            tp.alpha = (levelFlashAlpha * 255).toInt()
            canvas.drawText(levelFlashText, sw(0.5f), sh(0.5f), tp)
            levelFlashAlpha = (levelFlashAlpha - 0.02f).coerceAtLeast(0f)
        }
    }

    private fun drawHUD(canvas: Canvas) {
        val pad   = sw(0.04f)
        val cardT = sh(0.03f)
        val cardH = sh(0.09f).coerceIn(dp(48f), dp(72f))
        val cardB = cardT + cardH
        val mid   = cardT + cardH * 0.5f

        // ── Left card: score ──────────────────────────────────────────────────
        drawCard(canvas, pad, cardT, sw(0.48f), cardB, 0x99000000.toInt())

        tp.typeface = Typeface.DEFAULT
        tp.textSize = sw(0.028f).coerceIn(dp(9f), dp(14f))
        tp.color = 0xFF90A4AE.toInt(); tp.alpha = 255
        canvas.drawText("SCORE", sw(0.24f), cardT + cardH * 0.30f, tp)

        tp.typeface = Typeface.DEFAULT_BOLD
        tp.textSize = sw(0.055f).coerceIn(dp(18f), dp(30f))
        tp.color = 0xFFFFFFFF.toInt()
        canvas.drawText("$score", sw(0.24f), mid + sw(0.022f), tp)

        // ── Middle card: level ────────────────────────────────────────────────
        drawCard(canvas, sw(0.36f), cardT, sw(0.64f), cardB, 0x99000000.toInt())

        tp.typeface = Typeface.DEFAULT
        tp.textSize = sw(0.028f).coerceIn(dp(9f), dp(14f))
        tp.color = 0xFF90A4AE.toInt()
        canvas.drawText(difficulty.displayName().uppercase(), sw(0.5f), cardT + cardH * 0.30f, tp)

        tp.typeface = Typeface.DEFAULT_BOLD
        tp.textSize = sw(0.048f).coerceIn(dp(16f), dp(26f))
        tp.color = 0xFFFFD700.toInt()
        canvas.drawText("LVL $level", sw(0.5f), mid + sw(0.018f), tp)

        // ── Right card: speed bar ─────────────────────────────────────────────
        drawCard(canvas, sw(0.52f), cardT, sw(0.96f), cardB, 0x99000000.toInt())

        tp.typeface = Typeface.DEFAULT
        tp.textSize = sw(0.028f).coerceIn(dp(9f), dp(14f))
        tp.color = 0xFF90A4AE.toInt()
        canvas.drawText("SPEED", sw(0.74f), cardT + cardH * 0.30f, tp)

        val maxSpeed  = dp(18f)
        val ratio     = (ball.speed() / maxSpeed).coerceIn(0f, 1f)
        val barL      = sw(0.54f); val barR = sw(0.94f)
        val barY      = mid - dp(4f); val barH = dp(8f)
        p.color = 0x44FFFFFF; p.alpha = 80
        canvas.drawRoundRect(barL, barY, barR, barY + barH, dp(4f), dp(4f), p)
        p.color = interpolateColor(0xFF4CAF50.toInt(), 0xFFFF5252.toInt(), ratio)
        p.alpha = 255
        canvas.drawRoundRect(barL, barY, barL + (barR - barL) * ratio, barY + barH, dp(4f), dp(4f), p)

        // ── Hits pill ─────────────────────────────────────────────────────────
        if (hitCount > 0) {
            val pillCy = sh(0.145f)
            val pillW  = sw(0.30f)
            val pillH  = sh(0.035f).coerceIn(dp(18f), dp(28f))
            p.color = 0xDD1565C0.toInt(); p.alpha = 220
            canvas.drawRoundRect(sw(0.5f) - pillW / 2, pillCy - pillH / 2,
                sw(0.5f) + pillW / 2, pillCy + pillH / 2, pillH / 2, pillH / 2, p)
            tp.typeface = Typeface.DEFAULT_BOLD
            tp.textSize = sw(0.030f).coerceIn(dp(10f), dp(16f))
            tp.color = 0xFFFFFFFF.toInt(); tp.alpha = 255
            canvas.drawText("HITS: $hitCount", sw(0.5f), pillCy + sw(0.012f), tp)
        }
    }

    // ─── PAUSE ────────────────────────────────────────────────────────────────
    private fun drawPause(canvas: Canvas) {
        p.color = 0xBB000000.toInt(); p.alpha = 185
        canvas.drawRect(0f, 0f, screenW.toFloat(), screenH.toFloat(), p)

        val cx = sw(0.5f); val cy = sh(0.5f)
        tp.typeface = Typeface.DEFAULT_BOLD
        tp.textSize = sw(0.11f).coerceIn(dp(32f), dp(56f))
        tp.color = 0xFFFFFFFF.toInt(); tp.alpha = 255
        canvas.drawText("PAUSED", cx, cy - sh(0.06f), tp)

        tp.typeface = Typeface.DEFAULT
        tp.textSize = sw(0.042f).coerceIn(dp(14f), dp(22f))
        tp.color = 0xFFCFD8DC.toInt()
        canvas.drawText("Score: $score    Level: $level", cx, cy + sh(0.04f), tp)

        tp.typeface = Typeface.DEFAULT_BOLD
        tp.textSize = sw(0.038f).coerceIn(dp(13f), dp(20f))
        tp.color = 0xFF4CAF50.toInt()
        canvas.drawText("Tap to Resume", cx, cy + sh(0.12f), tp)
    }

    // ─── GAME OVER ────────────────────────────────────────────────────────────
    private fun drawGameOver(canvas: Canvas) {
        p.shader = bgGradient; p.alpha = 255
        canvas.drawRect(0f, 0f, screenW.toFloat(), screenH.toFloat(), p)
        p.shader = null
        drawStars(canvas)

        val cx   = sw(0.5f)
        val pad  = sw(0.06f)
        tp.typeface = Typeface.DEFAULT_BOLD

        // Title
        tp.textSize = sw(0.09f).coerceIn(dp(28f), dp(48f))
        tp.color = 0xFFFF5252.toInt(); tp.alpha = 255
        canvas.drawText("GAME OVER", cx, sh(0.14f), tp)

        // Score card
        val cTop = sh(0.20f)
        val cBot = sh(0.62f)
        val cH   = cBot - cTop
        drawCard(canvas, pad, cTop, screenW - pad, cBot, 0x22FFFFFF)

        tp.textSize = sw(0.032f).coerceIn(dp(11f), dp(17f))
        tp.color = 0xFF90A4AE.toInt()
        canvas.drawText("FINAL SCORE", cx, cTop + cH * 0.10f, tp)

        tp.textSize = sw(0.10f).coerceIn(dp(32f), dp(56f))
        tp.color = 0xFFFFFFFF.toInt()
        canvas.drawText("$score", cx, cTop + cH * 0.30f, tp)

        if (newBestScore) {
            tp.textSize = sw(0.036f).coerceIn(dp(12f), dp(20f))
            tp.color = 0xFFFFD700.toInt()
            canvas.drawText("★  NEW BEST!  ★", cx, cTop + cH * 0.40f, tp)
        }

        drawDivider(canvas, cx - sw(0.15f), cTop + cH * 0.46f, cx + sw(0.15f))

        tp.textSize = sw(0.032f).coerceIn(dp(11f), dp(17f)); tp.color = 0xFF90A4AE.toInt()
        canvas.drawText("Level Reached", cx, cTop + cH * 0.54f, tp)
        tp.textSize = sw(0.055f).coerceIn(dp(18f), dp(30f)); tp.color = 0xFFFFD700.toInt()
        canvas.drawText("$level", cx, cTop + cH * 0.64f, tp)

        drawDivider(canvas, cx - sw(0.15f), cTop + cH * 0.70f, cx + sw(0.15f))

        tp.textSize = sw(0.032f).coerceIn(dp(11f), dp(17f)); tp.color = 0xFF90A4AE.toInt()
        canvas.drawText("All-time Best", cx, cTop + cH * 0.78f, tp)
        tp.textSize = sw(0.048f).coerceIn(dp(15f), dp(26f)); tp.color = 0xFFFFFFFF.toInt()
        canvas.drawText("${scores.getBestScore()}", cx, cTop + cH * 0.88f, tp)

        val rank = scores.getScoreRank(score)
        if (rank in 1..10) {
            tp.textSize = sw(0.034f).coerceIn(dp(11f), dp(18f)); tp.color = 0xFFFFD700.toInt()
            canvas.drawText("Ranked #$rank on leaderboard!", cx, cTop + cH * 0.97f, tp)
        }

        // ── Buttons ───────────────────────────────────────────────────────────
        val btnT1 = cBot + sh(0.022f)
        val btnB1 = btnT1 + sh(0.075f).coerceIn(dp(44f), dp(64f))
        val btnT2 = btnB1 + sh(0.014f)
        val btnB2 = btnT2 + sh(0.065f).coerceIn(dp(38f), dp(56f))

        val btnLabelSize = sw(0.038f).coerceIn(dp(13f), dp(20f))

        drawButton(canvas, pad, btnT1, cx - sw(0.02f), btnB1,
            0xFF4CAF50.toInt(), "▶  PLAY AGAIN", btnLabelSize)
        drawButton(canvas, cx + sw(0.02f), btnT1, screenW - pad, btnB1,
            0xFF1E88E5.toInt(), "🏆  LEADERBOARD", btnLabelSize * 0.88f)
        drawButton(canvas, sw(0.20f), btnT2, sw(0.80f), btnB2,
            0x55FFFFFF, "MENU", btnLabelSize)
    }

    // ─── LEADERBOARD ─────────────────────────────────────────────────────────
    private fun drawLeaderboard(canvas: Canvas) {
        p.shader = bgGradient; p.alpha = 255
        canvas.drawRect(0f, 0f, screenW.toFloat(), screenH.toFloat(), p)
        p.shader = null; drawStars(canvas)

        val cx = sw(0.5f)
        tp.typeface = Typeface.DEFAULT_BOLD
        tp.textSize = sw(0.062f).coerceIn(dp(18f), dp(32f))
        tp.color = 0xFFFFFFFF.toInt(); tp.alpha = 255
        canvas.drawText("🏆  LEADERBOARD", cx, sh(0.07f), tp)

        val list = scores.getTopScores(10)
        if (list.isEmpty()) {
            tp.typeface = Typeface.DEFAULT
            tp.textSize = sw(0.038f).coerceIn(dp(12f), dp(20f))
            tp.color = 0xFF78909C.toInt()
            canvas.drawText("No scores yet – play to get on board!", cx, sh(0.5f), tp)
        } else {
            val startY  = sh(0.11f)
            val rowH    = ((screenH - startY - sh(0.08f)) / list.size).coerceIn(dp(38f), dp(56f))
            val rowGap  = sh(0.008f)

            list.forEachIndexed { i, e ->
                val rowTop = startY + i * (rowH + rowGap)
                val rowBot = rowTop + rowH

                val rowColor = when (i) {
                    0 -> 0xFF9A7D0A.toInt()
                    1 -> 0xFF6D7580.toInt()
                    2 -> 0xFF6E3B14.toInt()
                    else -> 0x22FFFFFF
                }
                drawCard(canvas, sw(0.04f), rowTop, sw(0.96f), rowBot, rowColor)

                val textY   = rowTop + (rowBot - rowTop) * 0.65f
                val alpha   = (255 - i * 14).coerceAtLeast(130)
                val tSize   = (rowH * 0.38f).coerceIn(dp(12f), dp(20f))

                val medal = when (i) { 0 -> "🥇"; 1 -> "🥈"; 2 -> "🥉"; else -> "${i+1}." }
                val medalColor = when (i) {
                    0 -> 0xFFFFD700.toInt(); 1 -> 0xFFC0C0C0.toInt()
                    2 -> 0xFFCD7F32.toInt(); else -> 0xFFCFD8DC.toInt()
                }
                tp.typeface = Typeface.DEFAULT_BOLD
                tp.textSize = tSize; tp.color = medalColor; tp.alpha = alpha
                canvas.drawText(medal, sw(0.12f), textY, tp)

                tp.textSize = tSize * 1.05f; tp.color = 0xFFFFFFFF.toInt()
                canvas.drawText("${e.score}", sw(0.32f), textY, tp)

                tp.typeface = Typeface.DEFAULT; tp.textSize = tSize * 0.82f
                tp.color = 0xFFB0BEC5.toInt()
                canvas.drawText("Lvl ${e.level}  •  ${e.difficulty}", sw(0.72f), textY, tp)
            }
        }

        tp.typeface = Typeface.DEFAULT
        tp.textSize = sw(0.034f).coerceIn(dp(11f), dp(18f))
        tp.color = 0xFF4CAF50.toInt(); tp.alpha = 200
        canvas.drawText("Tap anywhere to go back", cx, sh(0.96f), tp)
        tp.alpha = 255
    }

    // ─── Collision detection ──────────────────────────────────────────────────
    private fun checkCollisions() {
        val snap = obstacles.filter { it.isActive }.toList()
        for (ob in snap) {
            val dx = ball.x - ob.x; val dy = ball.y - ob.y
            val dist = kotlin.math.sqrt(dx * dx + dy * dy)
            if (dist < ball.radius + ob.radius) {
                hitObstacle(ob)
            }
        }
        if (obstacles.isNotEmpty() && obstacles.none { it.isActive }) {
            handler.post { finishLevel() }
        }
    }

    private fun hitObstacle(ob: Obstacle) {
        if (!ob.isActive || state != State.PLAYING || transitioning) return
        ob.isActive = false
        val pts = difficulty.pointValue(ob.points, level)
        score += pts
        hitCount++

        // Animations
        shakeAmt = dp(8f)
        particles.createExplosion(ob.x, ob.y, ob.color, 14)
        startCollisionAnimation()

        // Keep pool filled
        handler.postDelayed({
            if (state == State.PLAYING && !transitioning) {
                val needed = difficulty.obstacleCount(level) - obstacles.count { it.isActive }
                repeat(needed.coerceAtLeast(0)) { spawnObstacle() }
            }
        }, 200)
    }

    private fun finishLevel() {
        if (transitioning || state != State.PLAYING) return
        transitioning = true
        scores.saveScore(score, level, difficulty.displayName())

        if (level >= 20) { endGame(); return }

        level++
        hitCount = 0
        difficulty.onLevelUp(level)

        levelFlashText  = "LEVEL $level!"
        levelFlashAlpha = 1f
        shakeAmt        = dp(12f)

        obstacles.clear()
        handler.postDelayed({
            if (state == State.PLAYING) {
                repeat(difficulty.obstacleCount(level)) { spawnObstacle() }
            }
            transitioning = false
        }, 600)
    }

    private fun endGame() {
        newBestScore = score > scores.getBestScore()
        scores.saveScore(score, level, difficulty.displayName())
        state = State.GAME_OVER
        particles.clear()
        transitioning = false
    }

    // ─── Obstacle spawning ────────────────────────────────────────────────────
    private fun spawnObstacle() {
        if (screenW == 0 || screenH == 0) return
        val r   = dp(28f).coerceIn(dp(22f), dp(38f))
        val col = obstaclePalette[(Math.random() * obstaclePalette.size).toInt()]
        val pts = difficulty.pointValue(10, level)

        val maxAttempts = 20
        var attempt = 0
        var nx: Float; var ny: Float
        do {
            nx = (r + Math.random() * (screenW - 2 * r)).toFloat()
            ny = (r + Math.random() * (screenH * 0.58f - r)).toFloat()
            attempt++
        } while (attempt < maxAttempts && obstacles.any {
                it.isActive && kotlin.math.sqrt(
                    (it.x - nx).let { d -> d * d } + (it.y - ny).let { d -> d * d }
                ) < r + it.radius + dp(10f)
            })

        obstacles += Obstacle(nx, ny, r, col, pts)
    }

    // ─── Animations ───────────────────────────────────────────────────────────
    private var activeAnimSet: AnimatorSet? = null

    private fun startCollisionAnimation() {
        activeAnimSet?.cancel()

        // Scale
        val scaleUp = ObjectAnimator.ofFloat(ball, "animScale", 1f, 1.4f)
            .apply { duration = 120; interpolator = android.view.animation.AccelerateInterpolator() }
        val scaleDown = ObjectAnimator.ofFloat(ball, "animScale", 1.4f, 1f)
            .apply { duration = 250; interpolator = SpringInterpolator(300f, 25f) }
        val scaleSeq = AnimatorSet().apply { playSequentially(scaleUp, scaleDown) }

        // Rotation
        val rotate = ObjectAnimator.ofFloat(ball, "animRotation", 0f, 360f)
            .apply { duration = 400 }

        // Alpha flash
        val alphaFade = ObjectAnimator.ofInt(ball, "animAlpha", 255, 100)
            .apply { duration = 100 }
        val alphaBack = ObjectAnimator.ofInt(ball, "animAlpha", 100, 255)
            .apply { duration = 200 }
        val alphaSeq = AnimatorSet().apply { playSequentially(alphaFade, alphaBack) }

        activeAnimSet = AnimatorSet().apply {
            playTogether(scaleSeq, rotate, alphaSeq)
            start()
        }
    }

    private fun startSpringReturn() {
        if (screenW == 0 || screenH == 0) return
        activeAnimSet?.cancel()

        val homeX = screenW / 2f
        val homeY = screenH * 0.72f
        val interp = SpringInterpolator(200f, 22f)

        val ax = ObjectAnimator.ofFloat(ball, "x", ball.x, homeX)
            .apply { duration = 900; interpolator = interp }
        val ay = ObjectAnimator.ofFloat(ball, "y", ball.y, homeY)
            .apply { duration = 900; interpolator = interp }

        activeAnimSet = AnimatorSet().apply { playTogether(ax, ay); start() }
    }

    // ObjectAnimator property reflections for GameBall
    @Suppress("unused") fun setAnimScale(v: Float)    { ball.animScale    = v }
    @Suppress("unused") fun getAnimScale(): Float     = ball.animScale
    @Suppress("unused") fun setAnimRotation(v: Float) { ball.animRotation = v }
    @Suppress("unused") fun getAnimRotation(): Float  = ball.animRotation
    @Suppress("unused") fun setAnimAlpha(v: Int)      { ball.animAlpha    = v }
    @Suppress("unused") fun getAnimAlpha(): Int       = ball.animAlpha
    @Suppress("unused") fun setX2(v: Float)           { ball.x = v }
    @Suppress("unused") fun getX2(): Float            = ball.x
    @Suppress("unused") fun setY2(v: Float)           { ball.y = v }
    @Suppress("unused") fun getY2(): Float            = ball.y

    // View overrides (keep View working normally)
    override fun setRotation(v: Float) { super.setRotation(v) }
    override fun setAlpha(v: Float)    { super.setAlpha(v) }
    override fun setScaleX(v: Float)   { super.setScaleX(v) }

    // ─── Touch ────────────────────────────────────────────────────────────────
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        gesture.onTouchEvent(ev)
        val tx = ev.x; val ty = ev.y
        when (ev.action) {
            MotionEvent.ACTION_DOWN -> onDown(tx, ty)
            MotionEvent.ACTION_MOVE -> if (state == State.PLAYING && ball.dragging) ball.moveDrag(tx, ty)
            MotionEvent.ACTION_UP   -> onUp(tx, ty)
        }
        performClick()
        return true
    }

    private fun onDown(tx: Float, ty: Float) {
        when (state) {
            State.MENU        -> state = State.DIFFICULTY
            State.DIFFICULTY  -> {
                diffButtonRects.forEachIndexed { i, r ->
                    if (r.contains(tx, ty)) {
                        val levels = DifficultyLevel.entries.toTypedArray()
                        difficulty.setDifficulty(levels[i])
                        startGame()
                    }
                }
                if (ty > screenH * 0.88f) state = State.MENU
            }
            State.PLAYING     -> {
                if (!transitioning && ball.contains(tx, ty)) ball.startDrag(tx, ty)
            }
            State.PAUSED      -> state = State.PLAYING
            State.GAME_OVER   -> {
                val pad  = sw(0.06f)
                val cBot = sh(0.62f)
                val cx   = sw(0.5f)
                val btnT1 = cBot + sh(0.022f)
                val btnB1 = btnT1 + sh(0.075f).coerceIn(dp(44f), dp(64f))
                val btnT2 = btnB1 + sh(0.014f)
                val btnB2 = btnT2 + sh(0.065f).coerceIn(dp(38f), dp(56f))
                val playBtn = RectF(pad,          btnT1, cx - sw(0.02f), btnB1)
                val lbBtn   = RectF(cx + sw(0.02f), btnT1, screenW - pad, btnB1)
                val menuBtn = RectF(sw(0.20f),    btnT2, sw(0.80f),      btnB2)
                when {
                    playBtn.contains(tx, ty)  -> startGame()
                    lbBtn.contains(tx, ty)    -> state = State.LEADERBOARD
                    menuBtn.contains(tx, ty)  -> state = State.MENU
                }
            }
            State.LEADERBOARD -> state = State.MENU
        }
    }

    private fun onUp(@Suppress("UNUSED_PARAMETER") tx: Float, @Suppress("UNUSED_PARAMETER") ty: Float) {
        if (state == State.PLAYING && ball.dragging) {
            ball.endDrag()
            startSpringReturn()
        }
    }

    override fun performClick(): Boolean { super.performClick(); return true }

    // ─── Start / reset game ───────────────────────────────────────────────────
    private fun startGame() {
        state        = State.PLAYING
        score        = 0
        level        = 1
        hitCount     = 0
        transitioning = false
        newBestScore  = false
        levelFlashAlpha = 0f

        difficulty.onLevelUp(1)
        obstacles.clear()
        particles.clear()
        activeAnimSet?.cancel()

        ball.apply {
            x = screenW / 2f; y = screenH * 0.72f
            vx = 0f; vy = 0f
            animScale = 1f; animRotation = 0f; animAlpha = 255
            dragging = false
        }

        repeat(difficulty.obstacleCount(1)) { spawnObstacle() }
    }

    // ─── Drawing helpers ──────────────────────────────────────────────────────
    private fun drawStars(canvas: Canvas) {
        p.shader = null
        // Simple pseudo-random starfield seeded by constant
        val rng = java.util.Random(42)
        repeat(60) {
            val sx = rng.nextFloat() * screenW
            val sy = rng.nextFloat() * screenH
            val sr = rng.nextFloat() * dp(1.5f) + dp(0.5f)
            val sa = rng.nextInt(180) + 60
            p.color = 0xFFFFFFFF.toInt(); p.alpha = sa
            canvas.drawCircle(sx, sy, sr, p)
        }
        p.alpha = 255
    }

    private fun drawGrid(canvas: Canvas) {
        p.color = 0x08FFFFFF; p.alpha = 30
        val step = dp(40f)
        var x = 0f
        while (x <= screenW) {
            canvas.drawLine(x, 0f, x, screenH.toFloat(), p); x += step
        }
        var y = 0f
        while (y <= screenH) {
            canvas.drawLine(0f, y, screenW.toFloat(), y, p); y += step
        }
        p.alpha = 255
    }

    private fun drawCard(canvas: Canvas, l: Float, t: Float, r: Float, b: Float, color: Int) {
        p.color = color; p.alpha = Color.alpha(color)
        canvas.drawRoundRect(l, t, r, b, dp(14f), dp(14f), p)
        p.alpha = 255
    }

    private fun drawDivider(canvas: Canvas, x1: Float, y: Float, x2: Float) {
        rp.color = 0x33FFFFFF; rp.strokeWidth = dp(1f); rp.alpha = 80
        canvas.drawLine(x1, y, x2, y, rp); rp.alpha = 255
    }

    private fun drawButton(canvas: Canvas, l: Float, t: Float, r: Float, b: Float,
                           color: Int, label: String, textSizeDp: Float) {
        p.color = color; p.alpha = Color.alpha(color).coerceAtLeast(220)
        canvas.drawRoundRect(l, t, r, b, dp(12f), dp(12f), p)
        tp.typeface = Typeface.DEFAULT_BOLD; tp.textSize = textSizeDp
        tp.color = 0xFFFFFFFF.toInt(); tp.alpha = 255
        canvas.drawText(label, (l + r) / 2f, (t + b) / 2f + textSizeDp * 0.38f, tp)
    }

    @Suppress("SameParameterValue")
    private fun interpolateColor(c1: Int, c2: Int, t: Float): Int {
        val r = (Color.red(c1)   + (Color.red(c2)   - Color.red(c1))   * t).toInt()
        val g = (Color.green(c1) + (Color.green(c2) - Color.green(c1)) * t).toInt()
        val b = (Color.blue(c1)  + (Color.blue(c2)  - Color.blue(c1))  * t).toInt()
        return Color.argb(255, r, g, b)
    }
}
