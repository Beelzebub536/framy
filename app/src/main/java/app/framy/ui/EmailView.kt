package app.framy.ui

import android.annotation.SuppressLint
import android.graphics.Color
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.framy.mail.HtmlClean

/** An HTML email as the sender designed it, phone-sized. Only Framy's own fit script runs (CSP nonce); no file access. */
@SuppressLint("SetJavaScriptEnabled") // only the nonce script can run, see HtmlClean.fit
@Composable
fun EmailView(html: String, loadImages: Boolean) {
    // cleaned off the main thread: a crafted email can make the regexes take seconds, never an app freeze
    val clean by produceState<String?>(null, html) {
        value = withContext(Dispatchers.Default) { HtmlClean.fit(HtmlClean.clean(html), java.util.UUID.randomUUID().toString().replace("-", "")) }
    }
    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                setBackgroundColor(Color.WHITE)
                settings.javaScriptEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        val url = request.url
                        // only a real tap may leave the app; a page that redirects itself goes nowhere
                        if (request.hasGesture() && url.scheme?.lowercase() in setOf("http", "https", "mailto")) openLink(view.context, url.toString())
                        return true // the WebView itself never navigates
                    }
                }
            }
        },
        update = {
            it.settings.blockNetworkLoads = !loadImages
            it.settings.loadsImagesAutomatically = loadImages
            val page = clean
            if (page != null && it.tag != page to loadImages) {
                it.tag = page to loadImages
                it.loadDataWithBaseURL(null, page, "text/html", "utf-8", null)
            }
        },
        onRelease = { it.destroy() },
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(androidx.compose.ui.graphics.Color.White),
    )
}
