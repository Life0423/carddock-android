package com.life0423.carddock.platform.routes

import com.life0423.carddock.platform.navigationPrompt
import com.life0423.carddock.platform.rememberPageService

import android.app.Activity
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import com.life0423.carddock.CardDockApplication
import com.life0423.carddock.bindWorkspace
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.life0423.carddock.core.model.PageNavigationStep
import com.life0423.carddock.platform.embedding.CardActivityHost
import com.life0423.carddock.ui.AppCoverPicture
import com.life0423.carddock.ui.DockIcons
import com.life0423.carddock.ui.PaperIllustrations
import com.life0423.carddock.ui.paperWash
import com.life0423.carddock.ui.rememberAppCover
import com.life0423.carddock.ui.spaceBackdrop
import com.life0423.carddock.ui.theme.CardDockTheme
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 普通应用入口可由系统并排打开。这里只创建启动意图，不请求页面读取或假定分屏已建立。 */
internal fun Context.adjacentAppIntent(target: ComponentName): Intent {
    var source = Intent.makeMainActivity(target)
    // 系统文件管理器的桌面入口可能另开任务，让分屏的一侧变空。下载目录可直接打开文件窗口。
    val systemFiles = if (Build.VERSION.SDK_INT >= 29) {
        val files = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_FILES).setPackage(target.packageName)
        @Suppress("DEPRECATION")
        packageManager.queryIntentActivities(files, PackageManager.MATCH_SYSTEM_ONLY)
            .any { it.activityInfo.name == target.className }
    } else false
    if (systemFiles) {
        val downloads = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).setPackage(target.packageName)
        val handler = downloads.resolveActivityInfo(packageManager, PackageManager.MATCH_DEFAULT_ONLY)
        if (handler?.packageName == target.packageName && handler.exported) source = downloads
    }
    return source.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
}

/** 用户在分屏中查看来源页面，点选卡坞列出的可见控件。 */
class AppControlActivity : ComponentActivity() {
    private enum class Mode { ADJACENT, CONTROLS, EXTERNAL }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (application is CardDockApplication && bindWorkspace() == null) return
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        val target = intent.getStringExtra(EXTRA_COMPONENT)?.let(ComponentName::unflattenFromString)
        if (target == null || target.packageName == packageName || Build.VERSION.SDK_INT < 32) { finish(); return }
        val label = intent.getStringExtra(Intent.EXTRA_TITLE).orEmpty().ifBlank { target.packageName }
        setContent {
            var requested by rememberSaveable { mutableStateOf(false) }
            val serviceAvailable = PageRouteService.instance != null
            val navigationState = rememberPageService(PageRouteService::class.java, serviceAvailable)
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
                            val candidate = service?.takeIf { requested && isInMultiWindowMode }
                            if (active !== candidate) {
                                active?.endControls(target.packageName)
                                active = candidate?.takeIf { it.beginControls(target.packageName) }
                            }
                            val current = active
                            observed = current?.let {
                                withContext(Dispatchers.IO) { it.controlWindow(this@AppControlActivity, target.packageName) }
                            }
                            // 系统接受启动请求并不代表应用已经显示。只在确认对应来源窗口后记录使用。
                            if (observed != null) setResult(Activity.RESULT_OK)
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

            fun openSource(mode: Mode) {
                val source = when (mode) {
                    Mode.ADJACENT -> adjacentAppIntent(target)
                    Mode.CONTROLS -> adjacentAppIntent(target).addFlags(Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
                    Mode.EXTERNAL -> Intent.makeMainActivity(target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                try {
                    startActivity(source)
                    when (mode) {
                        Mode.ADJACENT -> finish()
                        Mode.CONTROLS -> { requested = true; feedback = "" }
                        Mode.EXTERNAL -> { setResult(CardActivityHost.RESULT_OPENED_EXTERNALLY); finish() }
                    }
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

            CardDockTheme {
                PaperIllustrations {
                    // 沿用应用卡的图标和插画，收起说明后给实时控件留出空间。
                    val cover = rememberAppCover(target.flattenToString(), label)
                    val screen = observed
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().spaceBackdrop().safeDrawingPadding().padding(horizontal = 16.dp),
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
                                    modifier = Modifier.size(44.dp),
                                    shape = CircleShape,
                                    color = DockColors.Surface,
                                    border = BorderStroke(0.6.dp, DockColors.Outline),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回卡坞", Modifier.size(18.dp), tint = DockColors.Text)
                                    }
                                }
                                cover.icon?.let {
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
                        if (!requested) item {
                            DockCardFrame(shape = RoundedCornerShape(22.dp)) {
                                Column(Modifier.fillMaxWidth().paperWash(cover.ink).padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text("直接操作原应用", style = MaterialTheme.typography.titleLarge,
                                                fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                                            Text("尝试在另一侧打开应用。无需开启页面导航，卡坞不会读取页面。",
                                                style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted)
                                        }
                                        AppCoverPicture(cover, Modifier.size(92.dp))
                                    }
                                    if (feedback.isNotEmpty()) {
                                        Text(feedback, style = MaterialTheme.typography.bodySmall, color = DockColors.Error)
                                    }
                                    Button(
                                        onClick = { openSource(Mode.ADJACENT) },
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                        shape = RoundedCornerShape(15.dp),
                                    ) {
                                        Icon(DockIcons.SplitScreen, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("与卡坞并排", fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                        item {
                            DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (!requested) Row(verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(DockIcons.AccessibilityEye, null, Modifier.size(20.dp), tint = DockColors.Accent)
                                        Text("从卡坞操控", style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                                    }
                                    Text(
                                        text = when {
                                            screen != null && feedback.isNotEmpty() -> feedback
                                            requested -> status
                                            else -> "读取另一侧可见的按钮和列表，点选后才执行操作。退出面板即停止读取。"
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (requested) DockColors.Text else DockColors.Muted,
                                    )
                                    if (requested && screen == null && feedback.isNotEmpty()) {
                                        Text(feedback, style = MaterialTheme.typography.bodySmall, color = DockColors.Error)
                                    }
                                    if (!serviceAvailable) {
                                        Text(navigationPrompt(navigationState), style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                                        OutlinedButton(
                                            onClick = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                            shape = RoundedCornerShape(12.dp),
                                        ) { Text("打开无障碍设置", fontWeight = FontWeight.SemiBold) }
                                    }
                                    if (serviceAvailable && screen == null) {
                                        Button(
                                            onClick = { openSource(Mode.CONTROLS) },
                                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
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
                            TextButton(
                                onClick = { openSource(Mode.EXTERNAL) },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) { Text("直接打开来源应用", color = DockColors.Muted) }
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
