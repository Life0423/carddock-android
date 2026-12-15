package com.life0423.carddock.ui

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.life0423.carddock.core.model.CardRecord
import com.life0423.carddock.core.model.CompareGroup
import com.life0423.carddock.platform.routes.adjacentAppIntent
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors
import com.life0423.carddock.ui.theme.DockDialog
import kotlinx.coroutines.flow.first

/** 仅对未设直达的普通应用入口请求并排。其他卡一律沿用自己的打开方式。 */
internal fun CardRecord.adjacentTarget(): ComponentName? {
    val source = page ?: return null
    if (Build.VERSION.SDK_INT < 32 || source.route != null || source.widget != null ||
        source.url != null || rule != null || phoneRoute) return null
    return (source.controlActivity ?: source.embeddedActivity)?.let(ComponentName::unflattenFromString)
}

/** 系统决定是否分屏。请求成功不等于目标已显示，不向卡册或核验记录写入成功。 */
internal fun Context.openAlongside(target: ComponentName) {
    try {
        startActivity(adjacentAppIntent(target))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, "未找到来源应用，请检查安装状态", Toast.LENGTH_SHORT).show()
    } catch (_: SecurityException) {
        Toast.makeText(this, "来源应用未允许打开此入口", Toast.LENGTH_SHORT).show()
    }
}

/** 列表和消息只读本机进度，金额和商品地址不写入对话。 */
@Composable
internal fun groupSubtitle(group: CompareGroup, cards: Map<String, CardRecord>, book: PriceBook?, prefix: String = "卡组 · "): String {
    val members = group.memberCardIds.mapNotNull(cards::get)
    if (members.size != group.memberCardIds.size) return "卡组成员缺失"
    val notes = remember(book, group, book?.revision) { book?.read(group.id).orEmpty().filterKeys { it in group.memberCardIds } }
    if (notes.isNotEmpty()) {
        val count = remember(notes, members) { notes.confirmedFor(members).size }
        val pending = notes.size - count
        return "比价 · 已记 $count/${members.size}" + if (pending > 0) " · $pending 笔待确认" else ""
    }
    val names = members.map { it.spaceTitle }
    return if (group.name == names.joinToString(" · ")) "${members.size} 张卡片"
        else prefix + names.joinToString("、")
}

/** 首页只显示本机手记的进度和最近记录时间。点按时优先选中还没填写的第一家。 */
@Composable
internal fun PriceRoundLink(group: CompareGroup, members: List<CardRecord>, book: PriceBook, resume: (Int) -> Unit) {
    val notes = remember(book, group, book.revision) { book.read(group.id).filterKeys { it in group.memberCardIds } }
    if (notes.isEmpty()) return
    val confirmed = remember(notes, members) { notes.confirmedFor(members) }
    val pending = notes.size - confirmed.size
    val time = remember(notes) { formatShortTimestamp(notes.values.maxOf { it.recordedAt }) }
    val next = group.memberCardIds.indexOfFirst { it !in confirmed }
    val action = if (next < 0) "查看比价" else "继续比价"
    Surface(
        onClick = { resume(next.coerceAtLeast(0)) },
        modifier = Modifier.padding(bottom = 11.dp, end = 8.dp).fillMaxWidth().testTag("resume_prices_${group.id}"),
        shape = RoundedCornerShape(14.dp), color = DockColors.Surface.copy(alpha = .9f),
    ) {
        Row(Modifier.heightIn(min = 48.dp).padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("已记 ${confirmed.size}/${group.memberCardIds.size}", color = DockColors.Text,
                    style = MaterialTheme.typography.labelLarge)
                Text(if (pending > 0) "$pending 笔待确认" else time,
                    color = DockColors.Muted, style = MaterialTheme.typography.labelSmall)
            }
            Text(action, style = MaterialTheme.typography.labelLarge, color = DockColors.Accent)
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = DockColors.Accent)
        }
    }
}

/** 普通卡组可手动记价或继续用助手制定方案。打开来源沿用卡片的窗口和直达路线。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun GroupComparisonTools(
    group: CompareGroup,
    members: List<CardRecord>,
    book: PriceBook,
    focused: Int,
    compact: Boolean,
    expanded: Boolean,
    revealInitially: Boolean,
    togglePrices: () -> Unit,
    record: (String, ComponentName) -> Unit,
    openMember: (CardRecord) -> Unit,
    onPlan: () -> Unit,
) {
    var notes by remember(group.id, group.memberCardIds) {
        mutableStateOf(book.read(group.id).filterKeys { it in group.memberCardIds })
    }
    var editing by rememberSaveable(group.id) { mutableStateOf<String?>(null) }
    var clearing by rememberSaveable(group.id) { mutableStateOf(false) }
    val confirmed = remember(notes, members) { notes.confirmedFor(members) }
    val current = members[focused]
    val target = rememberWindowTarget(current)
    val album = LocalAlbum.current
    // 个人命名不用于猜测购物意图。只对用户选择的场景和包含多个购物应用的组突出比价。
    val shopping = album?.pick(Starter.Meal)?.target == group.id || album?.pick(Starter.Shopping)?.target == group.id ||
        remember(members) {
            val shops = (Starter.Meal.packages + Starter.Shopping.packages).toSet()
            members.mapNotNull { card ->
                val page = card.page
                page?.route?.packageName ?: (page?.controlActivity ?: page?.embeddedActivity)?.substringBefore('/')
            }.distinct().count { it in shops } >= 2
        }
    fun save(updated: Map<String, PriceNote>) {
        book.save(group.id, updated)
        notes = updated
    }
    val direct = if (target != null && !shopping && !expanded) {
        { record(current.id, target) }
    } else null
    var reveal by rememberSaveable(group.id) { mutableStateOf(revealInitially) }
    if (!compact || !expanded) GroupActions(expanded, current.page?.route != null, direct, onPrices = {
        reveal = !expanded
        togglePrices()
    }, onPlan = onPlan)
    AnimatedVisibility(visible = expanded) {
        // 主动展开或从首页继续比价才滚动。点成员图标进入时，仍优先展示该成员。
        // 分屏时整张表可能高于视口。续填直接定位这一行，保存后不自动跳到下一行。
        val rowId = remember { current.id.takeIf { revealInitially && it !in confirmed } }
        val destination = remember { BringIntoViewRequester() }
        val scrollTarget = Modifier.bringIntoViewRequester(destination)
        LaunchedEffect(transition.currentState) {
            if (reveal && transition.currentState == EnterExitState.Visible) {
                reveal = false
                destination.bringIntoView()
            }
        }
        DockCardFrame(modifier = if (rowId == null) scrollTarget else Modifier, shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.fillMaxWidth().padding(vertical = if (compact) 2.dp else 8.dp)) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 5.dp).heightIn(min = 46.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("到手价  ·  ${confirmed.size}/${members.size}", Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium, color = DockColors.Text,
                        fontWeight = FontWeight.SemiBold)
                    if (notes.isNotEmpty()) {
                        TextButton({ clearing = true }, Modifier.testTag("price_reset")) { Text("新一轮") }
                    }
                }
                if (!compact) Text("同款同规格，记下含配送费的实付价。仅保存在本机。",
                    Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                    style = MaterialTheme.typography.bodySmall, color = DockColors.Muted)
                val summary = remember(confirmed) { PriceSummary(confirmed) }
                members.forEach { card ->
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), .5.dp, DockColors.Outline)
                    PriceRow(card, confirmed[card.id], summary.difference(card.id),
                        pending = card.id in notes && card.id !in confirmed,
                        alongside = compact && card.adjacentTarget() != null,
                        modifier = if (card.id == rowId) scrollTarget else Modifier,
                        open = { openMember(card) }, edit = { editing = card.id })
                }
            }
        }
    }
    members.firstOrNull { it.id == editing }?.let { card ->
        PriceEditor(DeckEntry(card.id, card.spaceTitle, card), notes[card.id],
            pending = card.id in notes && card.id !in confirmed, onCancel = { editing = null }) { cents ->
            save(if (cents == null) notes - card.id else notes +
                (card.id to PriceNote(cents, System.currentTimeMillis(), card.priceDestination())))
            editing = null
        }
    }
    if (clearing) DockDialog(
        onDismissRequest = { clearing = false },
        title = "开始新一轮比价？",
        message = "将清空这个卡组的 ${notes.size} 笔价格，卡片和直达设置会保留。",
        confirmText = "清空价格", confirmTag = "price_reset_confirm", confirmDestructive = true,
        dismissText = "保留记录", onConfirm = { save(emptyMap()); clearing = false },
    )
}

/** 工具、消息和校园卡组首先提供当前卡的直达设置，保留同样的两种对比方式。 */
@Composable
private fun GroupActions(
    expanded: Boolean,
    hasRoute: Boolean,
    onRecord: (() -> Unit)?,
    onPrices: () -> Unit,
    onPlan: () -> Unit,
) {
    val shape = RoundedCornerShape(15.dp)
    val inset = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FilledTonalButton(
            onClick = onRecord ?: onPrices,
            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                .testTag(if (onRecord != null) "group_destination" else "group_prices"),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = if (expanded) DockColors.Text else DockColors.AccentSoft,
                contentColor = if (expanded) DockColors.Background else DockColors.Accent,
            ),
            contentPadding = inset, shape = shape,
        ) {
            Icon(if (onRecord != null) DockIcons.Route else DockIcons.Storefront, null, Modifier.size(19.dp))
            Spacer(Modifier.width(7.dp))
            Text(when {
                onRecord != null -> if (hasRoute) "更改直达" else "设置直达"
                expanded -> "收起比价"
                else -> "随手比价"
            })
        }
        Box(Modifier.weight(1f)) {
            OutlinedButton(
                onClick = { if (onRecord == null) onPlan() else menu = true },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .testTag(if (onRecord != null) "group_compare_options" else "group_compare_goal"),
                border = BorderStroke(.8.dp, DockColors.OutlineStrong),
                shape = shape, contentPadding = inset,
            ) {
                Icon(if (onRecord != null) DockIcons.SplitScreen else DockIcons.Conversation, null, Modifier.size(19.dp))
                Spacer(Modifier.width(7.dp))
                Text(if (onRecord != null) "对比工具" else "助手对比")
            }
            if (onRecord != null) DropdownMenu(expanded = menu, onDismissRequest = { menu = false },
                shape = shape, containerColor = DockColors.Surface) {
                DropdownMenuItem(text = { Text("随手比价") }, leadingIcon = { Icon(DockIcons.Storefront, null) },
                    modifier = Modifier.testTag("group_prices"), onClick = { menu = false; onPrices() })
                DropdownMenuItem(text = { Text("助手对比") }, leadingIcon = { Icon(DockIcons.Conversation, null) },
                    modifier = Modifier.testTag("group_compare_goal"), onClick = { menu = false; onPlan() })
            }
        }
    }
}

/** 左侧打开卡片，右侧只编辑当前成员的价格。每笔时间独立显示，避免把旧记录当作实时报价。 */
@Composable
private fun PriceRow(
    card: CardRecord, note: PriceNote?, difference: PriceDifference?,
    pending: Boolean, alongside: Boolean,
    modifier: Modifier, open: () -> Unit, edit: () -> Unit,
) {
    val action = if (alongside) "并排打开" else "打开卡片"
    @Composable fun Source(modifier: Modifier) {
        Row(
            modifier.heightIn(min = 64.dp).testTag("price_open_${card.id}")
                .clickable(role = Role.Button, onClickLabel = action, onClick = open)
                .padding(start = 14.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CardSourceIcon(card, 34.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(card.spaceTitle, style = MaterialTheme.typography.titleSmall, color = DockColors.Text,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(note?.let { formatShortTimestamp(it.recordedAt) } ?: action,
                    style = MaterialTheme.typography.labelSmall, color = DockColors.Muted)
            }
            Icon(if (alongside) DockIcons.SplitScreen else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                null, Modifier.size(17.dp), tint = DockColors.Muted)
        }
    }
    val amount = note?.let { "¥${priceInYuan(it.cents)}" } ?: if (pending) "待确认" else "记价格"
    val amountStyle = if (note == null) MaterialTheme.typography.labelLarge
        else MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
    val differenceStyle = MaterialTheme.typography.labelMedium
    @Composable fun Amount(modifier: Modifier) {
        Column(
            modifier.heightIn(min = 56.dp).testTag("price_${card.id}")
                .clickable(role = Role.Button, onClickLabel = "编辑${card.spaceTitle}到手价", onClick = edit)
                .padding(start = 10.dp, end = 16.dp, top = 9.dp, bottom = 9.dp),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.End,
        ) {
            Text(amount, color = if (note == null) DockColors.Accent else DockColors.Text, style = amountStyle)
            if (difference != null) Text(difference.label, style = differenceStyle,
                color = if (difference.extraCents == 0) DockColors.Success else DockColors.Muted)
        }
    }
    BoxWithConstraints(modifier.fillMaxWidth().animateContentSize()) {
        val measure = rememberTextMeasurer()
        val available = maxWidth - 136.dp
        val needed = maxOf(measure.measure(amount, amountStyle).size.width,
            difference?.let { measure.measure(it.label, differenceStyle).size.width } ?: 0)
        if (needed > with(LocalDensity.current) { (available - 26.dp).roundToPx() }) {
            Column {
                Source(Modifier.fillMaxWidth())
                Amount(Modifier.fillMaxWidth())
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Source(Modifier.weight(1f))
                Amount(Modifier.widthIn(min = minOf(100.dp, available), max = available))
            }
        }
    }
}

/** 示例只做本次心算练习。复用真实输入和比较逻辑，不生成商家报价、卡片或使用记录。 */
@Composable
internal fun PracticePrices() {
    // 只保留本次示例的分值，页面重建可恢复，离开示例不写入卡组。
    var amounts by rememberSaveable { mutableStateOf(emptyMap<String, Int>()) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val notes = remember(amounts) { amounts.mapValues { PriceNote(it.value, 0L) } }
    val comparison = remember(notes) { PriceSummary(notes) }
    fun amount(entry: DeckEntry) = amounts[entry.id]?.let { "¥${priceInYuan(it)}" } ?: "＋ 记价格"
    val amountStyle = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
    val differenceStyle = MaterialTheme.typography.labelSmall
    @Composable fun Price(entry: DeckEntry, modifier: Modifier, showName: Boolean) {
        val difference = comparison.difference(entry.id)
        val best = difference?.extraCents == 0
        Surface(
            onClick = { editing = entry.id },
            modifier = modifier.testTag("try_price_${entry.id}").semantics { contentDescription = "试记${entry.title}到手价" },
            shape = RoundedCornerShape(14.dp),
            color = if (best) DockColors.SuccessSoft else DockColors.Surface,
            border = BorderStroke(.6.dp, if (best) DockColors.Success else DockColors.Outline),
        ) {
            Row(Modifier.fillMaxWidth().heightIn(min = if (difference == null) 48.dp else 62.dp)
                .padding(horizontal = if (showName) 12.dp else 0.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                if (showName) Text(entry.title, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                Column(horizontalAlignment = if (showName) Alignment.End else Alignment.CenterHorizontally) {
                    Text(amount(entry), color = if (entry.id in amounts) DockColors.Text else DockColors.Accent, style = amountStyle)
                    difference?.let { Text(it.label, style = differenceStyle, color = if (best) DockColors.Success else DockColors.Muted) }
                }
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().animateContentSize()) {
        val measure = rememberTextMeasurer()
        val cell = with(LocalDensity.current) { (maxWidth / lunchExample.size - 10.dp).roundToPx() }
        // 只在一行放不下完整金额时改用列表。任何时候都不从小数点截断。
        val list = lunchExample.any { entry ->
            measure.measure(amount(entry), amountStyle).size.width > cell ||
                comparison.difference(entry.id)?.let { measure.measure(it.label, differenceStyle).size.width > cell } == true
        }
        if (list) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            lunchExample.forEach { Price(it, Modifier.fillMaxWidth(), true) }
        } else Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            lunchExample.forEach { Price(it, Modifier.weight(1f), false) }
        }
    }
    lunchExample.firstOrNull { it.id == editing }?.let { entry ->
        PriceEditor(entry, notes[entry.id], onCancel = { editing = null }) { cents ->
            amounts = if (cents == null) amounts - entry.id else amounts + (entry.id to cents)
            editing = null
        }
    }
}

/** 改价时选中旧金额。键盘完成键只能提交合法的新金额，清除记录必须另按移除。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PriceEditor(entry: DeckEntry, note: PriceNote?, pending: Boolean = false, onCancel: () -> Unit, onSave: (Int?) -> Unit) {
    val focus = remember { FocusRequester() }
    var input by rememberSaveable(entry.id, stateSaver = TextFieldValue.Saver) {
        val initial = note?.let { priceInYuan(it.cents) }.orEmpty()
        mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length)))
    }
    val cents = parsePriceCents(input.text)
    val removing = note != null && input.text.isEmpty()
    val invalid = input.text.isNotEmpty() && cents == null
    ModalBottomSheet(
        onDismissRequest = onCancel,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = DockColors.Surface, contentColor = DockColors.Text,
    ) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (entry.card == null) DeckIcon(entry, 36.dp) else CardSourceIcon(entry.card, 36.dp)
                Text(if (entry.card == null) "${entry.title} · 练习" else entry.title,
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            OutlinedTextField(
                value = input, onValueChange = { input = it },
                modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("price_input"),
                label = { Text("到手价（元）") }, prefix = { Text("¥") }, placeholder = { Text("0.00") },
                textStyle = MaterialTheme.typography.headlineSmall.copy(color = DockColors.Text),
                singleLine = true, isError = invalid, shape = RoundedCornerShape(15.dp),
                supportingText = {
                    Text(when {
                        invalid -> "请输入非负金额，整数最多 7 位，小数最多 2 位"
                        removing -> "移除后，这张卡不再参与本轮比价"
                        pending -> "上次的价格可能来自其他页面。核对后再参与比价。"
                        else -> "填写优惠后含配送费的金额"
                    })
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (cents != null) onSave(cents) }),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onCancel, Modifier.weight(1f).heightIn(min = 48.dp).testTag("price_cancel"),
                    shape = RoundedCornerShape(14.dp)) { Text("取消") }
                Button(onClick = { onSave(cents) }, enabled = cents != null || removing,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("price_save"),
                    shape = RoundedCornerShape(14.dp),
                    colors = if (removing) ButtonDefaults.buttonColors(containerColor = DockColors.Error)
                        else ButtonDefaults.buttonColors(),
                ) { Text(when {
                    removing -> "移除这笔"
                    pending -> "确认价格"
                    note != null -> "更新价格"
                    else -> "记下价格"
                }) }
            }
        }
        val window = LocalWindowInfo.current
        val keyboard = LocalSoftwareKeyboardController.current
        LaunchedEffect(entry.id) {
            // 从另一侧应用点回卡坞时，弹层可能比窗口焦点先到达，此时直接唤起键盘会被系统忽略。
            snapshotFlow { window.isWindowFocused }.first { it }
            focus.requestFocus()
            keyboard?.show()
        }
    }
}
