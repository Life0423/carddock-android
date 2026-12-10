package com.life0423.carddock.platform.routes

import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.life0423.carddock.core.model.PageNavigationStep
import com.life0423.carddock.ui.DockIcons
import com.life0423.carddock.ui.theme.CardDockTheme
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 用户在分屏中查看来源页面，点选卡坞列出的可见控件。 */
class AppControlActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 控件名称可能含有来源应用的私密信息，防止卡坞面板出现在录屏或最近任务截图。
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        val target = intent.getStringExtra(EXTRA_COMPONENT)?.let(ComponentName::unflattenFromString)
        if (target == null || target.packageName == packageName || Build.VERSION.SDK_INT < 32) { finish(); return }
        val label = intent.getStringExtra(Intent.EXTRA_TITLE).orEmpty().ifBlank { target.packageName }
        setContent {
            var requested by rememberSaveable { mutableStateOf(false) }
            var serviceAvailable by remember { mutableStateOf(PageRouteService.instance != null) }
            var active by remember { mutableStateOf<PageRouteService?>(null) }
            var observed by remember { mutableStateOf<RouteWindow?>(null) }
            var status by remember { mutableStateOf("") }
            var feedback by remember { mutableStateOf("") }
            var dispatching by remember { mutableStateOf(false) }
            val scope = rememberCoroutineScope()

            LaunchedEffect(requested) {
                lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    try {
                        while (true) {
                            val service = PageRouteService.instance
                            serviceAvailable = service != null
                            val candidate = service?.takeIf { requested && isInMultiWindowMode }
                            if (active !== candidate) {
                                active?.endControls(target.packageName)
                                active = candidate?.takeIf { it.beginControls(target.packageName) }
                            }
                            val current = active
                            observed = current?.let {
                                withContext(Dispatchers.IO) { it.controlWindow(this@AppControlActivity, target.packageName) }
                            }
                            status = when {
                                !requested -> ""
                                service == null -> "页面导航尚未连接"
                                !isInMultiWindowMode -> "请让卡坞与来源应用分屏显示。也可从最近任务中选择分屏。"
                                active == null -> "请先结束其他正在进行的页面导航。"
                                observed == null -> "找不到可操作的来源窗口。请在另一侧打开来源应用，收起键盘或完成系统提示。"
                                observed?.actions.isNullOrEmpty() && observed?.scrolls.isNullOrEmpty() ->
                                    "此页没有可识别的操作。可以直接操作另一侧的来源页面。"
                                else -> "点选控件即可操作另一侧的来源页面。"
                            }
                            delay(750)
                        }
                    } finally {
                        active?.endControls(target.packageName)
                        active = null
                        observed = null
                    }
                }
            }

            fun openSource(split: Boolean) {
                var source = Intent.makeMainActivity(target)
                if (split) {
                    // 系统文件管理器的桌面入口可能另开任务，让分屏的一侧变空。下载目录可直接打开文件窗口。
                    val files = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_FILES).setPackage(target.packageName)
                    @Suppress("DEPRECATION")
                    val systemFiles = packageManager.queryIntentActivities(files, PackageManager.MATCH_SYSTEM_ONLY)
                        .any { it.activityInfo.name == target.className }
                    if (systemFiles) {
                        val downloads = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).setPackage(target.packageName)
                        val handler = downloads.resolveActivityInfo(packageManager, PackageManager.MATCH_DEFAULT_ONLY)
                        if (handler?.packageName == target.packageName && handler.exported) source = downloads
                    }
                    source.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
                }
                source.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try {
                    startActivity(source)
                    if (split) { requested = true; feedback = "" } else finish()
                } catch (_: ActivityNotFoundException) {
                    feedback = "来源入口已不可用。"
                } catch (_: SecurityException) {
                    feedback = "来源应用未允许打开此入口。"
                }
            }

            fun perform(screen: RouteWindow, step: PageNavigationStep, node: AccessibilityNodeInfo) {
                val service = active ?: return
                if (dispatching) return
                dispatching = true
                scope.launch {
                    try {
                        val current = withContext(Dispatchers.IO) { service.controlWindow(this@AppControlActivity, target.packageName) }
                        val actual = if (step.scrollForward == null) current?.actions?.get(step.label) else current?.scrolls?.get(step)
                        feedback = when {
                            isFinishing || active !== service || !isInMultiWindowMode ||
                                !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || current == null ||
                                current.title != screen.title || current.headings != screen.headings ||
                                node != actual -> "页面已变化，请重新选择。"
                            current.perform(step) -> "已请求操作 · ${step.label}"
                            else -> "来源应用未执行此操作。"
                        }
                    } finally {
                        dispatching = false
                    }
                }
            }

            val appIcon = remember(target) {
                try { packageManager.getActivityIcon(target).toBitmap(112, 112).asImageBitmap() }
                catch (_: PackageManager.NameNotFoundException) { null }
            }
            CardDockTheme {
                Box(Modifier.fillMaxSize().background(DockColors.Background)) {
                    val screen = observed
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Surface(
                                    onClick = ::finish,
                                    modifier = Modifier.size(36.dp),
                                    shape = CircleShape,
                                    color = DockColors.Surface,
                                    border = BorderStroke(0.6.dp, DockColors.Outline),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回卡坞", Modifier.size(18.dp), tint = DockColors.Text)
                                    }
                                }
                                appIcon?.let {
                                    Box(
                                        Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).background(DockColors.Surface),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Image(it, null, Modifier.size(28.dp).clip(RoundedCornerShape(7.dp)))
                                    }
                                }
                                Text(
                                    text = label,
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = DockColors.Text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        item {
                            DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        text = when {
                                            screen != null && feedback.isNotEmpty() -> feedback
                                            requested -> status
                                            else -> "卡坞会读取所选应用当前可见的按钮和列表。只有点选后才执行操作，退出面板即停止读取。"
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = DockColors.Text,
                                    )
                                    if (screen == null && feedback.isNotEmpty()) {
                                        Text(feedback, style = MaterialTheme.typography.bodySmall, color = DockColors.Error)
                                    }
                                    if (!serviceAvailable) {
                                        Text("请先在无障碍设置中开启「卡坞 · 页面导航」。", style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                                        Button(
                                            onClick = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                                            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                                            shape = RoundedCornerShape(12.dp),
                                        ) { Text("打开无障碍设置", fontWeight = FontWeight.SemiBold) }
                                    }
                                    if (serviceAvailable && screen == null) {
                                        Button(
                                            onClick = { openSource(true) },
                                            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                                            shape = RoundedCornerShape(12.dp),
                                        ) { Text(if (requested) "重新打开分屏" else "开始分屏操控", fontWeight = FontWeight.SemiBold) }
                                    }
                                }
                            }
                        }
                        if (screen != null) {
                            val scrolls = screen.scrolls.entries.distinctBy { it.key.scrollForward to it.value }
                            if (scrolls.isNotEmpty()) {
                                item {
                                    DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                                        Column {
                                            scrolls.forEachIndexed { idx, (step, node) ->
                                                if (idx > 0) HorizontalDivider(Modifier.padding(horizontal = 14.dp), thickness = 0.5.dp, color = DockColors.Outline)
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable(enabled = !dispatching) { perform(screen, step, node) }
                                                        .heightIn(min = 52.dp)
                                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                ) {
                                                    Icon(DockIcons.Layers, null, Modifier.size(18.dp), tint = DockColors.Mint)
                                                    Text(
                                                        text = (if (step.scrollForward == true) "向下浏览" else "向上浏览") + " · " + step.label,
                                                        modifier = Modifier.weight(1f),
                                                        style = MaterialTheme.typography.bodyLarge,
                                                        fontWeight = FontWeight.Medium,
                                                        color = DockColors.Text,
                                                    )
                                                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = DockColors.Muted)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            if (screen.actions.isNotEmpty()) {
                                item {
                                    DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                                        Column {
                                            screen.actions.entries.forEachIndexed { idx, (name, node) ->
                                                if (idx > 0) HorizontalDivider(Modifier.padding(horizontal = 14.dp), thickness = 0.5.dp, color = DockColors.Outline)
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable(enabled = !dispatching) { perform(screen, PageNavigationStep(name), node) }
                                                        .heightIn(min = 52.dp)
                                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                ) {
                                                    Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = DockColors.Text)
                                                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = DockColors.Muted)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            OutlinedButton(
                                onClick = { openSource(false) },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(0.8.dp, DockColors.OutlineStrong),
                            ) { Text("直接打开来源应用", color = DockColors.Text) }
                        }
                    }
                }
            }
        }
    }

    companion object {
        private const val EXTRA_COMPONENT = "component"

        internal fun intent(context: Context, component: ComponentName, title: String): Intent =
            Intent(context, AppControlActivity::class.java).putExtra(EXTRA_COMPONENT, component.flattenToString())
                .putExtra(Intent.EXTRA_TITLE, title)
    }
}
