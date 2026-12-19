package com.ibrahim.focus

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * حالة الـ Dynamic Island خارج التطبيق + طابور أوامرها (إيقاف/متابعة/إنهاء).
 * التطبيق (الويب) يرسل "isl" داخل AndroidLock.sync، والخدمة ترسم الجزيرة وتحسب العدّاد بنفسها،
 * وأي ضغطة على أزرارها تُسجَّل هنا بوقتها ثم يقرؤها التطبيق عبر AndroidLock.cmd().
 */
object Island {
    private const val PREF = "island"
    /** true أثناء ظهور التطبيق نفسه (تُخفى الجزيرة الخارجية) */
    @Volatile var fg = false
    private fun sp(c: Context) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    class State(val k: String, val n: String, var t: Long, var e: Long, var p: Long)

    private fun hasPending(c: Context): Boolean = (sp(c).getString("cmds", "") ?: "").isNotEmpty()

    /** من AndroidLock.sync — تُتجاهل إن كان هناك أمر لم يعالجه التطبيق بعد */
    fun save(c: Context, json: String) {
        try {
            if (hasPending(c)) return
            val o = JSONObject(json).optJSONObject("isl")
            val ed = sp(c).edit()
            if (o == null) ed.remove("st") else ed.putString("st", o.toString())
            ed.apply()
        } catch (e: Exception) {}
    }

    fun get(c: Context): State? {
        val s = sp(c).getString("st", null) ?: return null
        return try {
            val o = JSONObject(s)
            State(o.optString("k"), o.optString("n"), o.optLong("t"), o.optLong("e"), o.optLong("p"))
        } catch (e: Exception) { null }
    }

    private fun put(c: Context, st: State?) {
        val ed = sp(c).edit()
        if (st == null) ed.remove("st")
        else ed.putString("st", JSONObject().put("k", st.k).put("n", st.n).put("t", st.t).put("e", st.e).put("p", st.p).toString())
        ed.apply()
    }

    /** a = pause | resume | stop */
    fun push(c: Context, a: String) {
        val st = get(c) ?: return
        val now = System.currentTimeMillis()
        val arr = try { JSONArray(sp(c).getString("cmds", "") ?: "") } catch (e: Exception) { JSONArray() }
        arr.put(JSONObject().put("k", st.k).put("a", a).put("t", now))
        sp(c).edit().putString("cmds", arr.toString()).apply()
        when (a) {
            "pause" -> if (st.p == 0L) { st.p = now; put(c, st) }
            "resume" -> if (st.p > 0L) {
                val d = now - st.p
                if (st.t > 0L) st.t += d
                if (st.e > 0L) st.e += d
                st.p = 0L
                put(c, st)
            }
            "stop" -> put(c, null)
        }
    }

    /** يقرؤها التطبيق ويمسحها: نص JSON لمصفوفة أوامر أو فارغ */
    fun take(c: Context): String {
        val s = sp(c).getString("cmds", "") ?: ""
        if (s.isNotEmpty()) sp(c).edit().remove("cmds").apply()
        return s
    }
}
