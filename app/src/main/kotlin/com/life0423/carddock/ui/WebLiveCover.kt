package com.life0423.carddock.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.LruCache
import android.view.MotionEvent
import android.view.View
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import com.life0423.carddock.ui.theme.DockColors
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** 首页与展开态共用网页权限设置和跳转规则。 */
@SuppressLint("SetJavaScriptEnabled")
private fun WebView.configurePage() {
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.allowFileAccess = false
    settings.allowContentAccess = false
    settings.useWideViewPort = true
    settings.loadWithOverviewMode = true
}

private open class HttpsPageClient : WebViewClient() {
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
        !request.url.scheme.equals("https", ignoreCase = true)
}

private data class WebFrame(val bitmap: Bitmap, val capturedAt: Long)

// 整个首页串行采集，网格滑动时只保留有字节预算的位图缓存。
private val webCaptureSlot = Mutex()
private val webFrames = object : LruCache<String, WebFrame>(4 * 1024 * 1024) {
    override fun sizeOf(key: String, value: WebFrame) = value.bitmap.allocationByteCount
}

/** 折叠态显示 URL 最近一次成功截取的首屏。active 由网格可见性和前台状态决定。 */
@Composable
internal fun WebHomeThumbnail(
    url: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onFrameTime: (Long?) -> Unit,
    fallback: @Composable () -> Unit,
) {
    val allowed = remember(url) { pageLink(url)?.toString() == url }
    var frame by remember(url) { mutableStateOf(webFrames.get(url)) }
    val reportTime by rememberUpdatedState(onFrameTime)
    LaunchedEffect(url, frame) { reportTime(frame?.capturedAt) }

    Box(modifier) {
        if (active && allowed) {
            var host by remember { mutableStateOf<FrameLayout?>(null) }
            var size by remember { mutableStateOf(IntSize.Zero) }
            AndroidView(
                modifier = Modifier.fillMaxSize().onSizeChanged { size = it },
                factory = { context ->
                    FrameLayout(context).apply {
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                        descendantFocusability = FrameLayout.FOCUS_BLOCK_DESCENDANTS
                        host = this
                    }
                },
            )
            LaunchedEffect(url, host, size) {
                val container = host ?: return@LaunchedEffect
                if (size.width == 0 || size.height == 0) return@LaunchedEffect
                while (true) {
                    webCaptureSlot.withLock {
                        // 同一 URL 可能同时出现在多张卡上，排队期间可直接复用刚采到的帧。
                        val cached = webFrames.get(url)
                        if (cached != null && System.currentTimeMillis() - cached.capturedAt in 0L until HOME_FRAME_INTERVAL_MS) {
                            frame = cached
                            return@withLock
                        }
                        container.captureWebFrame(url, size)?.let { bitmap ->
                            val fresh = WebFrame(bitmap, System.currentTimeMillis())
                            webFrames.put(url, fresh)
                            frame = fresh
                        }
                    }
                    val age = System.currentTimeMillis() - (frame?.capturedAt ?: 0L)
                    delay(if (age in 0L until HOME_FRAME_INTERVAL_MS) HOME_FRAME_INTERVAL_MS - age else HOME_FRAME_INTERVAL_MS)
                }
            }
        }
        // 在已附着的采集视图上盖住加载过程；对外显示的始终是完整帧或卡片封面。
        Box(Modifier.fillMaxSize().background(DockColors.Raised)) {
            val current = frame
            if (current == null) fallback() else Image(
                current.bitmap.asImageBitmap(), null, Modifier.fillMaxSize(),
                alignment = Alignment.TopCenter, contentScale = ContentScale.Crop,
            )
        }
    }
}

/** 以手机网页宽度排版并截取顶部。加载失败或超时返回 null，离开可见区域立即销毁浏览器。 */
private suspend fun FrameLayout.captureWebFrame(url: String, size: IntSize): Bitmap? {
    val width = maxOf(size.width, (320 * resources.displayMetrics.density).roundToInt())
    val height = (width.toFloat() * size.height / size.width).roundToInt().coerceAtLeast(1)
    val browser = object : WebView(context) {
        override fun dispatchTouchEvent(event: MotionEvent) = false
    }.apply {
        configurePage()
        // 没有 viewport 的桌面站也按手机宽度截取左上角，避免整页缩进小卡。
        settings.useWideViewPort = false
        settings.loadWithOverviewMode = false
        settings.cacheMode = WebSettings.LOAD_NO_CACHE
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        pivotX = 0f
        pivotY = 0f
        scaleX = size.width.toFloat() / width
        scaleY = scaleX
    }
    addView(browser, width, height)
    try {
        val ready = withTimeoutOrNull(12_000L) {
            suspendCancellableCoroutine<Boolean> { result ->
                browser.webViewClient = object : HttpsPageClient() {
                    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                        if (request.isForMainFrame && result.isActive) result.resume(false)
                    }

                    override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                        if (request.isForMainFrame && result.isActive) result.resume(false)
                    }

                    override fun onPageFinished(view: WebView, finishedUrl: String) {
                        if (finishedUrl != view.url || !result.isActive) return
                        // onPageFinished 早于 Chromium 提交新画面；等待绘制屏障再发布采集时间。
                        view.postVisualStateCallback(0L, object : WebView.VisualStateCallback() {
                            override fun onComplete(requestId: Long) {
                                if (finishedUrl == view.url && result.isActive) result.resume(true)
                            }
                        })
                    }
                }
                browser.loadUrl(url)
            }
        }
        if (ready != true) return null
        val scale = minOf(1f, 512f / maxOf(width, height))
        val bitmap = Bitmap.createBitmap(
            (width * scale).roundToInt().coerceAtLeast(1),
            (height * scale).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888,
        )
        browser.draw(Canvas(bitmap).apply { scale(scale, scale) })
        return bitmap
    } finally {
        browser.webViewClient = WebViewClient()
        browser.stopLoading()
        removeView(browser)
        browser.destroy()
    }
}

/** 展开态保留可滚动、可回退的交互式网页。 */
@Composable
internal fun WebLiveCover(url: String, modifier: Modifier = Modifier) {
    key(url) {
        var failed by remember { mutableStateOf(false) }
        var browser by remember { mutableStateOf<WebView?>(null) }
        var canGoBack by remember { mutableStateOf(false) }
        Box(modifier, contentAlignment = Alignment.Center) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    object : WebView(context) {
                        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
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
                        configurePage()
                        webViewClient = object : HttpsPageClient() {
                            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                                failed = false
                            }

                            override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                                canGoBack = view.canGoBack()
                            }

                            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                                if (request.isForMainFrame) failed = true
                            }

                            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                                if (request.isForMainFrame) failed = true
                            }
                        }
                        if (pageLink(url)?.toString() == url) loadUrl(url) else failed = true
                    }
                },
                onReset = null,
                onRelease = { view ->
                    view.stopLoading()
                    view.webViewClient = WebViewClient()
                    view.destroy()
                },
            )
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
