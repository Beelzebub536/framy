package app.framy.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.framy.Prefs
import app.framy.R
import app.framy.Secrets
import app.framy.canvas.CanvasApi
import app.framy.canvas.sameHost
import kotlin.concurrent.thread

/** Opens a link: web pages in Framy's own browser, everything else (mail, phone, Google sign-in) in the right app. */
fun openLink(ctx: Context, url: String) {
    if (url.isBlank()) return
    val u = Uri.parse(url)
    val external = u.scheme?.lowercase() !in setOf("http", "https") || isGoogle(u)
    val intent = if (external) Intent(Intent.ACTION_VIEW, u) else Intent(ctx, BrowserActivity::class.java).setData(u)
    try { ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
}

/** Google refuses sign-in inside embedded browsers, so its pages always go to the real browser. */
private fun isGoogle(u: Uri) = (u.host?.lowercase() ?: "").let { it == "google.com" || it.endsWith(".google.com") }

/**
 * Framy's in-app browser. Its cookies are Framy's own (not Chrome's). Canvas pages open signed in:
 * the saved token asks Canvas for a one-time sign-in link, so no password is ever typed or stored.
 */
class BrowserActivity : ComponentActivity() {
    private var pickFiles: ValueCallback<Array<Uri>>? = null
    private val picker = registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        pickFiles?.onReceiveValue(uris.toTypedArray()); pickFiles = null
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @SuppressLint("SetJavaScriptEnabled") // ordinary web pages need JS; no JS bridge, no file access
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val start = intent.data?.toString()?.takeIf { it.startsWith("https://") || it.startsWith("http://") } ?: return finish()
        setContent {
            FramyTheme {
                var title by remember { mutableStateOf(Uri.parse(start).host ?: "") }
                var progress by remember { mutableIntStateOf(0) }
                var canBack by remember { mutableStateOf(false) }
                var view by remember { mutableStateOf<WebView?>(null) }
                BackHandler(canBack) { view?.goBack() }
                Scaffold(topBar = {
                    TopAppBar(
                        title = { Text(title, fontSize = 18.sp, maxLines = 1) },
                        navigationIcon = { IconButton(onClick = ::finish) { Icon(painterResource(R.drawable.ic_back), contentDescription = "Close") } },
                        actions = {
                            IconButton(onClick = { view?.url?.let { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }) {
                                Icon(painterResource(R.drawable.ic_open_external), contentDescription = "Open in browser")
                            }
                        },
                    )
                }) { pad ->
                    Column(Modifier.padding(pad).fillMaxSize()) {
                        if (progress in 1..99) LinearProgressIndicator({ progress / 100f }, Modifier.fillMaxWidth())
                        AndroidView(factory = { ctx ->
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.allowFileAccess = false
                                settings.allowContentAccess = false
                                settings.setSupportMultipleWindows(false) // target=_blank opens here
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                                        val s = r.url.scheme?.lowercase()
                                        if (r.isForMainFrame && isGoogle(r.url)) { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(start))) }; finish(); return true } // a school's Google sign-in: Google refuses it here, so Chrome opens the page instead
                                        if (s == "http" || s == "https") return false
                                        if (s == "mailto" || s == "tel") openLink(v.context, r.url.toString()) // never intent:// or file://
                                        return true
                                    }
                                    override fun doUpdateVisitedHistory(v: WebView, url: String?, isReload: Boolean) { canBack = v.canGoBack() }
                                }
                                webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(v: WebView, p: Int) { progress = p }
                                    override fun onReceivedTitle(v: WebView, t: String?) { if (!t.isNullOrBlank()) title = t }
                                    override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
                                        pickFiles?.onReceiveValue(null); pickFiles = cb
                                        picker.launch(p.acceptTypes.firstOrNull { it.isNotBlank() } ?: "*/*")
                                        return true
                                    }
                                }
                                setDownloadListener { url, _, _, _, _ -> openLink(context, url) }
                                view = this
                                load(this, start)
                            }
                        }, onRelease = { it.destroy() }, modifier = Modifier.fillMaxSize())
                    }
                }
            }
        }
    }

    private fun forgetCookies(base: String) {
        val cm = android.webkit.CookieManager.getInstance()
        cm.getCookie(base)?.split(';')?.map { it.substringBefore('=').trim() }?.filter { it.isNotEmpty() }?.forEach {
            cm.setCookie(base, "$it=; Max-Age=0; Path=/; Secure")
        }
    }

    /** Canvas pages: trade the token for a one-time sign-in link (GET /login/session_token). Anything else loads as is. */
    private fun load(w: WebView, url: String) {
        val base = Prefs.canvasBaseUrl
        if (base.isBlank() || !sameHost(url, base) || !Secrets.has("canvasToken")) { w.loadUrl(url); return }
        thread {
            val signed = runCatching { CanvasApi.signInLink(url) }
                .onFailure { app.framy.Trail.add("canvas sign-in link failed: ${(it as? app.framy.canvas.CanvasException)?.fail ?: it.javaClass.simpleName}") }
                .getOrNull()
            w.post {
                // a signed-out visit leaves Canvas cookies (with a stale return page) that undo the sign-in link: drop them first
                if (signed != null) forgetCookies(base)
                w.loadUrl(signed ?: url)
            }
        }
    }
}
