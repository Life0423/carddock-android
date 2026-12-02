package com.life0423.carddock.platform.routes

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.life0423.carddock.core.model.PageRoute
import com.life0423.carddock.ui.theme.CardDockTheme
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
        val route = intent.getStringExtra(ROUTE)?.let { Json.decodeFromString<PageRoute>(it) }
        @Suppress("DEPRECATION")
        val apps = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .filter { it.activityInfo.packageName != packageName }
            .distinctBy { it.activityInfo.packageName }
            .map { it.activityInfo.packageName to it.loadLabel(packageManager).toString() }.sortedBy { it.second }
        setContent {
            CardDockTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding().padding(18.dp)) {
                        Text(route?.appName ?: "示范页面导航", style = MaterialTheme.typography.headlineSmall)
                        TextButton(::finish) { Text("返回卡坞") }
                        if (note.isNotBlank()) Text(note)
                        if (!available) {
                            Text("请启用「卡坞 · 页面导航」，返回后选择来源。")
                            Button({ startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) { Text("打开无障碍设置") }
                            if (route != null) OpenSourceButton(route.packageName, route)
                        } else if (route != null) {
                            Button({ launchSource(route.packageName, route.appName, route) }) { Text("打开并核对「${route.targetLabel}」") }
                        } else {
                            LazyColumn(contentPadding = PaddingValues(vertical = 4.dp)) {
                                items(apps, key = { it.first }) { (source, label) ->
                                    TextButton({ launchSource(source, label, null) }, Modifier.fillMaxWidth()) { Text(label) }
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
