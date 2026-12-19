package com.ibrahim.focus

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/** تخزين إعدادات قفل التطبيقات وكلمة المرور. */
object Lk {
    private const val PREF = "app_lock"
    fun p(c: Context) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun cfg(c: Context): JSONObject {
        val raw = p(c).getString("cfg", null) ?: return JSONObject()
        return try { JSONObject(raw) } catch (_: Exception) { JSONObject() }
    }

    fun save(c: Context, json: String) {
        try {
            val o = JSONObject(json)
            p(c).edit().putString("cfg", o.toString()).apply()
        } catch (_: Exception) {}
    }

    fun hash(value: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    /** التطبيق غير المحدد للقفل يظل مسموحًا؛ المحدد يُفتح مؤقتًا فقط. */
    fun allowed(c: Context, pkg: String): Boolean {
        val apps = cfg(c).optJSONArray("apps") ?: JSONArray()
        var locked = false
        for (i in 0 until apps.length()) {
            if (apps.optString(i) == pkg) { locked = true; break }
        }
        if (!locked) return true
        return p(c).getLong("pw_$pkg", 0L) > System.currentTimeMillis()
    }
}
