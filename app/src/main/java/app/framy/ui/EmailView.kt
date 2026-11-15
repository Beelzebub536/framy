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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.framy.mail.HtmlClean

/** An HTML email as the sender designed it: no scripts, no file access, links open outside Framy. */
@SuppressLint("SetJavaScriptEnabled") // explicitly set to false below
@Composable
fun EmailView(html: String, loadImages: Boolean) {
    val clean = remember(html) { HtmlClean.clean(html) }
    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                setBackgroundColor(Color.WHITE)
                settings.javaScriptEnabled = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.useWideViewPort = true // fit wide newsletters to the screen, like Gmail
                settings.loadWithOverviewMode = true
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        val url = request.url
                        // only a real tap may leave the app; a page that redirects itself goes nowhere
                        if (request.hasGesture() && url.scheme?.lowercase() in setOf("http", "https", "mailto")) openExternally(view.context, url.toString())
                        return true // the WebView itself never navigates
                    }
                }
            }
        },
        update = {
            it.settings.blockNetworkLoads = !loadImages
            it.settings.loadsImagesAutomatically = loadImages
            if (it.tag != clean to loadImages) {
                it.tag = clean to loadImages
                it.loadDataWithBaseURL(null, clean, "text/html", "utf-8", null)
            }
        },
        onRelease = { it.destroy() },
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(androidx.compose.ui.graphics.Color.White),
    )
}
