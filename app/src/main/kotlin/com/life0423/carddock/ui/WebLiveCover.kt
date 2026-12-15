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
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.ViewModel
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.life0423.carddock.ui.theme.DockColors

/** 由当前卡坞空间持有。旋转时保留卡内历史，切换身份时释放，也不写进系统的实例状态。 */
internal class PageNavigationHistory : ViewModel() {
    val entries = mutableMapOf<Pair<String, String>, Bundle>()
}

/** WebView 必须先绑定当前空间再加载任何内容。未提供会话时绝不回退到进程默认 Cookie。 */
internal fun interface PageSession {
    fun bind(page: WebView)
}

internal val LocalPageSession = staticCompositionLocalOf<Lazy<PageSession?>> { lazyOf(null) }

internal fun pageSession(profile: String): PageSession? {
    if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return null
    return PageSession { page -> WebViewCompat.setProfile(page, profile) }
}

/** 旧系统仍可保存链接、用外部浏览器核对。提示避免把外部登录态当成卡坞账号的一部分。 */
@Composable
private fun UnsupportedPage(modifier: Modifier, compact: Boolean) {
    Box(modifier.background(DockColors.SurfaceSubtle), contentAlignment = Alignment.Center) {
        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PaperPicture(PaperArt.Globe, Modifier.size(if (compact) 50.dp else 80.dp))
            Text("请用系统浏览器打开", style = MaterialTheme.typography.labelLarge, color = DockColors.Text)
            if (!compact) Text("当前 WebView 无法分开保存不同账号的网页数据。更新系统 WebView 后可在卡内浏览，外部浏览器沿用它自己的登录状态。",
                style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted)
        }
    }
}

/** 放在卡片标题栏或窗口工具栏，避免遮住网页左上角的内容与按钮。 */
@Composable
internal fun WebBackButton(target: WebView?, modifier: Modifier = Modifier) {
    if (target != null) IconButton(onClick = { target.goBack() }, modifier = modifier) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回上一页", modifier = Modifier.size(19.dp), tint = DockColors.Text)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun WebLiveCover(url: String, modifier: Modifier = Modifier, scrollPage: Boolean = true,
                          history: Bundle? = null,
                          cardPreview: Boolean = false,
                          crop: ViewportCrop? = null,
                          onBackChange: ((WebView?) -> Unit)? = null,
                          onVisiblePage: ((WebView?) -> Unit)? = null) {
    val session = LocalPageSession.current.value
    if (session == null) {
        UnsupportedPage(modifier, cardPreview)
        return
    }
    val scrollInside by rememberUpdatedState(scrollPage)
    // 从浏览模式切换到固定取景时，重新加载取景页，不沿用刚才已跳转的网页。
    key(session, url, cardPreview, crop) {
        var failed by remember { mutableStateOf(false) }
        var loading by remember { mutableStateOf(crop != null || history?.isEmpty != false) }
        var browser by remember { mutableStateOf<WebView?>(null) }
        var canGoBack by remember { mutableStateOf(false) }
        DisposableEffect(browser, canGoBack) {
            onBackChange?.invoke(browser.takeIf { canGoBack })
            onDispose { onBackChange?.invoke(null) }
        }
        val hostLabel = remember(url) { Uri.parse(url).host.orEmpty() }
        // 仅展开的卡片接管系统返回。全屏浏览器有自己的返回处理。
        BackHandler(history != null && !cardPreview && canGoBack) { browser?.goBack() }
        Box(modifier.clipToBounds(), contentAlignment = Alignment.Center) {
            // 细长选区两侧留白，网页和可触摸范围都只占用选区自身的尺寸。
            val viewport = if (cardPreview && crop != null) Modifier.aspectRatio(crop.effectiveAspect)
                else Modifier.fillMaxSize()
            AndroidView(
                modifier = viewport.graphicsLayer { clip = true },
                factory = { context ->
                    val page = object : WebView(context) {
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
                        session.bind(this)
                        browser = this
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        // 仅框选时固定网页排版，展开阅读和普通网页仍跟随系统字号。
                        if (crop != null) settings.textZoom = 100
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
                                    canGoBack = view.canGoBack()
                                    if (!failed) onVisiblePage?.invoke(view)
                                }
                            }

                            override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                                canGoBack = view.canGoBack()
                                // 放大或收起时新视图可能先创建。导航后就移交历史，固定取景不覆盖阅读进度。
                                if (crop == null && history != null && (canGoBack || view.canGoForward())) {
                                    view.saveState(history)
                                }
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
                            val restored = history?.takeIf { crop == null && !it.isEmpty }?.let { restoreState(it) }
                            if (restored == null) loadUrl(url) else canGoBack = restored.currentIndex > 0
                        }
                    }
                    WebViewport(page, cardPreview, crop)
                },
                onReset = null,
                onRelease = { viewport ->
                    val view = viewport.page
                    // 仅回看固定选区不覆盖展开时的浏览进度。
                    if (crop == null) history?.let { view.saveState(it) }
                    viewport.removeView(view)
                    view.stopLoading()
                    view.webViewClient = WebViewClient()
                    view.destroy()
                },
            )
            if (cardPreview && loading && !failed) {
                Box(Modifier.fillMaxSize().background(DockColors.SurfaceSubtle), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(22.dp), color = DockColors.Mint, strokeWidth = 2.dp)
                }
            } else if (loading && !failed) {
                Box(
                    modifier = Modifier.fillMaxSize().background(DockColors.SurfaceSubtle),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(DockColors.Surface),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = DockIcons.Layers,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = DockColors.Muted,
                            )
                        }
                        if (hostLabel.isNotBlank()) {
                            Text(
                                text = hostLabel,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = DockColors.Text.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = "页面加载中",
                            fontSize = 12.sp,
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
                        TextButton(onClick = { browser?.reload() }) {
                            Text(if (cardPreview) "加载失败，重试" else "网页加载失败 · 重试")
                        }
                    }
                }
            }
        }
    }
}
