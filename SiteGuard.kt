package com.ibrahim.focus

import android.content.Context
import android.view.accessibility.AccessibilityNodeInfo
import org.json.JSONObject

/**
 * حظر المواقع داخل المتصفحات.
 * البيانات تصل من التطبيق (AndroidLock.sync) وتُحفظ هنا في SharedPreferences مستقلة:
 *   sites : المواقع المحظورة      ts  : مواقع مفتوحة مؤقتاً (جائزة)
 *   t     : "*" = فتح كل شيء      end : وقت انتهاء الفتح المؤقت (ms)، 0 = لا فتح
 */
object SiteGuard {
    private const val PREF = "siteguard"

    // شريط العنوان في أشهر المتصفحات
    private val known = mapOf(
        "com.android.chrome" to "com.android.chrome:id/url_bar",
        "com.chrome.beta" to "com.chrome.beta:id/url_bar",
        "com.chrome.dev" to "com.chrome.dev:id/url_bar",
        "com.chrome.canary" to "com.chrome.canary:id/url_bar",
        "com.sec.android.app.sbrowser" to "com.sec.android.app.sbrowser:id/location_bar_edit_text",
        "org.mozilla.firefox" to "org.mozilla.firefox:id/mozac_browser_toolbar_url_view",
        "org.mozilla.firefox_beta" to "org.mozilla.firefox_beta:id/mozac_browser_toolbar_url_view",
        "org.mozilla.fenix" to "org.mozilla.fenix:id/mozac_browser_toolbar_url_view",
        "com.microsoft.emmx" to "com.microsoft.emmx:id/url_bar",
        "com.brave.browser" to "com.brave.browser:id/url_bar",
        "com.opera.browser" to "com.opera.browser:id/url_field",
        "com.opera.mini.native" to "com.opera.mini.native:id/url_field",
        "com.duckduckgo.mobile.android" to "com.duckduckgo.mobile.android:id/omnibarTextInput",
        "com.kiwibrowser.browser" to "com.kiwibrowser.browser:id/url_bar",
        "com.vivaldi.browser" to "com.vivaldi.browser:id/url_bar"
    )
    private val hints = listOf(
        "url_bar", "url_field", "location_bar_edit_text", "mozac_browser_toolbar_url_view",
        "omnibartextinput", "url_edit_text", "addressbar", "address_bar", "toolbar_url"
    )

    private fun sp(c: Context) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    /** تُستدعى من AndroidLock.sync في كل مرة يرسل فيها التطبيق بياناته */
    fun save(c: Context, json: String) {
        try {
            val j = JSONObject(json)
            val arr = j.optJSONArray("sites")
            val sb = StringBuilder()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val d = arr.optString(i).trim().lowercase()
                    if (d.isNotEmpty()) { if (sb.isNotEmpty()) sb.append(','); sb.append(d) }
                }
            }
            sp(c).edit()
                .putString("sites", sb.toString())
                .putString("ts", j.optString("ts", "").lowercase())
                .putString("t", j.optString("t", ""))
                .putLong("end", j.optLong("end", 0L))
                .apply()
        } catch (e: Exception) {}
    }

    private fun sites(c: Context): List<String> =
        (sp(c).getString("sites", "") ?: "").split(',').filter { it.isNotEmpty() }

    fun isBrowser(pkg: String): Boolean = known.containsKey(pkg) || pkg.contains("browser")

    /** يقرأ نطاق الصفحة الحالية من شريط عنوان المتصفح، أو null إن لم يُقرأ */
    fun host(root: AccessibilityNodeInfo?, pkg: String): String? {
        if (root == null) return null
        var txt: String? = null
        val id = known[pkg]
        if (id != null) {
            try { txt = root.findAccessibilityNodeInfosByViewId(id)?.firstOrNull()?.text?.toString() } catch (e: Exception) {}
        }
        if (txt.isNullOrBlank()) txt = scan(root)
        return norm(txt)
    }

    private fun scan(root: AccessibilityNodeInfo): String? {
        val q = java.util.ArrayDeque<AccessibilityNodeInfo>()
        q.add(root)
        var n = 0
        while (!q.isEmpty() && n < 600) {
            val x = q.poll() ?: break
            n++
            val id = x.viewIdResourceName?.lowercase() ?: ""
            if (id.isNotEmpty() && hints.any { id.contains(it) }) {
                val t = x.text?.toString()
                if (!t.isNullOrBlank()) return t
            }
            for (i in 0 until x.childCount) {
                val ch = x.getChild(i)
                if (ch != null) q.add(ch)
            }
        }
        return null
    }

    private fun norm(t: String?): String? {
        if (t == null) return null
        var s = t.trim().lowercase()
        if (s.isEmpty() || s.contains(' ')) return null
        s = s.removePrefix("https://").removePrefix("http://").removePrefix("www.")
        s = s.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':')
        if (!s.contains('.')) return null
        if (!Regex("^[a-z0-9.-]+$").matches(s)) return null
        return s
    }

    /** النطاق المحظور الذي ينطبق على هذا المضيف (أو null) */
    fun match(c: Context, host: String): String? =
        sites(c).firstOrNull { host == it || host.endsWith(".$it") }

    /** هل الموقع مفتوح الآن؟ (كلمة سر 10 دقائق، أو جائزة، أو فتح كل شيء) */
    fun unlockedNow(c: Context, host: String, matched: String): Boolean {
        val s = sp(c)
        val now = System.currentTimeMillis()
        if (s.getLong("pw_$matched", 0L) > now) return true
        if (s.getLong("end", 0L) > now) {
            if ((s.getString("t", "") ?: "") == "*") return true
            val ts = (s.getString("ts", "") ?: "").split(',').filter { it.isNotEmpty() }
            if (ts.any { host == it || host.endsWith(".$it") }) return true
        }
        return false
    }

    fun unlockFor(c: Context, matched: String, ms: Long) {
        sp(c).edit().putLong("pw_$matched", System.currentTimeMillis() + ms).apply()
    }
}
