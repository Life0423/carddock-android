// CardDock 修改了此 Mika 源文件。修改记录见本仓库的 Git 历史。
package com.wangzan101.mika.cap.web

import android.content.Context
import android.webkit.WebViewDatabase
import androidx.webkit.WebViewFeature
import com.wangzan101.mika.task.assistantProfile
import com.wangzan101.mika.task.DockRoutes
import java.io.File

/** 站点登记表的设置页操作;登记表是进程里那一份(App 给出,设置页和标签池共用)。 */
object WebSites {
    private val registries = mutableMapOf<File, SiteRegistry>()

    /** 手动浏览、站点设置和助手任务共用本身份的网页配置，旧版 WebView 不回退到公共 Cookie。 */
    fun profile(context: Context) = context.assistantProfile?.let { "assistant_$it" } ?: WebTab.PROFILE

    fun supported(profile: String): Boolean = profile == WebTab.PROFILE ||
        (profile != "assistant_${DockRoutes.Host.DETACHED}" &&
            WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE))

    /** 一个空间内并行任务读写同一份登记表，独立助手继续沿用原目录。 */
    fun registry(context: Context, profile: String = profile(context)): SiteRegistry {
        if (profile == WebTab.PROFILE) return WebOwner.of(context).webSites
        val dir = File(context.filesDir, "web-$profile")
        return synchronized(registries) { registries.getOrPut(dir) { SiteRegistry(dir) } }
    }

    /** 设置页用的退出操作:mika 网页配置的 Cookie 与网页存储。主线程调用。 */
    fun login(context: Context): WebLogin {
        val profile = profile(context)
        return WebLogin(WebTab.cookieManager(profile), WebTab.webStorage(profile), registry(context, profile))
    }

    /**
     * 设置页的「全部退出并清除网页数据」:没有开着的标签也要清缓存,所以临时开一个同配置的看不见的标签来清,用完即关。主线程调用。
     */
    fun logoutAll(context: Context) {
        val profile = profile(context)
        val tmp = WebTab(context.applicationContext, "clear", "settings", profile = profile)
        try {
            val database = if (profile == WebTab.PROFILE) WebViewDatabase.getInstance(context) else null
            login(context).logoutAll(listOf(tmp.view), database)
        } finally {
            tmp.destroy()
        }
    }
}
