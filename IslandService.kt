package com.ibrahim.focus

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.WindowManager

/**
 * يرسم الجزيرة فوق التطبيقات عبر إذن «الظهور فوق التطبيقات» دون الحاجة لخدمة إمكانية الوصول.
 * تعمل كخدمة أمامية طالما هناك مؤقت شغّال، وتتوقف وحدها بعد انتهائه.
 */
class IslandService : Service() {
    companion object {
        @Volatile var running = false
        fun ensure(c: Context) {
            try {
                if (running) return
                if (!Settings.canDrawOverlays(c)) return
                if (Island.get(c) == null) return
                val i = Intent(c, IslandService::class.java)
                if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i) else c.startService(i)
            } catch (e: Exception) {}
        }
    }

    private val h = Handler(Looper.getMainLooper())
    private var ov: IslandOverlay? = null
    private var idle = 0
    private val loop = object : Runnable {
        override fun run() { if (tick()) h.postDelayed(this, 400) }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() { super.onCreate(); running = true }

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        startFg()
        h.removeCallbacks(loop)
        h.post(loop)
        return START_STICKY
    }

    private fun startFg() {
        val ch = "island"
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(ch, "مؤقت المذاكرة", NotificationManager.IMPORTANCE_MIN))
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, ch) else Notification.Builder(this)
        val n = b.setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Ibrahim Focus").setContentText("المؤقت يعمل").setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(7, n)
    }

    /** true = استمر في المراقبة، false = توقفت الخدمة */
    private fun tick(): Boolean {
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return false }
        val st = Island.get(this)
        if (st == null) {
            ov?.update(null)
            idle++
            if (idle > 6) { stopSelf(); return false }
            return true
        }
        idle = 0
        if (ov == null) {
            val t = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
            ov = IslandOverlay(this, t)
        }
        ov?.update(if (Island.fg) null else st)
        return true
    }

    override fun onDestroy() {
        running = false
        h.removeCallbacks(loop)
        ov?.destroy()
        ov = null
        super.onDestroy()
    }
}
