package com.life0423.carddock.platform.routes

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.graphics.Color
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.life0423.carddock.CardDockApplication
import com.life0423.carddock.bindWorkspace
import com.life0423.carddock.platform.AccessibilityServiceState
import com.life0423.carddock.platform.navigationPrompt
import com.life0423.carddock.platform.rememberPageService
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import com.life0423.carddock.ui.theme.DockCardFrame
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.unit.dp
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.ui.DockIcons
import com.life0423.carddock.ui.PaperArt
import com.life0423.carddock.ui.PaperIllustrations
import com.life0423.carddock.ui.PaperPicture
import com.life0423.carddock.ui.theme.CardDockTheme
import com.life0423.carddock.ui.theme.DockColors
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/** 选择示范来源或打开已保存路线。目标应用在前台，用户可直接处理登录或接管操作。 */
class PageRouteActivity : ComponentActivity() {
    private var note by mutableStateOf("")
    private var navigationId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (application is CardDockApplication && bindWorkspace() == null) return
        navigationId = savedInstanceState?.getString(NAVIGATION_ID)
        note = savedInstanceState?.getString(NAVIGATION_NOTE).orEmpty()
        if (intent.action == RETURN) {
            navigationId = intent.getStringExtra(NAVIGATION_ID)
            finishWithRoute()
            return
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        @Suppress("DEPRECATION") // API 26–29 也需要随输入法收缩可滚动区域。
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        val route = intent.getStringExtra(ROUTE)?.let { Json.decodeFromString<PageRoute>(it) }
        val fixedSource = intent.getStringExtra(Intent.EXTRA_PACKAGE_NAME)
        val fixedLabel = intent.getStringExtra(Intent.EXTRA_TITLE) ?: fixedSource
        val handoff = intent.getBooleanExtra(TASK_HANDOFF, false)
        val tracking = handoff && !intent.hasExtra(COMPARE_FIELDS)
        setContent {
            CardDockTheme {
                Box(Modifier.fillMaxSize().background(DockColors.Background)) {
                    val state = rememberPageService(PageRouteService::class.java, PageRouteService.instance != null)
                    val available = state == AccessibilityServiceState.CONNECTED
                    val scrollPage = !available || route != null || fixedSource != null
                    Column(Modifier.safeDrawingPadding().padding(horizontal = 16.dp)
                        .then(if (scrollPage) Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp) else Modifier)) {
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 10.dp),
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
                            Text(
                                text = route?.appName ?: fixedLabel ?: if (available) "选择来源应用" else "页面导航",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = DockColors.Text,
                            )
                        }
                        if (note.isNotBlank()) Text(note, Modifier.padding(bottom = 10.dp), color = DockColors.Error, style = MaterialTheme.typography.bodySmall)
                        if (!available) {
                            val setup = fixedSource != null && route == null && !handoff
                            DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                    if (handoff) PaperIllustrations { PaperPicture(PaperArt.Map, Modifier.size(84.dp)) }
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Icon(DockIcons.Route, null, Modifier.size(24.dp), tint = DockColors.Accent)
                                        Text(when {
                                            state == AccessibilityServiceState.ENABLED_NOT_BOUND -> "等待页面导航连接"
                                            route != null -> "前往「${route.targetLabel}」"
                                            setup -> "让卡片直达常用页"
                                            else -> "开启页面导航"
                                        }, style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                                    }
                                    Text(
                                        text = when {
                                            state != AccessibilityServiceState.DISABLED -> navigationPrompt(state)
                                            route != null -> "在无障碍设置中开启「卡坞 · 页面导航」。返回后，卡坞会打开应用，按已保存的步骤前往并核对目标页。"
                                            handoff -> "在无障碍设置中开启「卡坞 · 页面导航」，再回来选择应用。带路时，卡坞会读取页面上可见的文字和控件。"
                                            setup -> "在无障碍设置中开启「卡坞 · 页面导航」。返回后会打开「$fixedLabel」，卡坞会读取页面上可见的文字和控件。"
                                            else -> "在无障碍设置中开启「卡坞 · 页面导航」，再返回选择应用。"
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = DockColors.Text,
                                    )
                                    if (setup) {
                                        HorizontalDivider(color = DockColors.Outline)
                                        Text("在工具条里点「选导航」，选择要打开的入口。到达后点「选目标」或「设为直达页」，核对成功后才会保存。",
                                            style = MaterialTheme.typography.bodyMedium, color = DockColors.Text)
                                    }
                                    if (tracking) {
                                        HorizontalDivider(color = DockColors.Outline)
                                        Text("从应用首页点「记录路线」，用「选下一步」指明入口。到达后选取要跟踪的内容，再点「复验路线」。",
                                            style = MaterialTheme.typography.bodyMedium, color = DockColors.Text)
                                    }
                                    if (setup || route != null || handoff) {
                                        Text("需要登录时请自己操作。你可以随时取消。",
                                            style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                                    }
                                    Button(
                                        onClick = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                        shape = RoundedCornerShape(12.dp),
                                    ) { Text("打开无障碍设置", fontWeight = FontWeight.SemiBold) }
                                }
                            }
                            TextButton(onClick = ::finish, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                                Text(if (setup) "暂不设置" else "返回卡坞")
                            }
                        } else if (route != null) {
                            DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(route.targetLabel, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = DockColors.Text)
                                    Button(
                                        onClick = { launchSource(route.packageName, route.appName, route) },
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                        shape = RoundedCornerShape(12.dp),
                                    ) { Text("打开并核对「${route.targetLabel}」", fontWeight = FontWeight.SemiBold) }
                                }
                            }
                        } else if (fixedSource != null) {
                            if (tracking) Text("从应用首页记录路线，选好对象和内容后再复验。", color = DockColors.Muted)
                            Button(onClick = { launchSource(fixedSource, fixedLabel ?: fixedSource, null) }) {
                                Text("打开应用并选择页面")
                            }
                        } else {
                            val apps = remember {
                                @Suppress("DEPRECATION")
                                packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                                    .filter { it.activityInfo.packageName != packageName }
                                    .distinctBy { it.activityInfo.packageName }
                                    .map { it to it.loadLabel(packageManager).toString() }.sortedBy { it.second }
                            }
                            var query by rememberSaveable { mutableStateOf("") }
                            val term = query.trim()
                            val matches = remember(apps, term) { apps.filter { it.second.contains(term, ignoreCase = true) } }
                            OutlinedTextField(
                                value = query,
                                onValueChange = { query = it },
                                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).semantics { contentDescription = "搜索应用名称" },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                placeholder = { Text("搜索应用名称", color = DockColors.Muted) },
                                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = DockColors.Muted) },
                                trailingIcon = if (query.isEmpty()) null else {
                                    { IconButton({ query = "" }) { Icon(Icons.Rounded.Close, "清空搜索", tint = DockColors.Muted) } }
                                },
                                colors = OutlinedTextFieldDefaults.colors(
                                    unfocusedBorderColor = DockColors.Outline,
                                    focusedBorderColor = DockColors.Text,
                                    unfocusedContainerColor = DockColors.Surface,
                                    focusedContainerColor = DockColors.Surface,
                                ),
                            )
                            if (term.isNotEmpty() && matches.isEmpty()) {
                                DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                                    Text("没有找到匹配的应用", Modifier.padding(16.dp), color = DockColors.Muted, style = MaterialTheme.typography.bodyMedium)
                                }
                            } else {
                                DockCardFrame(shape = RoundedCornerShape(16.dp), modifier = Modifier.weight(1f)) {
                                    LazyColumn(
                                        modifier = Modifier.fillMaxSize(),
                                        state = key(term) { rememberLazyListState() },
                                        contentPadding = PaddingValues(vertical = 4.dp),
                                    ) {
                                        itemsIndexed(matches, key = { _, it -> it.first.activityInfo.packageName }) { idx, (app, label) ->
                                            if (idx > 0) HorizontalDivider(Modifier.padding(start = 66.dp, end = 14.dp), thickness = 0.5.dp, color = DockColors.Outline)
                                            val icon = remember(app) { app.loadIcon(packageManager).toBitmap(120, 120).asImageBitmap() }
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable(role = Role.Button) { launchSource(app.activityInfo.packageName, label, null) }
                                                    .heightIn(min = 58.dp)
                                                    .padding(horizontal = 14.dp, vertical = 9.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            ) {
                                                Image(icon, null, Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)))
                                                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = DockColors.Text)
                                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = DockColors.Muted)
                                            }
                                        }
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // 导航中断或打开失败后，保留提示等待用户点重试。首次从授权页返回仍可继续。
        if (note.isNotBlank()) return
        val service = PageRouteService.instance
        val available = service != null
        if (navigationId != null && navigationId != service?.navigationOwner) {
            // 旧连接已丢失，不能拿新服务的结果冒充这次操作，也不应自动再打开一次应用。
            navigationId = null
            note = "本次导航已中断，请重新选择来源或重试。"
            return
        }
        if (navigationId != null && service?.navigationOwner == navigationId && (service?.verified != null || service?.taskEvidence != null || service?.comparisonResult != null)) {
            finishWithRoute()
        } else if (navigationId == null && available && intent.hasExtra(ROUTE)) {
            val route = Json.decodeFromString<PageRoute>(requireNotNull(intent.getStringExtra(ROUTE)))
            launchSource(route.packageName, route.appName, route)
        } else if (navigationId == null && available) {
            // 从卡片详情开始记录时，来源已经确定，无需用户再次选择应用。
            intent.getStringExtra(Intent.EXTRA_PACKAGE_NAME)?.let { source ->
                launchSource(source, intent.getStringExtra(Intent.EXTRA_TITLE) ?: source, null)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(NAVIGATION_ID, navigationId)
        outState.putString(NAVIGATION_NOTE, note)
        super.onSaveInstanceState(outState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == RETURN && intent.getStringExtra(NAVIGATION_ID) == navigationId) finishWithRoute()
    }

    private fun finishWithRoute() {
        val service = PageRouteService.instance?.takeIf { navigationId != null && it.navigationOwner == navigationId }
        service?.comparisonResult?.let { setResult(RESULT_OK, Intent().putExtra(COMPARE_RESULT, Json.encodeToString(it))) }
            ?: service?.taskEvidence?.let { setResult(RESULT_OK, Intent().putExtra(TASK_EVIDENCE, Json.encodeToString(it))) }
            ?: service?.verified?.let { setResult(RESULT_OK, Intent().putExtra(ROUTE, Json.encodeToString(it)).putExtra(FIELD_ID, service.selectedField)) }
        finish()
    }

    override fun onDestroy() {
        if (isFinishing) navigationId?.let { PageRouteService.instance?.endNavigation(it) }
        super.onDestroy()
    }

    private fun launchSource(source: String, label: String, route: PageRoute?) {
        val service = PageRouteService.instance ?: return
        note = ""
        val launch = packageManager.getLaunchIntentForPackage(source)
        if (launch == null) {
            note = "该应用目前无法打开。"
            return
        }
        try {
            startActivity(launch)
        } catch (_: ActivityNotFoundException) {
            note = "该应用目前无法打开。"
            return
        } catch (_: SecurityException) {
            note = "来源应用未允许打开此入口。"
            return
        }
        val owner = UUID.randomUUID().toString()
        navigationId = owner
        service.start(owner, source, label, route, intent.getBooleanExtra(PICK_FIELD, false),
            taskHandoff = intent.getBooleanExtra(TASK_HANDOFF, false), subject = intent.getStringExtra(TASK_SUBJECT),
            latestChapter = intent.getBooleanExtra(TASK_CHAPTER, false),
            compareFields = intent.getStringArrayListExtra(COMPARE_FIELDS).orEmpty())
    }

    companion object {
        internal const val COMPARE_FIELDS = "compare_requested_fields"
        internal const val COMPARE_RESULT = "compare_observed_fields"
        internal const val TASK_HANDOFF = "task_handoff"
        internal const val TASK_CHAPTER = "task_latest_chapter"
        internal const val TASK_SUBJECT = "task_subject"
        internal const val TASK_EVIDENCE = "task_evidence"
        internal const val NAVIGATION_ID = "page_navigation_session"
        private const val NAVIGATION_NOTE = "page_navigation_issue"
        internal const val ROUTE = "page_navigation_route"
        internal const val PICK_FIELD = "pick_page_field"
        internal const val FIELD_ID = "selected_page_field"
        internal const val RETURN = "com.life0423.carddock.PAGE_ROUTE_RETURN"
    }
}
