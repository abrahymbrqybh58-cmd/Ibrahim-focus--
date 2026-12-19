package com.ibrahim.focus

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.text.TextUtils
import android.view.animation.OvershootInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

class LockService : AccessibilityService() {
    private val h = Handler(Looper.getMainLooper())
    private var ov: LinearLayout? = null
    private var ovKey = ""      // "package|site" للشاشة المعروضة حالياً
    private var shownSite = ""  // الموقع المحظور المعروض حالياً (فارغ لو تطبيق)
    private var lastRun = 0L
    private var islOv: IslandOverlay? = null
    private val loop = object : Runnable {
        override fun run() { check(); h.postDelayed(this, 1000) }
    }

    override fun onServiceConnected() { h.post(loop) }
    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        val n = System.currentTimeMillis()
        if (n - lastRun >= 200) { lastRun = n; check() }
    }
    override fun onInterrupt() {}
    override fun onDestroy() { h.removeCallbacks(loop); hide(); islOv?.destroy(); islOv = null; super.onDestroy() }

    // null = مسموح، "A" = تطبيق مقفل، "S:domain" = موقع محظور داخل متصفح
    private fun verdict(root: AccessibilityNodeInfo, p: String): String? {
        if (!Lk.allowed(this, p)) return "A"
        if (SiteGuard.isBrowser(p)) {
            val host = SiteGuard.host(root, p)
            if (host != null) {
                val m = SiteGuard.match(this, host)
                if (m != null && !SiteGuard.unlockedNow(this, host, m)) return "S:$m"
            } else if (shownSite.isNotEmpty() && ovKey == "$p|$shownSite") {
                // شريط العنوان اختفى (تمرير الصفحة) والشاشة ظاهرة: أبقِ الحظر
                return "S:$shownSite"
            }
        }
        return null
    }

    // Looks at ALL visible windows (fullscreen, floating, split-screen, picture-in-picture)
    private fun check() {
        var bad = ""
        var site = ""
        val r = Rect()
        try {
            for (w in windows) {
                val root = w.root ?: continue
                val p = root.packageName?.toString() ?: ""
                if (p.isEmpty() || p == packageName) continue
                val v = verdict(root, p)
                if (v != null) {
                    bad = p
                    site = if (v.startsWith("S:")) v.substring(2) else ""
                    w.getBoundsInScreen(r)
                    break
                }
            }
            if (bad.isEmpty()) {
                val root = rootInActiveWindow
                val p = root?.packageName?.toString() ?: ""
                if (root != null && p.isNotEmpty() && p != packageName) {
                    val v = verdict(root, p)
                    if (v != null) {
                        bad = p
                        site = if (v.startsWith("S:")) v.substring(2) else ""
                        r.set(0, 0, 0, 0)
                    }
                }
            }
        } catch (e: Exception) {}
        if (bad.isEmpty()) hide() else show(bad, r, site)
        // الجزيرة: إن كان إذن «الظهور فوق التطبيقات» ممنوحًا فخدمة الجزيرة المستقلة هي التي ترسمها
        try {
            if (Island.fg || Settings.canDrawOverlays(this)) {
                islOv?.update(null)
            } else {
                if (islOv == null) islOv = IslandOverlay(this, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
                islOv?.update(Island.get(this))
            }
        } catch (e: Exception) {}
    }

    private fun show(pkg: String, r: Rect, site: String) {
        pause()
        val dm = resources.displayMetrics
        val full = r.width() <= 0 || (r.width() >= dm.widthPixels * 0.9 && r.height() >= dm.heightPixels * 0.85)
        val top = if (full) 0 else r.top + (56 * dm.density).toInt()
        val lp = WindowManager.LayoutParams(
            if (full) WindowManager.LayoutParams.MATCH_PARENT else r.width(),
            if (full) WindowManager.LayoutParams.MATCH_PARENT else (r.bottom - top).coerceAtLeast(120),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE
        )
        lp.gravity = Gravity.TOP or Gravity.START
        lp.x = if (full) 0 else r.left
        lp.y = top
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val key = "$pkg|$site"
        if (ov != null && ovKey == key) { try { wm.updateViewLayout(ov, lp) } catch (e: Exception) {}; return }
        hide()
        ovKey = key
        shownSite = site
        val v = build(pkg, site)
        try { wm.addView(v, lp); ov = v } catch (e: Exception) { ovKey = ""; shownSite = "" }
    }

    private fun hide() {
        ov?.let { try { (getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(it) } catch (e: Exception) {} }
        ov = null; ovKey = ""; shownSite = ""
    }

    // stops a playing video / audio of the locked app
    private fun pause() {
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE))
        } catch (e: Exception) {}
    }

    private fun goHome(pkg: String) {
        performGlobalAction(GLOBAL_ACTION_HOME)
        h.postDelayed({
            try { (getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).killBackgroundProcesses(pkg) } catch (e: Exception) {}
        }, 700)
    }

    private fun build(pkg: String, site: String): LinearLayout {
        val l = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(40, 40, 40, 40)
            setBackgroundColor(0xFF012253.toInt())
        }
        fun tv(t: String, s: Float) = TextView(this).apply { text = t; textSize = s; setTextColor(Color.WHITE); gravity = Gravity.CENTER }
        if (site.isNotEmpty()) {
            l.addView(tv("🚫", 44f))
            l.addView(tv("هذا الموقع محظور\n$site\nاذهب للمذاكرة أو افتحه بكلمة السر", 16f))
        } else {
            l.addView(tv("🔒", 44f))
            l.addView(tv("هذا التطبيق مقفل\nاشترِ وقتًا من المتجر أو أدخل كلمة السر", 16f))
        }
        val et = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            hint = "كلمة السر"; setTextColor(Color.WHITE); setHintTextColor(0x99FFFFFF.toInt()); gravity = Gravity.CENTER
        }
        l.addView(et)
        l.addView(Button(this).apply {
            text = if (site.isNotEmpty()) "فتح الموقع لمدة 10 دقائق" else "فتح لمدة 10 دقائق"
            setOnClickListener {
                if (Lk.hash(et.text.toString()) == Lk.cfg(this@LockService).optString("h")) {
                    if (site.isNotEmpty()) SiteGuard.unlockFor(this@LockService, site, 600000L)
                    else Lk.p(this@LockService).edit().putLong("pw_$pkg", System.currentTimeMillis() + 600000L).apply()
                    hide()
                } else et.error = "كلمة السر غلط"
            }
        })
        l.addView(Button(this).apply {
            text = "📚 فتح تطبيق المذاكرة"
            setOnClickListener {
                goHome(pkg)
                startActivity(Intent(this@LockService, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        })
        l.addView(Button(this).apply { text = "🏠 الرئيسية"; setOnClickListener { goHome(pkg) } })
        return l
    }
}
