package id.musenatix.pro.slots

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.View
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import id.musenatix.pro.MainActivity
import id.musenatix.pro.data.SlotStore
import id.musenatix.pro.notifications.MuseTalkNotifier
import id.musenatix.pro.ui.theme.MusenatixCustomTheme

/**
 * Isolated per-process WebView host for one Muse.ai account slot.
 * Each concrete subclass (Acc1Activity..Acc10Activity) runs in its own :accN process
 * with WebView.setDataDirectorySuffix("acc_N") for complete cookie/storage isolation.
 */
abstract class BaseAccountSlotActivity : ComponentActivity() {

    abstract val slotNumber: Int

    private var webView: WebView? = null
    private var filePathCallback: ValueCallback<Array<Uri>>? = null

    private var pageProgress by mutableIntStateOf(0)
    private var slotNameState by mutableStateOf("")
    private var safeModeState by mutableStateOf(false)
    private var currentUrlState by mutableStateOf("https://muse.ai")

    private val fileChooserLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val cb = filePathCallback ?: return@registerForActivityResult
            filePathCallback = null
            val uris = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
            cb.onReceiveValue(uris)
        }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        // Must run before any WebView instance is created in this process.
        WebView.setDataDirectorySuffix("acc_$slotNumber")
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val info = SlotStore.updateSlot(this, slotNumber) {
            it.copy(lastOpenedAt = System.currentTimeMillis())
        }
        slotNameState = info.name
        safeModeState = info.safeMode
        currentUrlState = info.lastUrl.ifBlank { "https://muse.ai" }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val wv = webView
                if (wv != null && wv.canGoBack()) {
                    wv.goBack()
                } else {
                    finish()
                }
            }
        })

        setContent {
            MusenatixCustomTheme(darkTheme = SlotStore.isDarkTheme(this)) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF080B14))
                ) {
                    // Compact slot control bar
                    Surface(
                        color = Color(0xFF0E1322),
                        tonalElevation = 4.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.statusBarsPadding()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    IconButton(onClick = { finish() }, modifier = Modifier.size(36.dp)) {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.ArrowBack,
                                            contentDescription = "Kembali",
                                            tint = Color.White,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(4.dp))
                                    Column {
                                        Text(
                                            text = slotNameState,
                                            color = Color.White,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (safeModeState) "Slot $slotNumber · Mode Aman" else "Slot $slotNumber · muse.ai",
                                            color = Color(0xFF9AA4C2),
                                            fontSize = 11.sp,
                                            maxLines = 1
                                        )
                                    }
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { webView?.loadUrl("https://muse.ai") },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(Icons.Rounded.Home, "Beranda", tint = Color(0xFFD0D7EE), modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = { webView?.reload() },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(Icons.Rounded.Refresh, "Muat ulang", tint = Color(0xFFD0D7EE), modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = { toggleSafeMode() },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Shield,
                                            "Mode Aman",
                                            tint = if (safeModeState) Color(0xFF7CE8A6) else Color(0xFF8C96B5),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { openMuseTalk() },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(Icons.Rounded.Chat, "Muse Talk", tint = Color(0xFF8CA4FF), modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = { closeSlotRam() },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(Icons.Rounded.Close, "Tutup RAM", tint = Color(0xFFFF8A8A), modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                            if (pageProgress in 1..99) {
                                LinearProgressIndicator(
                                    progress = { pageProgress / 100f },
                                    modifier = Modifier.fillMaxWidth(),
                                    color = Color(0xFF6B7CFF),
                                    trackColor = Color(0xFF1A2138)
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                createConfiguredWebView(ctx).also { created ->
                                    webView = created
                                    created.loadUrl("https://muse.ai")
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createConfiguredWebView(context: android.content.Context): WebView {
        val wv = WebView(context)
        if (safeModeState) {
            wv.setLayerType(View.LAYER_TYPE_SOFTWARE, null)
        }
        val cookies = CookieManager.getInstance()
        cookies.setAcceptCookie(true)
        cookies.setAcceptThirdPartyCookies(wv, true)

        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = true
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(false)
            loadWithOverviewMode = true
            useWideViewPort = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            if (!safeModeState) {
                userAgentString =
                    "Mozilla/5.0 (Linux; Android 15; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/132.0.6834.83 Mobile Safari/537.36"
            }
        }

        wv.setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
            if (url.startsWith("http://") || url.startsWith("https://")) {
                try {
                    val req = DownloadManager.Request(Uri.parse(url)).apply {
                        setMimeType(mimetype)
                        addRequestHeader("cookie", CookieManager.getInstance().getCookie(url) ?: "")
                        addRequestHeader("User-Agent", userAgent)
                        val filename = URLUtil.guessFileName(url, contentDisposition, mimetype)
                        setTitle(filename)
                        setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                        setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename)
                    }
                    val dm = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
                    dm.enqueue(req)
                    Toast.makeText(this, "Mengunduh file…", Toast.LENGTH_SHORT).show()
                } catch (_: Exception) {
                    Toast.makeText(this, "Gagal memulai unduhan", Toast.LENGTH_SHORT).show()
                }
            }
        }

        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                pageProgress = newProgress
            }

            override fun onShowFileChooser(
                webView: WebView?,
                callback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                filePathCallback?.onReceiveValue(null)
                filePathCallback = callback
                return try {
                    val intent = fileChooserParams?.createIntent()
                        ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "*/*"
                        }
                    fileChooserLauncher.launch(intent)
                    true
                } catch (_: Exception) {
                    filePathCallback = null
                    false
                }
            }
        }

        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val uri = request?.url ?: return false
                val scheme = uri.scheme?.lowercase() ?: return false
                if (scheme == "http" || scheme == "https") {
                    return false
                }
                return try {
                    startActivity(Intent(Intent.ACTION_VIEW, uri))
                    true
                } catch (_: Exception) {
                    true
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                val finalUrl = url ?: return
                currentUrlState = finalUrl
                CookieManager.getInstance().flush()
                val cookieStr = CookieManager.getInstance().getCookie("https://muse.ai") ?: ""
                val isAuthPage = finalUrl.contains("/login", ignoreCase = true) ||
                    finalUrl.contains("/auth", ignoreCase = true) ||
                    finalUrl.contains("accounts.google.", ignoreCase = true)
                val looksSignedIn = !isAuthPage &&
                    finalUrl.contains("muse.ai") &&
                    cookieStr.length > 40
                SlotStore.updateSlot(this@BaseAccountSlotActivity, slotNumber) {
                    it.copy(
                        loggedIn = it.loggedIn || looksSignedIn,
                        lastOpenedAt = System.currentTimeMillis(),
                        lastUrl = finalUrl
                    )
                }
            }
        }

        return wv
    }

    private fun toggleSafeMode() {
        val updated = SlotStore.updateSlot(this, slotNumber) { it.copy(safeMode = !it.safeMode) }
        safeModeState = updated.safeMode
        Toast.makeText(
            this,
            if (updated.safeMode) "Mode aman aktif, memuat ulang…" else "Mode aman dimatikan, memuat ulang…",
            Toast.LENGTH_SHORT
        ).show()
        recreate()
    }

    private fun openMuseTalk() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MuseTalkNotifier.EXTRA_OPEN_TAB, "musetalk")
        }
        startActivity(intent)
    }

    private fun closeSlotRam() {
        CookieManager.getInstance().flush()
        webView?.destroy()
        webView = null
        finishAndRemoveTask()
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()
        webView?.onPause()
    }

    override fun onResume() {
        super.onResume()
        webView?.onResume()
        slotNameState = SlotStore.getSlot(this, slotNumber).name
    }

    override fun onDestroy() {
        webView?.destroy()
        webView = null
        super.onDestroy()
    }
}
