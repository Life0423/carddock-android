package com.life0423.carddock.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.MotionEvent
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.life0423.carddock.ui.theme.DockColors

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun WebLiveCover(url: String, modifier: Modifier = Modifier, scrollPage: Boolean = true,
                          history: Bundle? = null,
                          topAlignedLoading: Boolean = false,
                          onVisiblePage: ((WebView?) -> Unit)? = null) {
    val scrollInside by rememberUpdatedState(scrollPage)
    key(url) {
        var failed by remember { mutableStateOf(false) }
        var loading by remember { mutableStateOf(history?.isEmpty != false) }
        var browser by remember { mutableStateOf<WebView?>(null) }
        var canGoBack by remember { mutableStateOf(false) }
        val hostLabel = remember(url) { Uri.parse(url).host.orEmpty() }
        Box(modifier.clipToBounds(), contentAlignment = Alignment.Center) {
            AndroidView(
                modifier = Modifier.fillMaxSize().graphicsLayer { clip = true },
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
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                                failed = false
                                loading = true
                                onVisiblePage?.invoke(null)
                            }

                            // 只有实际完成加载的主文档可被选为封面，忽略前一次导航迟到的回调。
                            override fun onPageFinished(view: WebView, url: String) {
                                if (view.url == url) {
                                    loading = false
                                    if (!failed) onVisiblePage?.invoke(view)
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
                                }
                            }

                            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                                if (request.isForMainFrame) {
                                    failed = true
                                    onVisiblePage?.invoke(null)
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
            if (loading && !failed) {
                Box(
                    modifier = Modifier.fillMaxSize().background(DockColors.SurfaceSubtle),
                    contentAlignment = if (topAlignedLoading) Alignment.TopCenter else Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                top = if (topAlignedLoading) 54.dp else 16.dp,
                                start = 16.dp,
                                end = 16.dp,
                                bottom = 16.dp,
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (topAlignedLoading) 44.dp else 40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(DockColors.Surface),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = DockIcons.Layers,
                                contentDescription = null,
                                modifier = Modifier.size(if (topAlignedLoading) 20.dp else 18.dp),
                                tint = DockColors.Muted,
                            )
                        }
                        if (hostLabel.isNotBlank()) {
                            Text(
                                text = hostLabel,
                                fontSize = if (topAlignedLoading) 18.sp else 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = DockColors.Text.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = "页面加载中",
                            fontSize = if (topAlignedLoading) 14.sp else 12.sp,
                            color = DockColors.Muted,
                            maxLines = 1,
                        )
                    }
                    if (onVisiblePage != null) {
                        LinearProgressIndicator(
                            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().height(2.dp),
                            color = DockColors.Mint,
                            trackColor = DockColors.Outline,
                        )
                    }
                }
            }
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
