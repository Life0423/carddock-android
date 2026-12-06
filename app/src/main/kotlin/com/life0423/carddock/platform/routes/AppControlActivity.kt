package com.life0423.carddock.platform.routes

import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.life0423.carddock.core.model.PageNavigationStep
import com.life0423.carddock.ui.theme.CardDockTheme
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

            CardDockTheme {
                Surface(Modifier.fillMaxSize()) {
                    val screen = observed
                    LazyColumn(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp),
                        contentPadding = PaddingValues(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        item {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(::finish) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回卡坞") }
                                Text(label, style = MaterialTheme.typography.titleLarge)
                            }
                        }
                        item {
                            Text(when {
                                screen != null && feedback.isNotEmpty() -> feedback
                                requested -> status
                                else -> "卡坞会读取所选应用当前可见的按钮和列表。只有点选后才执行操作，退出面板即停止读取。"
                            },
                                style = MaterialTheme.typography.bodyMedium)
                        }
                        if (screen == null && feedback.isNotEmpty()) item { Text(feedback, style = MaterialTheme.typography.labelLarge) }
                        if (!serviceAvailable) item {
                            Text("请先在无障碍设置中开启「卡坞 · 页面导航」。")
                            Button({ startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) { Text("打开无障碍设置") }
                        }
                        if (serviceAvailable && screen == null) item {
                            Button({ openSource(true) }) { Text(if (requested) "重新打开分屏" else "开始分屏操控") }
                        }
                        if (screen != null) {
                            for ((step, node) in screen.scrolls.entries.distinctBy { it.key.scrollForward to it.value }) item(key = "scroll:${step.scrollForward}:${step.label}") {
                                OutlinedButton({ perform(screen, step, node) }, Modifier.fillMaxWidth(), enabled = !dispatching) {
                                    Text((if (step.scrollForward == true) "向下浏览" else "向上浏览") + " · " + step.label)
                                }
                            }
                            for ((name, node) in screen.actions) item(key = "action:$name") {
                                OutlinedButton({ perform(screen, PageNavigationStep(name), node) }, Modifier.fillMaxWidth(),
                                    enabled = !dispatching) { Text(name) }
                            }
                        }
                        item { TextButton({ openSource(false) }) { Text("直接打开来源应用") } }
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
