package com.life0423.carddock.ui

import android.content.pm.PackageManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.life0423.carddock.cainiaoSummaryTemplate
import com.life0423.carddock.core.session.CreationDraft
import com.life0423.carddock.platform.CAINIAO_PACKAGE
import com.life0423.carddock.platform.FANQIE_PACKAGE
import com.life0423.carddock.platform.LUNCH_SOURCE
import com.life0423.carddock.platform.MEITUAN_PACKAGE

/** 组件保存的是内置规则。导入或改写的规则即使沿用内置 ID，也必须按原草稿试运行。 */
internal val CreationDraft.canOfferLogisticsWidget: Boolean
    get() = template == cainiaoSummaryTemplate && editingCardId == null && sourceKey == null

/** 仅检查当前界面用到的适配来源。安装、登录、页面读取和结果核验是不同条件。 */
internal class TemplateReadiness(private val packages: PackageManager) {
    private val cainiao by lazy { check(CAINIAO_PACKAGE, "菜鸟") }
    private val books by lazy { check(FANQIE_PACKAGE, "番茄小说") }
    private val meituanLauncher by lazy { check(MEITUAN_PACKAGE, "美团") }
    // 手动查单和午餐都走桌面入口。按编号查单另走订单链接，包可见也不能保证链接能打开。
    private val meituanPackage by lazy { check(MEITUAN_PACKAGE, "美团", needsLauncher = false) }

    /** 用规则来源识别导入和编辑的模板，不按标题、提示词或文件中的任意包名查询。 */
    fun source(sourceId: String?, manualOrder: Boolean = false): Source? = when (sourceId) {
        CAINIAO_PACKAGE -> cainiao
        FANQIE_PACKAGE -> books
        LUNCH_SOURCE -> meituanLauncher
        MEITUAN_PACKAGE -> if (manualOrder) meituanLauncher else meituanPackage
        else -> null
    }

    data class Source(val caption: String, val instruction: String? = null) {
        val notice: String get() = instruction ?: "${caption}已安装，登录状态未核验"

        // 网关只返回文字。安装返回后只替换原来的安装提示，保留登录、验证和读页反馈。
        fun resolvesInstallRequest(message: String): Boolean = instruction == null && when (message) {
            "请先安装菜鸟，再试运行。", "请先安装番茄免费小说，再试运行。",
            "请先安装美团，再试运行午餐模板。", "请先安装并登录美团，再核验这笔订单。",
            "请先安装可打开的美团客户端。" -> true
            else -> false
        }
    }

    @Suppress("DEPRECATION")
    private fun check(packageName: String, name: String, needsLauncher: Boolean = true): Source = try {
        if (needsLauncher && packages.getLaunchIntentForPackage(packageName) != null) {
            Source(name)
        } else {
            val app = packages.getApplicationInfo(packageName, 0)
            when {
                !app.enabled -> Source("需启用$name", "请先在系统设置中启用$name。")
                needsLauncher -> Source("未找到${name}入口", "请确认能从桌面打开$name。")
                else -> Source(name)
            }
        }
    } catch (_: PackageManager.NameNotFoundException) {
        // 清单单独声明了菜鸟和美团。番茄仅通过桌面入口可见，查不到不等于未安装。
        if (packageName == FANQIE_PACKAGE) Source("未找到$name", "请确认已安装并能打开番茄免费小说。")
        else Source("需安装$name", "请先安装${name}，再试运行。")
    } catch (_: SecurityException) {
        Source("需确认$name", "请确认已安装并能打开$name。")
    }
}

/** 从安装或设置页返回时丢弃上一次查询；一屏多张同来源卡片共用结果。 */
@Composable
internal fun rememberTemplateReadiness(): TemplateReadiness? {
    val packages = LocalContext.current.packageManager
    var readiness by remember(packages) { mutableStateOf<TemplateReadiness?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { readiness = TemplateReadiness(packages) }
    return readiness
}
