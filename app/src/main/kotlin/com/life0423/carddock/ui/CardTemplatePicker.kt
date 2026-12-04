package com.life0423.carddock.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.life0423.carddock.core.session.PrototypeActions
import com.life0423.carddock.core.session.PrototypeState
import com.life0423.carddock.ui.theme.DockColors

/** 空间直接选模板。配置或离开选择器本身都不创建卡片，创建由最终按钮发起。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CardTemplatePicker(state: PrototypeState, actions: PrototypeActions, dismiss: () -> Unit,
    onCreated: (String) -> Unit, onUseOrder: () -> Unit, onTrial: () -> Unit, onCreatePage: () -> Unit,
    onDirections: () -> Unit, onCreateBoard: () -> Unit) {
    var more by remember { mutableStateOf(false) }
    fun leave(action: () -> Unit) { more = false; dismiss(); action() }
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = DockColors.Background) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.9f).padding(horizontal = 20.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SpaceHeading("选择模板", Modifier.weight(1f))
                Box {
                    WorkflowButton("其他方式", { more = true })
                    DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                        DropdownMenuItem({ Text("自定义任务卡") }, { leave { actions.openCreator(null) } },
                            Modifier.testTag("create_card"))
                        if (PhoneTools.available) DropdownMenuItem({ Text("新建试查") }, { leave(onTrial) })
                        DropdownMenuItem({ Text("保存页面") }, { leave(onCreatePage) }, Modifier.testTag("create_page"))
                        DropdownMenuItem({ Text("规划路线") }, { leave(onDirections) })
                        DropdownMenuItem({ Text("新建看板") }, { leave(onCreateBoard) }, Modifier.testTag("create_group"))
                    }
                }
            }
            LazyColumn(Modifier.testTag("card_template_picker"), contentPadding = PaddingValues(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (PhoneTools.available) item { PhoneTools.PublishedTemplates { id -> dismiss(); onCreated(id) } }
                catalogEntries(state.templates, state.cards, { template -> leave { actions.openSpaceTemplate(template) } },
                    { leave(onUseOrder) }, includeTools = false)
            }
        }
    }
}
