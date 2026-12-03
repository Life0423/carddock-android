package com.life0423.carddock

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.life0423.carddock.core.model.TemplateDefinition
import com.life0423.carddock.core.model.TemplateKind
import com.life0423.carddock.core.port.CompileResult
import java.text.Normalizer
import java.util.Locale

internal const val LAUNCHER_SOURCE = "android.launcher"

/** 每条记录是当前用户可启动的桌面组件。不同别名可以有不同图标或入口。 */
internal data class LocalApp(val label: String, val key: String) {
    val packageName get() = key.substringBefore('/')
    fun template(prompt: String) = TemplateDefinition("launch-$key", "打开$label",
        "使用手机上的「$label」桌面入口。", TemplateKind.PAGE, prompt,
        nativeRule("launch-$key", LAUNCHER_SOURCE, key, "entry" to "应用"))
}

internal fun Context.launchableApps(pkg: String? = null): List<LocalApp> {
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg)
    return packageManager.queryIntentActivities(intent, 0).filter { it.activityInfo.exported }.map {
        val info = it.activityInfo
        LocalApp(it.loadLabel(packageManager).toString(), ComponentName(info.packageName, info.name).flattenToShortString())
    }.distinctBy { it.key }.sortedWith(compareBy({ it.label }, { it.key }))
}

/** 更新后桌面组件可能改名，只有原包仍有唯一入口时才跟随。 */
internal fun List<LocalApp>.resolveSaved(key: String): LocalApp? =
    firstOrNull { it.key == key } ?: singleOrNull { it.packageName == key.substringBefore('/') }

internal fun appNameKey(value: String) = Normalizer.normalize(value, Normalizer.Form.NFKC)
    .lowercase(Locale.ROOT).filterNot(Char::isWhitespace)

internal fun List<LocalApp>.byAppName(name: String): List<LocalApp> {
    val key = appNameKey(name)
    if (key.isEmpty()) return emptyList()
    val exact = filter { appNameKey(it.label) == key }
    return exact.ifEmpty { filter { key in appNameKey(it.label) } }
}

internal val openPrefix = Regex("""^(?:请)?(?:帮我|给我|我想要?|麻烦)?(?:直接|立即|一下)?(?:打开|启动|进入)(?:一下)?""")
/** 只处理能与应用名称对应的启动请求，复合查询继续使用业务模板。 */
internal fun Context.compileLaunch(demand: String): CompileResult? {
    val prefix = openPrefix.find(demand) ?: return null
    val name = demand.removeRange(prefix.range).trim().trimEnd('。')
    if (name.isEmpty()) return null
    val matches = launchableApps().byAppName(name)
    return when (matches.size) {
        0 -> null
        1 -> CompileResult.Success(matches.single().template(demand))
        else -> CompileResult.Unsupported("有多个匹配的应用，请点「选择本机应用」核对入口。")
    }
}

/** 点击时重新查询系统桌面入口，返回可显示的失败原因。成功由目标应用接管前台。 */
internal fun Context.launchSavedApp(key: String): String? {
    val app = launchableApps(key.substringBefore('/')).resolveSaved(key)
        ?: return "应用识别失败：本机已找不到保存的应用入口。"
    val intent = Intent.makeMainActivity(ComponentName.unflattenFromString(app.key)!!).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return try {
        startActivity(intent)
        null
    } catch (_: ActivityNotFoundException) {
        "已识别「${app.label}」，启动失败，入口已变化。"
    } catch (_: SecurityException) {
        "已识别「${app.label}」，启动失败，系统限制了此入口。"
    }
}
