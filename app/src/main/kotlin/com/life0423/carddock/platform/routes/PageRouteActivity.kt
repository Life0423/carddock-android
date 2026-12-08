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
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.life0423.carddock.ui.theme.CardDockTheme
import com.life0423.carddock.ui.theme.DockColors
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/** 选择示范来源或打开已保存路线。目标应用在前台，用户可直接处理登录或接管操作。 */
class PageRouteActivity : ComponentActivity() {
    private var available by mutableStateOf(false)
    private var note by mutableStateOf("")
    private var navigationId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        navigationId = savedInstanceState?.getString(NAVIGATION_ID)
        if (intent.action == RETURN) {
            navigationId = intent.getStringExtra(NAVIGATION_ID)
            finishWithRoute()
            return
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        @Suppress("DEPRECATION") // API 26–29 也需要随输入法收缩可滚动区域。
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        val route = intent.getStringExtra(ROUTE)?.let { Json.decodeFromString<PageRoute>(it) }
        setContent {
            CardDockTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding().padding(horizontal = 16.dp)) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(::finish) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回卡坞") }
                            Text(route?.appName ?: "选择来源应用", style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.SemiBold)
                        }
                        if (note.isNotBlank()) Text(note, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.error)
                        if (!available) {
                            Text("在无障碍设置中开启「卡坞 · 页面导航」，再返回选择应用。",
                                Modifier.padding(horizontal = 12.dp, vertical = 16.dp), style = MaterialTheme.typography.bodyLarge)
                            Button({ startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                                Modifier.fillMaxWidth().heightIn(min = 50.dp)) { Text("打开无障碍设置") }
                        } else if (route != null) {
                            Button({ launchSource(route.packageName, route.appName, route) },
                                Modifier.fillMaxWidth().heightIn(min = 50.dp)) { Text("打开并核对「${route.targetLabel}」") }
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
                            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(bottom = 8.dp)
                                .semantics { contentDescription = "搜索应用名称" }, singleLine = true,
                                shape = RoundedCornerShape(16.dp), placeholder = { Text("搜索应用名称") },
                                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                                trailingIcon = if (query.isEmpty()) null else {
                                    { IconButton({ query = "" }) { Icon(Icons.Rounded.Close, "清空搜索") } }
                                },
                                colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = DockColors.Outline,
                                    unfocusedContainerColor = DockColors.Background))
                            if (term.isNotEmpty() && matches.isEmpty()) Text("没有找到匹配的应用",
                                Modifier.padding(horizontal = 12.dp, vertical = 16.dp), color = DockColors.Muted)
                            LazyColumn(Modifier.weight(1f), state = key(term) { rememberLazyListState() },
                                contentPadding = PaddingValues(bottom = 16.dp)) {
                                items(matches, key = { it.first.activityInfo.packageName }) { (app, label) ->
                                    val icon = remember(app) { app.loadIcon(packageManager).toBitmap(120, 120).asImageBitmap() }
                                    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) {
                                        launchSource(app.activityInfo.packageName, label, null)
                                    }.heightIn(min = 64.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                        Image(icon, null, Modifier.size(40.dp))
                                        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null,
                                            Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        available = PageRouteService.instance != null
        val service = PageRouteService.instance
        if (navigationId != null && service?.navigationOwner == navigationId && service?.verified != null) {
            finishWithRoute()
        } else if (navigationId == null && available && intent.hasExtra(ROUTE)) {
            val route = Json.decodeFromString<PageRoute>(requireNotNull(intent.getStringExtra(ROUTE)))
            launchSource(route.packageName, route.appName, route)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(NAVIGATION_ID, navigationId)
        super.onSaveInstanceState(outState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == RETURN && intent.getStringExtra(NAVIGATION_ID) == navigationId) finishWithRoute()
    }

    private fun finishWithRoute() {
        val service = PageRouteService.instance?.takeIf { navigationId != null && it.navigationOwner == navigationId }
        service?.verified?.let { setResult(RESULT_OK, Intent().putExtra(ROUTE, Json.encodeToString(it)).putExtra(FIELD_ID, service.selectedField)) }
        finish()
    }

    override fun onDestroy() {
        if (isFinishing) navigationId?.let { PageRouteService.instance?.endNavigation(it) }
        super.onDestroy()
    }

    private fun launchSource(source: String, label: String, route: PageRoute?) {
        val service = PageRouteService.instance ?: return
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
        }
        val owner = UUID.randomUUID().toString()
        navigationId = owner
        service.start(owner, source, label, route, intent.getBooleanExtra(PICK_FIELD, false))
    }

    companion object {
        internal const val NAVIGATION_ID = "page_navigation_session"
        internal const val ROUTE = "page_navigation_route"
        internal const val PICK_FIELD = "pick_page_field"
        internal const val FIELD_ID = "selected_page_field"
        internal const val RETURN = "com.life0423.carddock.PAGE_ROUTE_RETURN"
    }
}
