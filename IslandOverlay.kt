package com.ibrahim.focus

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** أيقونات الأزرار: 0 = إيقاف مؤقت، 1 = متابعة، 2 = إنهاء */
class IcView(c: Context, var kind: Int, var col: Int) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(cv: Canvas) {
        p.color = col
        p.style = Paint.Style.FILL
        val w = width.toFloat()
        val h = height.toFloat()
        val s = Math.min(w, h)
        val cx = w / 2f
        val cy = h / 2f
        when (kind) {
            0 -> {
                val bw = s * 0.13f
                val bh = s * 0.17f * 2f
                val g = s * 0.09f
                cv.drawRoundRect(RectF(cx - g - bw, cy - bh / 2f, cx - g, cy + bh / 2f), bw / 2f, bw / 2f, p)
                cv.drawRoundRect(RectF(cx + g, cy - bh / 2f, cx + g + bw, cy + bh / 2f), bw / 2f, bw / 2f, p)
            }
            1 -> {
                val l = cx - s * 0.12f
                val r = cx + s * 0.2f
                val t = cy - s * 0.22f
                val b = cy + s * 0.22f
                val path = Path()
                path.moveTo(l, t)
                path.lineTo(r, cy)
                path.lineTo(l, b)
                path.close()
                cv.drawPath(path, p)
            }
            else -> {
                val a = s * 0.17f
                cv.drawRoundRect(RectF(cx - a, cy - a, cx + a, cy + a), s * 0.04f, s * 0.04f, p)
            }
        }
    }
}

/**
 * الجزيرة فوق أي شاشة — نفس شكل جزيرة التطبيق (كبسولة سوداء تتمدد عند الضغط)،
 * وتتحرك بحركة سلسة (ظهور بنبضة، تمدد وانكماش، اختفاء ناعم) دون إعادة بناء النافذة.
 * type: نوع النافذة (واجهة إمكانية الوصول أو الظهور فوق التطبيقات).
 */
class IslandOverlay(private val ctx: Context, private val type: Int) {
    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val dens = ctx.resources.displayMetrics.density
    private fun dp(v: Int): Int = (v * dens + 0.5f).toInt()
    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private val miniW = dp(132)
    private val miniH = dp(38)
    private val fullW = Math.min(ctx.resources.displayMetrics.widthPixels - dp(24), dp(400))
    private val fullH = dp(124)

    private var root: FrameLayout? = null
    private var lp: WindowManager.LayoutParams? = null
    private var bg: GradientDrawable? = null
    private var mini: LinearLayout? = null
    private var full: FrameLayout? = null
    private var tMini: TextView? = null
    private var tFull: TextView? = null
    private var title: TextView? = null
    private var label: TextView? = null
    private var dotMini: GradientDrawable? = null
    private var dotFull: GradientDrawable? = null
    private var playIc: IcView? = null
    private var stopBtn: View? = null
    private var expanded = false
    private var prog = 0f
    private var anim: ValueAnimator? = null
    private var exiting = false
    private var sig = ""
    private var lastTxt = ""

    private fun circle(color: Int): GradientDrawable {
        val g = GradientDrawable()
        g.shape = GradientDrawable.OVAL
        g.setColor(color)
        return g
    }

    private fun dotView(): Pair<View, GradientDrawable> {
        val g = circle(Color.WHITE)
        val v = View(ctx)
        v.background = g
        v.layoutParams = LinearLayout.LayoutParams(dp(10), dp(10))
        return Pair(v, g)
    }

    private fun roundBtn(ic: IcView, color: Int, onClick: () -> Unit): FrameLayout {
        val f = FrameLayout(ctx)
        f.background = circle(color)
        f.addView(ic, FrameLayout.LayoutParams(MATCH, MATCH))
        val l = LinearLayout.LayoutParams(dp(48), dp(48))
        l.leftMargin = dp(12)
        f.layoutParams = l
        f.setOnClickListener { onClick() }
        return f
    }

    private fun openApp() {
        try {
            ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        } catch (e: Exception) {}
    }

    private fun refresh() { update(Island.get(ctx)) }

    private fun build() {
        val r = FrameLayout(ctx)
        r.layoutDirection = View.LAYOUT_DIRECTION_LTR
        val b = GradientDrawable()
        b.setColor(Color.BLACK)
        b.cornerRadius = dp(20).toFloat()
        bg = b
        r.background = b
        r.clipChildren = true

        // الشكل المصغّر: نقطة + الوقت
        val m = LinearLayout(ctx)
        m.orientation = LinearLayout.HORIZONTAL
        m.gravity = Gravity.CENTER
        val d1 = dotView()
        dotMini = d1.second
        val t1 = TextView(ctx)
        t1.setTextColor(Color.WHITE)
        t1.textSize = 15f
        t1.typeface = Typeface.DEFAULT_BOLD
        t1.includeFontPadding = false
        t1.setPadding(dp(8), 0, 0, 0)
        m.addView(d1.first)
        m.addView(t1)
        r.addView(m, FrameLayout.LayoutParams(MATCH, MATCH))
        mini = m
        tMini = t1

        // الشكل الموسّع: العنوان + الوقت + الأزرار (بحجم ثابت ويظهر تدريجيًا)
        val f = FrameLayout(ctx)
        f.alpha = 0f
        f.visibility = View.INVISIBLE
        val col = LinearLayout(ctx)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(20), dp(16), dp(20), dp(14))
        val top = LinearLayout(ctx)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        val d2 = dotView()
        dotFull = d2.second
        val ttl = TextView(ctx)
        ttl.setTextColor(0xFFE8ECFA.toInt())
        ttl.textSize = 14f
        ttl.maxLines = 1
        ttl.ellipsize = TextUtils.TruncateAt.END
        ttl.setPadding(dp(8), 0, dp(8), 0)
        ttl.setOnClickListener { openApp() }
        val t2 = TextView(ctx)
        t2.setTextColor(Color.WHITE)
        t2.textSize = 17f
        t2.typeface = Typeface.DEFAULT_BOLD
        top.addView(d2.first)
        top.addView(ttl, LinearLayout.LayoutParams(0, WRAP, 1f))
        top.addView(t2)
        val bot = LinearLayout(ctx)
        bot.orientation = LinearLayout.HORIZONTAL
        bot.gravity = Gravity.CENTER_VERTICAL
        val lab = TextView(ctx)
        lab.setTextColor(0xFF9AA4C4.toInt())
        lab.textSize = 13f
        bot.addView(lab, LinearLayout.LayoutParams(0, WRAP, 1f))
        val pic = IcView(ctx, 0, Color.BLACK)
        bot.addView(roundBtn(pic, Color.WHITE) {
            val st = Island.get(ctx)
            if (st != null) { Island.push(ctx, if (st.p > 0L) "resume" else "pause"); refresh() }
        })
        val sb = roundBtn(IcView(ctx, 2, Color.WHITE), 0xFFE5342F.toInt()) { Island.push(ctx, "stop"); refresh() }
        bot.addView(sb)
        col.addView(top, LinearLayout.LayoutParams(MATCH, WRAP))
        col.addView(View(ctx), LinearLayout.LayoutParams(1, 0, 1f))
        col.addView(bot, LinearLayout.LayoutParams(MATCH, WRAP))
        f.addView(col, FrameLayout.LayoutParams(MATCH, MATCH))
        r.addView(f, FrameLayout.LayoutParams(fullW, fullH, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        full = f
        tFull = t2
        title = ttl
        label = lab
        playIc = pic
        stopBtn = sb

        r.setOnClickListener { toggle() }

        val l = WindowManager.LayoutParams(
            miniW, miniH, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        l.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        l.y = dp(6)
        if (Build.VERSION.SDK_INT >= 28) l.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        try { wm.addView(r, l) } catch (e: Exception) { return }
        root = r
        lp = l
        prog = 0f
        expanded = false
        sig = ""
        lastTxt = ""
        r.alpha = 0f
        r.scaleX = 0.6f
        r.scaleY = 0.6f
        r.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(380).setInterpolator(OvershootInterpolator(1.2f)).start()
    }

    private fun applyProg(p: Float) {
        prog = p
        val r = root ?: return
        val l = lp ?: return
        val q = Math.max(0f, Math.min(1f, p))
        l.width = Math.max(dp(60), (miniW + (fullW - miniW) * p).toInt())
        l.height = Math.max(dp(28), (miniH + (fullH - miniH) * p).toInt())
        bg?.cornerRadius = dp(20) + (dp(34) - dp(20)) * q
        mini?.alpha = Math.max(0f, 1f - q * 2.4f)
        mini?.visibility = if (q > 0.85f) View.INVISIBLE else View.VISIBLE
        full?.alpha = Math.max(0f, Math.min(1f, (q - 0.3f) / 0.6f))
        full?.visibility = if (q < 0.05f) View.INVISIBLE else View.VISIBLE
        try { wm.updateViewLayout(r, l) } catch (e: Exception) {}
    }

    private fun toggle() {
        expanded = !expanded
        anim?.cancel()
        val a = ValueAnimator.ofFloat(prog, if (expanded) 1f else 0f)
        a.duration = 440
        a.interpolator = OvershootInterpolator(if (expanded) 1.1f else 0.7f)
        a.addUpdateListener { applyProg(it.animatedValue as Float) }
        anim = a
        a.start()
    }

    private fun two(n: Long): String = String.format(java.util.Locale.US, "%02d", n)
    private fun fmt(sec: Long): String { val s = if (sec < 0) 0L else sec; return two(s / 60) + ":" + two(s % 60) }
    private fun txt(st: Island.State): String {
        val now = if (st.p > 0L) st.p else System.currentTimeMillis()
        return if (st.e > 0L) fmt((st.e - now + 999) / 1000) else fmt((now - st.t) / 1000)
    }

    /** يُستدعى كل نصف ثانية: الحالة الحالية أو null للإخفاء */
    fun update(st0: Island.State?) {
        var st = st0
        if (st != null && st.p == 0L && st.e > 0L && System.currentTimeMillis() >= st.e) st = null
        if (st == null) { dismiss(); return }
        if (root == null) build()
        val r = root ?: return
        if (exiting) {
            exiting = false
            r.animate().cancel()
            r.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(250).start()
        }
        val paused = st.p > 0L
        val s = st.k + "|" + paused + "|" + st.n
        if (s != sig) {
            sig = s
            val c = if (paused) 0x66FFFFFF else (if (st.k == "ses") 0xFFF5C542.toInt() else 0xFF22C55E.toInt())
            dotMini?.setColor(c)
            dotFull?.setColor(c)
            title?.text = st.n
            label?.text = if (st.k == "ses") "اضغط للتصغير" else "وقت المكافأة"
            playIc?.kind = if (paused) 1 else 0
            playIc?.invalidate()
            stopBtn?.visibility = if (st.k == "ses") View.VISIBLE else View.GONE
        }
        val t = txt(st)
        if (t != lastTxt) {
            lastTxt = t
            tMini?.text = t
            tFull?.text = t
        }
    }

    private fun dismiss() {
        val r = root ?: return
        if (exiting) return
        exiting = true
        anim?.cancel()
        r.animate().alpha(0f).scaleX(0.6f).scaleY(0.6f).setDuration(220).withEndAction { if (exiting) destroy() }.start()
    }

    fun destroy() {
        anim?.cancel()
        root?.let {
            try { it.animate().cancel() } catch (e: Exception) {}
            try { wm.removeView(it) } catch (e: Exception) {}
        }
        root = null
        lp = null
        sig = ""
        lastTxt = ""
        exiting = false
        expanded = false
        prog = 0f
    }
}
