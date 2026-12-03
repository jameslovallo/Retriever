package com.example.rclone

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import com.example.RoverApplication
import com.example.ui.theme.RoverTheme
import kotlinx.coroutines.CancellationException
import org.json.JSONTokener
import java.util.Locale

class OAuthBrowserActivity : ComponentActivity() {

    private var webViewRef: WebView? = null
    private var completed = false

    @OptIn(ExperimentalMaterial3Api::class)
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val initialUrl = intent?.getStringExtra(EXTRA_URL)?.takeIf { it.isNotBlank() }
        if (initialUrl == null) {
            finish()
            return
        }
        val titleHint = intent?.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Sign in" }
        val app = application as RoverApplication

        setContent {
            RoverTheme {
                var pageTitle by remember { mutableStateOf(titleHint) }
                var isLoading by remember { mutableStateOf(true) }
                val backProgress = remember { mutableFloatStateOf(0f) }

                LaunchedEffect(Unit) {
                    app.oauthCompletedEvents.collect {
                        completeAndClose()
                    }
                }

                PredictiveBackHandler {
                    try {
                        it.collect { backProgress.floatValue = it.progress }
                        backProgress.floatValue = 0f
                        val web = webViewRef
                        if (web != null && web.canGoBack()) {
                            web.goBack()
                        } else {
                            finish()
                        }
                    } catch (_: CancellationException) {
                        backProgress.floatValue = 0f
                    }
                }

                Scaffold(
                    modifier = Modifier.graphicsLayer {
                        val progress = backProgress.floatValue
                        scaleX = 1f - 0.035f * progress
                        scaleY = 1f - 0.035f * progress
                        translationX = size.width * 0.06f * progress
                    },
                    topBar = {
                        TopAppBar(
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer
                            ),
                            navigationIcon = {
                                IconButton(
                                    onClick = { finish() },
                                    modifier = Modifier.testTag("oauth_close_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Close browser"
                                    )
                                }
                            },
                            title = {
                                Text(
                                    text = pageTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            actions = {
                                IconButton(
                                    onClick = {
                                        val target = webViewRef?.url ?: initialUrl
                                        openInExternalBrowser(target)
                                    },
                                    modifier = Modifier.testTag("oauth_external_browser_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.OpenInBrowser,
                                        contentDescription = "Open in external browser"
                                    )
                                }
                            }
                        )
                    }
                ) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (isLoading) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        AndroidView(
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    webViewRef = this
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    settings.javaScriptCanOpenWindowsAutomatically = true
                                    CookieManager.getInstance().setAcceptCookie(true)
                                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                                    webChromeClient = object : WebChromeClient() {
                                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                            isLoading = newProgress in 1..99
                                        }

                                        override fun onReceivedTitle(view: WebView?, title: String?) {
                                            if (!title.isNullOrBlank()) {
                                                pageTitle = title
                                            }
                                            if (isRcloneSuccessPage(view?.url, title, null)) {
                                                completeAndClose()
                                            }
                                        }
                                    }

                                    webViewClient = object : WebViewClient() {
                                        override fun shouldOverrideUrlLoading(
                                            view: WebView?,
                                            request: WebResourceRequest?
                                        ): Boolean {
                                            val uri = request?.url ?: return false
                                            val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
                                            if (scheme == "http" || scheme == "https") {
                                                return false
                                            }
                                            return runCatching {
                                                startActivity(Intent(Intent.ACTION_VIEW, uri))
                                                true
                                            }.getOrDefault(false)
                                        }

                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            isLoading = false
                                            val curTitle = view?.title
                                            if (!curTitle.isNullOrBlank()) {
                                                pageTitle = curTitle
                                            } else if (!url.isNullOrBlank()) {
                                                runCatching { Uri.parse(url).host }.getOrNull()?.let {
                                                    pageTitle = it
                                                }
                                            }
                                            if (isRcloneSuccessPage(url, curTitle, null)) {
                                                completeAndClose()
                                                return
                                            }
                                            if (isLoopbackCallbackUrl(url)) {
                                                view?.evaluateJavascript(
                                                    "(function(){return (document.title||'')+'\\n'+(document.body?document.body.innerText:'');})()"
                                                ) { raw ->
                                                    val bodyText = decodeJsStringResult(raw)
                                                    if (isRcloneSuccessPage(url, curTitle, bodyText)) {
                                                        completeAndClose()
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    loadUrl(initialUrl)
                                }
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("oauth_webview")
                        )
                    }
                }
            }
        }
    }

    private fun openInExternalBrowser(url: String) {
        val uri = Uri.parse(url)
        runCatching {
            CustomTabsIntent.Builder().build().launchUrl(this, uri)
        }.onFailure {
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    private fun completeAndClose() {
        if (completed) return
        completed = true
        setResult(RESULT_OK)
        finish()
    }

    override fun onDestroy() {
        webViewRef?.apply {
            stopLoading()
            destroy()
        }
        webViewRef = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_URL = "extra_oauth_url"
        const val EXTRA_TITLE = "extra_oauth_title"

        fun isLoopbackCallbackUrl(url: String?): Boolean {
            if (url.isNullOrBlank()) return false
            val host = runCatching { Uri.parse(url).host }.getOrNull()?.lowercase(Locale.US).orEmpty()
            return host == "127.0.0.1" || host == "localhost"
        }

        fun isRcloneSuccessPage(url: String?, title: String?, bodyText: String?): Boolean {
            if (!isLoopbackCallbackUrl(url)) return false
            val combined = buildString {
                if (!title.isNullOrBlank()) appendLine(title)
                if (!bodyText.isNullOrBlank()) append(bodyText)
            }
            return combined.contains("success", ignoreCase = true)
        }

        internal fun decodeJsStringResult(raw: String?): String {
            if (raw.isNullOrBlank() || raw == "null") return ""
            return runCatching {
                val parsed = JSONTokener(raw).nextValue()
                parsed as? String ?: ""
            }.getOrDefault(raw)
        }
    }
}
