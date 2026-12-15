package com.life0423.carddock.ui

import android.content.pm.ApplicationInfo
import androidx.compose.ui.graphics.Color
import com.life0423.carddock.platform.CAINIAO_PACKAGE
import com.life0423.carddock.platform.FANQIE_PACKAGE
import com.life0423.carddock.platform.MEITUAN_PACKAGE

/** 图标没有可用彩色时，取纸艺本身的颜料。只用于背景和装饰，文字仍用明暗主题色。 */
internal val PaperArt.ink: Color
    get() = when (this) {
        PaperArt.Meal, PaperArt.Order, PaperArt.Files, PaperArt.Clip, PaperArt.Weather, PaperArt.Courier -> Color(0xFFF2AC42)
        PaperArt.Parcel, PaperArt.Wallet, PaperArt.Checklist, PaperArt.Deck -> Color(0xFFE68B48)
        PaperArt.Map, PaperArt.Camera, PaperArt.Calculator, PaperArt.Pickup, PaperArt.Widgets -> Color(0xFF71A5AC)
        PaperArt.Books, PaperArt.Sports, PaperArt.Notes, PaperArt.Chat -> Color(0xFF98AA69)
        PaperArt.Music, PaperArt.Calendar, PaperArt.Shopping, PaperArt.Tape -> Color(0xFFE47758)
        PaperArt.Game, PaperArt.Video -> Color(0xFF7774AE)
        PaperArt.Flight, PaperArt.Letter, PaperArt.Clock, PaperArt.Photos, PaperArt.Globe,
        PaperArt.Tools, PaperArt.Stamp, PaperArt.Portfolio, PaperArt.Train,
        PaperArt.Messenger, PaperArt.Apps -> Color(0xFF6087CF)
    }

// 具体用途先于平台名。例如“京东秒送”是餐食，“京东订单”是订单；不用“书”“吃”这类单字猜用途。
private val scenes = listOf(
    PaperArt.Sports to listOf("体育", "运动", "跑步", "球场", "健身", "打球"),
    PaperArt.Game to listOf("游戏", "金铲铲", "跑酷"),
    PaperArt.Map to listOf("出行", "地图", "导航", "车票", "地铁", "打车", "公交", "铁路"),
    PaperArt.Flight to listOf("航班", "机票", "航空"),
    PaperArt.Parcel to listOf("快递", "包裹", "取件", "菜鸟", "物流", "驿站"),
    PaperArt.Order to listOf("订单", "值得买吗"),
    PaperArt.Meal to listOf("吃什么", "吃饭", "饭点", "午饭", "晚饭", "早饭", "早餐", "午餐", "晚餐",
        "点餐", "外卖", "闪购", "秒送", "饿了么"),
    PaperArt.Wallet to listOf("支付", "钱包", "记账", "账单", "银行"),
    PaperArt.Shopping to listOf("购物", "比价", "商城"),
    PaperArt.Clock to listOf("时钟", "闹钟", "计时", "秒表", "番茄钟"),
    PaperArt.Calendar to listOf("日历", "日程", "课表"),
    PaperArt.Weather to listOf("天气", "气象"),
    PaperArt.Calculator to listOf("计算器"),
    PaperArt.Camera to listOf("相机", "拍照", "摄影"),
    PaperArt.Music to listOf("音乐", "播客", "听歌", "听书", "电台"),
    PaperArt.Video to listOf("视频", "电影", "追剧", "哔哩哔哩", "抖音", "快手", "剪映", "爱奇艺"),
    PaperArt.Letter to listOf("邮件", "邮箱", "消息", "通知", "短信"),
    PaperArt.Notes to listOf("笔记", "备忘录", "便签", "待办", "文档", "日记"),
    PaperArt.Books to listOf("读书", "阅读", "书架", "图书", "小说", "学习", "课程", "校园"),
    PaperArt.Photos to listOf("相册", "照片", "图库", "小红书", "朋友圈"),
    PaperArt.Files to listOf("文件", "网盘", "云盘"),
    PaperArt.Globe to listOf("浏览器", "网页"),
    PaperArt.Tools to listOf("系统设置", "工具箱"),
    PaperArt.Chat to listOf("聊天", "微信", "飞书", "钉钉", "社交"),
    PaperArt.Meal to listOf("美团"),
    PaperArt.Shopping to listOf("淘宝", "天猫", "京东", "拼多多"),
)

/** 中文使用场景短语，英文按完整名称匹配，避免把 Clockwork 当成时钟。 */
internal fun paperArtFor(title: String): PaperArt? {
    val label = title.trim()
    return when (label.lowercase()) {
        "clock", "alarm", "stopwatch" -> PaperArt.Clock
        "calendar", "google calendar" -> PaperArt.Calendar
        "files", "files by google", "drive", "google drive" -> PaperArt.Files
        "calculator" -> PaperArt.Calculator
        "camera", "pixel camera" -> PaperArt.Camera
        "photos", "google photos", "gallery", "rednote" -> PaperArt.Photos
        "music", "spotify", "youtube music", "podcasts" -> PaperArt.Music
        "youtube", "netflix", "bilibili", "tiktok" -> PaperArt.Video
        "qq", "wechat", "weixin", "whatsapp", "telegram", "discord", "messages", "contacts", "电话", "通讯录" -> PaperArt.Chat
        "gmail", "mail", "outlook", "email" -> PaperArt.Letter
        "play store", "google play store", "shopping" -> PaperArt.Shopping
        "notes", "notion", "keep notes", "google keep", "docs" -> PaperArt.Notes
        "keep" -> PaperArt.Sports
        "books", "kindle", "书" -> PaperArt.Books
        "maps", "google maps" -> PaperArt.Map
        "weather" -> PaperArt.Weather
        "chrome", "firefox", "browser", "edge", "safari" -> PaperArt.Globe
        "wallet", "alipay" -> PaperArt.Wallet
        "settings", "设置" -> PaperArt.Tools
        else -> scenes.firstOrNull { (_, terms) -> terms.any(label::contains) }?.first
    }
}

/** 当用户改名、应用改用其他语言或者没有声明类别时，仍可按已选来源识别。 */
private fun packageArt(source: String?): PaperArt? = when (source) {
    CAINIAO_PACKAGE -> PaperArt.Parcel
    MEITUAN_PACKAGE -> PaperArt.Meal
    FANQIE_PACKAGE, "com.chaoxing.mobile", "com.tencent.weread" -> PaperArt.Books
    "com.tencent.mm", "com.tencent.mobileqq" -> PaperArt.Chat
    "com.xingin.xhs" -> PaperArt.Photos
    "com.jingdong.app.mall", "com.taobao.taobao", "com.xunmeng.pinduoduo" -> PaperArt.Shopping
    "com.autonavi.minimap" -> PaperArt.Map
    "com.android.deskclock", "com.google.android.deskclock" -> PaperArt.Clock
    "com.android.calendar", "com.google.android.calendar" -> PaperArt.Calendar
    "com.android.documentsui", "com.google.android.documentsui" -> PaperArt.Files
    else -> null
}

/** 来源和图标只决定表现，不能用来断言页面已到达、快递已送达等业务状态。 */
internal fun sceneForCard(
    title: String,
    target: String? = null,
    packageName: String? = null,
    appName: String? = null,
    category: Int = ApplicationInfo.CATEGORY_UNDEFINED,
): PaperArt? {
    target?.let(::paperArtFor)?.let { return it }
    // 游戏名称常含场景词，如“模拟地铁”。已指定页面和用户给卡片另起的用途仍可覆盖。
    if (category == ApplicationInfo.CATEGORY_GAME && (appName == null || title == appName)) return PaperArt.Game
    return paperArtFor(title) ?: packageArt(packageName) ?: appName?.let(::paperArtFor) ?: when (category) {
        ApplicationInfo.CATEGORY_AUDIO -> PaperArt.Music
        ApplicationInfo.CATEGORY_VIDEO -> PaperArt.Video
        ApplicationInfo.CATEGORY_GAME -> PaperArt.Game
        ApplicationInfo.CATEGORY_IMAGE -> PaperArt.Photos
        ApplicationInfo.CATEGORY_MAPS -> PaperArt.Map
        ApplicationInfo.CATEGORY_SOCIAL -> PaperArt.Chat
        ApplicationInfo.CATEGORY_NEWS -> PaperArt.Books
        ApplicationInfo.CATEGORY_PRODUCTIVITY -> PaperArt.Notes
        else -> null
    }
}

/** 主题来自组名或一致的成员用途。混合组、未知成员使用收纳袋，重排不改变主题。 */
internal fun sceneForDeck(title: String, members: List<PaperArt?>): PaperArt {
    // 应用选择器用间隔号拼接默认组名。这类名称并没有指定其中一个应用为整个卡组的主题。
    val explicit = if (" · " in title) null else paperArtFor(title)
    return explicit ?: members.distinct().singleOrNull() ?: PaperArt.Portfolio
}

/** 无法判断用途时，在稳定的纸质底版上印原图标。同一应用重命名、重新添加都保留原来的版式。 */
internal fun stationeryFor(packageName: String): PaperArt = when (packageName.hashCode().mod(3)) {
    0 -> PaperArt.Stamp
    1 -> PaperArt.Clip
    else -> PaperArt.Tape
}
