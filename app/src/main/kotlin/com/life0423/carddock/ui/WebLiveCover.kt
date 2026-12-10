package com.life0423.carddock.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Bundle
import android.view.MotionEvent
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun WebLiveCover(url: String, modifier: Modifier = Modifier, scrollPage: Boolean = true,
                          history: Bundle? = null,
                          onVisiblePage: ((WebView?) -> Unit)? = null,
                          onPageTitle: ((String?, String?) -> Unit)? = null) {
    val scrollInside by rememberUpdatedState(scrollPage)
    val reportTitle by rememberUpdatedState(onPageTitle)
    key(url) {
        var failed by remember { mutableStateOf(false) }
        var loading by remember { mutableStateOf(onVisiblePage != null) }
        var browser by remember { mutableStateOf<WebView?>(null) }
        var canGoBack by remember { mutableStateOf(false) }
        Box(modifier, contentAlignment = Alignment.Center) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    object : WebView(context) {
                        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                            if (!scrollInside) {
                                val handled = super.dispatchTouchEvent(event)
                                parent?.requestDisallowInterceptTouchEvent(false)
                                return handled
                            }
                            when (event.actionMasked) {
                                MotionEvent.ACTION_DOWN -> parent?.requestDisallowInterceptTouchEvent(
                                    canScrollVertically(-1) || canScrollVertically(1)
                                )
                                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                                    parent?.requestDisallowInterceptTouchEvent(false)
                            }
                            return super.dispatchTouchEvent(event)
                        }
                    }.apply {
                        browser = this
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                                failed = false
                                loading = onVisiblePage != null
                                onVisiblePage?.invoke(null)
                                reportTitle?.invoke(null, null)
                            }

                            // 只有实际完成加载的主文档可被选为封面，忽略前一次导航迟到的回调。
                            override fun onPageFinished(view: WebView, url: String) {
                                if (view.url == url) {
                                    loading = false
                                    if (!failed) {
                                        onVisiblePage?.invoke(view)
                                        reportTitle?.invoke(view.title, url)
                                    }
                                }
                            }

                            override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                                canGoBack = view.canGoBack()
                            }

                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                                !request.url.scheme.equals("https", ignoreCase = true)

                            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                                if (request.isForMainFrame) {
                                    failed = true
                                    onVisiblePage?.invoke(null)
                                    reportTitle?.invoke(null, null)
                                }
                            }

                            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                                if (request.isForMainFrame) {
                                    failed = true
                                    onVisiblePage?.invoke(null)
                                    reportTitle?.invoke(null, null)
                                }
                            }
                        }
                        if (pageLink(url)?.toString() != url) {
                            failed = true
                        } else {
                            val restored = history?.takeUnless { it.isEmpty }?.let { restoreState(it) }
                            if (restored == null) loadUrl(url) else canGoBack = restored.currentIndex > 0
                        }
                    }
                },
                onReset = null,
                onRelease = { view ->
                    history?.let { view.saveState(it) }
                    view.stopLoading()
                    view.webViewClient = WebViewClient()
                    view.destroy()
                },
            )
            if (loading && !failed) LinearProgressIndicator(Modifier.align(Alignment.TopCenter).fillMaxWidth())
            if (failed) {
                Surface(Modifier.fillMaxSize()) {
                    Box(contentAlignment = Alignment.Center) {
                        TextButton(onClick = { browser?.reload() }) { Text("网页加载失败 · 重试") }
                    }
                }
            }
            if (canGoBack) {
                Surface(modifier = Modifier.align(Alignment.TopStart), shape = CircleShape) {
                    IconButton(onClick = { browser?.goBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回上一页")
                    }
                }
            }
        }
    }
}
