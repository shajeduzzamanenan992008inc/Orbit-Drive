package ai.orbitdrive.agent.holo

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.TextView
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import java.util.Locale

/**
 * True See-Through System Glass Floating Overlay (`WindowManager` + Transparent Hardware `WebView`).
 *
 * Features:
 * - Zero opaque backdrop (`PixelFormat.TRANSLUCENT` + `Color.TRANSPARENT` + Android 12+ optical blur)
 * - Safe pass-through mode: when `FLAG_NOT_TOUCHABLE` is active so you can operate apps behind the HUD,
 *   a tiny floating `UNLOCK HUD` pill stays clickable in the top-right corner so you're never stuck!
 * - Safe JSON string quoting for JS calls & standalone `.html` export across Android 8–15+.
 */
class OrbitDriveHoloOverlayManager(
    context: Context,
    private val holoImageEngine: HoloImageEngine
) {
    private val appCtx = context.applicationContext
    private val windowManager = appCtx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var webView: WebView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var unlockPill: TextView? = null
    private var pageReady = false
    private val pendingJsCalls = ArrayList<String>()

    companion object {
        @Volatile private var hostToken: android.os.IBinder? = null
        private val panels = mutableSetOf<OrbitDriveHoloOverlayManager>()
        fun bindWindow(token: android.os.IBinder?) { hostToken = token }
        fun unbindWindow(token: android.os.IBinder?) {
            if (token != hostToken) return
            hostToken = null
            panels.toList().forEach { it.hideOverlay() }
        }
    }

    private val systemOverlay get() = ai.orbitdrive.agent.BuildConfig.ENABLE_SCREEN_CONTROL
    private val windowType get() = if (systemOverlay) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else WindowManager.LayoutParams.TYPE_APPLICATION_PANEL

    fun canShowOverlay(): Boolean = if (systemOverlay) Settings.canDrawOverlays(appCtx) else hostToken != null

    @SuppressLint("SetJavaScriptEnabled")
    private fun ensureOverlayCreated() {
        if (webView != null || !canShowOverlay()) return

        val dm = appCtx.resources.displayMetrics
        val overlayWidth = (dm.widthPixels * 0.94f).toInt()
        val overlayHeight = (dm.heightPixels * 0.64f).toInt()

        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            flags = flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
        }

        val params = WindowManager.LayoutParams(
            overlayWidth,
            overlayHeight,
            windowType,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            if (!systemOverlay) token = hostToken
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (dm.heightPixels * 0.12f).toInt()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                blurBehindRadius = 0
            }
        }
        layoutParams = params

        val wv = WebView(appCtx)
        wv.setBackgroundColor(Color.TRANSPARENT)
        wv.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        wv.settings.apply {
            setAllowContentAccess(false)
            setAllowFileAccess(false)
            javaScriptEnabled = true
            domStorageEnabled = false
            blockNetworkLoads = true
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            javaScriptCanOpenWindowsAutomatically = false
            builtInZoomControls = false
            displayZoomControls = false
            cacheMode = WebSettings.LOAD_NO_CACHE
        }
        wv.addJavascriptInterface(HoloJsBridge(), "AndroidHoloBridge")
        wv.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: android.webkit.WebResourceRequest?
            ): android.webkit.WebResourceResponse? {
                val uri = request?.url ?: return null
                val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
                if (scheme == "data") return null
                if (scheme == "https" && uri.host == "jarvis.local") return null
                return android.webkit.WebResourceResponse("text/plain", "UTF-8", java.io.ByteArrayInputStream(byteArrayOf()))
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: android.webkit.WebResourceRequest?
            ): Boolean = true

            override fun onPageFinished(view: WebView?, url: String?) {
                if (view !== webView) return
                pageReady = true
                for (js in pendingJsCalls) {
                    wv.evaluateJavascript(js, null)
                }
                pendingJsCalls.clear()
            }

            override fun onRenderProcessGone(
                view: WebView?,
                detail: android.webkit.RenderProcessGoneDetail?
            ): Boolean {
                if (view === webView) {
                    pageReady = false
                    pendingJsCalls.clear()
                    hideOverlayImmediate()
                } else {
                    runCatching { view?.destroy() }
                }
                return true
            }
        }
        wv.loadDataWithBaseURL(
            "https://jarvis.local/",
            HoloHudTemplate.HTML_ENGINE,
            "text/html",
            "UTF-8",
            null
        )

        runCatching {
            windowManager.addView(wv, params)
            panels.add(this)
            webView = wv
        }.onFailure {
            layoutParams = null
            runCatching { wv.destroy() }
        }
    }

    fun showResearchHud(researchJson: JsonObject) {
        mainScope.launch {
            ensureOverlayCreated()
            webView?.visibility = View.VISIBLE
            setPassThroughInternal(true)
            runJs("window.OrbitDriveHUD.loadResearch(${researchJson});")
        }
    }

    fun patchLiveHud(patchJson: JsonObject) {
        mainScope.launch {
            if (webView == null) return@launch
            runJs("window.OrbitDriveHUD.applyPatch(${patchJson});")
        }
    }

    fun showHologramPhoto(base64OrDataUri: String, title: String = "BIOMETRIC HOLOGRAM", isDirectAi: Boolean = false) {
        mainScope.launch {
            ensureOverlayCreated()
            webView?.visibility = View.VISIBLE
            setPassThroughInternal(true)
            val uri = if (base64OrDataUri.startsWith("data:")) base64OrDataUri else "data:image/jpeg;base64,$base64OrDataUri"
            val quotedUri = JsonPrimitive(uri).toString()
            val quotedTitle = JsonPrimitive(title).toString()
            runJs("window.OrbitDriveHUD.loadHologramPhoto($quotedUri, $quotedTitle, $isDirectAi);")
        }
    }

    fun setPassThrough(passToPhoneBehind: Boolean) {
        mainScope.launch { setPassThroughInternal(passToPhoneBehind) }
    }

    private fun setPassThroughInternal(passToPhoneBehind: Boolean) {
        val lp = layoutParams ?: return
        val wv = webView ?: return
        lp.flags = if (passToPhoneBehind) {
            lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        } else {
            lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        }
        runCatching { windowManager.updateViewLayout(wv, lp) }
        if (passToPhoneBehind) showUnlockPill() else removeUnlockPill()
    }

    private fun showUnlockPill() {
        if (unlockPill != null || !canShowOverlay()) return
        val density = appCtx.resources.displayMetrics.density
        val padH = (12 * density).toInt()
        val padV = (7 * density).toInt()
        val pill = TextView(appCtx).apply {
            text = "UNLOCK HUD"
            contentDescription = "Unlock HUD overlay controls"
            gravity = Gravity.CENTER
            minWidth = (48 * density).toInt()
            minHeight = (48 * density).toInt()
            textSize = 11f
            setTextColor(Color.parseColor("#00F0FF"))
            setPadding(padH, padV, padH, padV)
            background = GradientDrawable().apply {
                setColor(Color.argb(215, 3, 20, 34))
                cornerRadius = 20 * density
                setStroke((1.2f * density).toInt(), Color.parseColor("#00F0FF"))
            }
            setOnClickListener { setPassThroughInternal(false) }
        }
        val pillLp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            if (!systemOverlay) token = hostToken
            gravity = Gravity.TOP or Gravity.END
            x = (14 * density).toInt()
            y = (52 * density).toInt()
        }
        runCatching {
            windowManager.addView(pill, pillLp)
            unlockPill = pill
        }
    }

    private fun removeUnlockPill() {
        unlockPill?.let { pill ->
            runCatching { windowManager.removeView(pill) }
        }
        unlockPill = null
    }

    private fun hideOverlayImmediate() {
        panels.remove(this@OrbitDriveHoloOverlayManager)
        removeUnlockPill()
        webView?.let { wv ->
            wv.removeJavascriptInterface("AndroidHoloBridge")
            wv.stopLoading()
            runCatching { windowManager.removeView(wv) }
            runCatching { wv.destroy() }
        }
        webView = null
        layoutParams = null
        pageReady = false
        pendingJsCalls.clear()
    }

    fun hideOverlay() {
        mainScope.launch(Dispatchers.Main.immediate) {
            hideOverlayImmediate()
        }
    }

    private fun runJs(script: String) {
        val wv = webView ?: return
        if (pageReady) wv.evaluateJavascript(script, null)
        else pendingJsCalls.add(script)
    }

    fun destroy() {
        mainScope.launch(Dispatchers.Main.immediate) {
            hideOverlayImmediate()
            mainScope.cancel()
        }
    }

    private inner class HoloJsBridge {
        @JavascriptInterface
        fun dismissOverlay() {
            hideOverlay()
        }

        @JavascriptInterface
        fun setTouchPassThrough(passToPhoneBehind: Boolean) {
            setPassThrough(passToPhoneBehind)
        }

        @JavascriptInterface
        fun triggerCloudAiHologram() {
            mainScope.launch {
                Toast.makeText(appCtx, "Generating 3D AI Hologram…", Toast.LENGTH_SHORT).show()
                val aiDataUri = holoImageEngine.generateAi3dHologramFromLastPhoto()
                if (aiDataUri != null) {
                    showHologramPhoto(aiDataUri, "3D AI HOLOGRAM PROJECTION", isDirectAi = true)
                } else {
                    Toast.makeText(appCtx, "Wireframe shader active (AI image model unavailable)", Toast.LENGTH_SHORT).show()
                }
            }
        }

        @JavascriptInterface
        fun saveStandaloneHtml(fullHtml: String, title: String) {
            if (fullHtml.length > 2 * 1024 * 1024) {
                mainScope.launch {
                    Toast.makeText(appCtx, "Export failed: HTML report exceeds 2 MB limit.", Toast.LENGTH_SHORT).show()
                }
                return
            }
            mainScope.launch {
                runCatching {
                    val cleanName = title.replace(Regex("[^a-zA-Z0-9]+"), "_")
                        .trim('_').lowercase(Locale.US).take(48).ifBlank { "report" }
                    val fileName = "orbitdrive_holo_${cleanName}_${System.currentTimeMillis()}.html"
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val cv = ContentValues().apply {
                            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                            put(MediaStore.Downloads.MIME_TYPE, "text/html")
                            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/OrbitDriveHolo")
                        }
                        val uri = appCtx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv)
                        if (uri != null) {
                            appCtx.contentResolver.openOutputStream(uri)?.use {
                                it.write(fullHtml.toByteArray(Charsets.UTF_8))
                            }
                        }
                        Toast.makeText(appCtx, "Saved: Downloads/OrbitDriveHolo/$fileName", Toast.LENGTH_SHORT).show()
                    } else {
                        val dir = File(appCtx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "OrbitDriveHolo")
                        dir.mkdirs()
                        val file = File(dir, fileName)
                        file.writeText(fullHtml, Charsets.UTF_8)
                        Toast.makeText(appCtx, "Saved: ${file.name}", Toast.LENGTH_SHORT).show()
                    }
                }.onFailure { e ->
                    Toast.makeText(appCtx, "Export failed: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
