package com.ibrahim.focus

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.webkit.*
import androidx.webkit.WebViewAssetLoader
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : Activity() {
    companion object { const val EXTRA_START_FROM_TILE = "start_study_from_quick_tile" }
    private var tilePending = false
    private var pageLoaded = false
    private lateinit var wv: WebView
    private var fcb: ValueCallback<Array<Uri>>? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this)).build()
        wv = WebView(this)
        setContentView(wv)
        wv.setBackgroundColor(0xFF0A0F1F.toInt())
        wv.settings.javaScriptEnabled = true
        wv.settings.domStorageEnabled = true
        wv.addJavascriptInterface(Bridge(), "AndroidLock")
        wv.webViewClient = object : WebViewClient() {
            override fun onPageFinished(v: WebView, url: String) {
                super.onPageFinished(v, url)
                pageLoaded = true
                if (tilePending) {
                    tilePending = false
                    v.evaluateJavascript("window.startTileSessionFromTile && window.startTileSessionFromTile()", null)
                }
            }
            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? {
                val path = r.url.path ?: ""
                if (path.endsWith(".mjs") && path.startsWith("/assets/")) {
                    return try {
                        WebResourceResponse("text/javascript", "utf-8", assets.open(path.removePrefix("/assets/")))
                    } catch (e: Exception) { null }
                }
                return loader.shouldInterceptRequest(r.url)
            }
        }
        wv.webChromeClient = object : WebChromeClient() {
            override fun onJsConfirm(v: WebView, u: String, m: String, r: JsResult): Boolean {
                AlertDialog.Builder(this@MainActivity).setMessage(m)
                    .setPositiveButton("موافق") { _, _ -> r.confirm() }
                    .setNegativeButton("إلغاء") { _, _ -> r.cancel() }
                    .setOnCancelListener { r.cancel() }.show()
                return true
            }
            override fun onJsAlert(v: WebView, u: String, m: String, r: JsResult): Boolean {
                AlertDialog.Builder(this@MainActivity).setMessage(m)
                    .setPositiveButton("موافق") { _, _ -> r.confirm() }
                    .setOnCancelListener { r.confirm() }.show()
                return true
            }
            override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
                fcb?.onReceiveValue(null)
                fcb = cb
                return try { startActivityForResult(p.createIntent(), 1); true } catch (e: Exception) { fcb = null; false }
            }
        }
        tilePending = intent?.getBooleanExtra(EXTRA_START_FROM_TILE, false) == true
        wv.loadUrl("https://appassets.androidplatform.net/assets/index.html")
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_START_FROM_TILE, false)) {
            tilePending = true
            if (::wv.isInitialized && pageLoaded) {
                wv.evaluateJavascript("window.startTileSessionFromTile && window.startTileSessionFromTile()", null)
                tilePending = false
            }
        }
    }

    override fun onResume() {
        super.onResume()
        Island.fg = true
    }

    override fun onPause() {
        Island.fg = false
        IslandService.ensure(this)
        super.onPause()
    }

    @Deprecated("file chooser result")
    override fun onActivityResult(rc: Int, res: Int, d: Intent?) {
        if (rc == 1) { fcb?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, d)); fcb = null }
    }

    @Deprecated("back inside the web app")
    override fun onBackPressed() { if (wv.canGoBack()) wv.goBack() else super.onBackPressed() }

    inner class Bridge {
        @JavascriptInterface
        fun apps(): String {
            val pm = packageManager
            val out = JSONArray()
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .filter { it.activityInfo.packageName != packageName }
                .map { Pair(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
                .distinctBy { it.first }.sortedBy { it.second }
                .forEach { out.put(JSONObject().put("p", it.first).put("n", it.second)) }
            return out.toString()
        }
        @JavascriptInterface
        fun sync(j: String) { Lk.save(this@MainActivity, j); SiteGuard.save(this@MainActivity, j); Island.save(this@MainActivity, j); IslandService.ensure(this@MainActivity) }
        @JavascriptInterface
        fun cmd(): String = Island.take(this@MainActivity)
        @JavascriptInterface
        fun a11y(): Boolean {
            val s = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: ""
            return s.contains("$packageName/")
        }
        @JavascriptInterface
        fun overlay(): Boolean = Settings.canDrawOverlays(this@MainActivity)
        @JavascriptInterface
        fun openOverlay() {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        @JavascriptInterface
        fun openA11y() {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        @JavascriptInterface
        fun push(title: String, body: String) {
            val i = Intent(this@MainActivity, NotifReceiver::class.java)
                .putExtra("title", title).putExtra("body", body)
            sendBroadcast(i)
        }
        @JavascriptInterface
        fun stopped(): Boolean {
            val p = Lk.p(this@MainActivity)
            val value = p.getBoolean("stopped", false)
            if (value) p.edit().putBoolean("stopped", false).apply()
            return value
        }
    }
}
