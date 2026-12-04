package com.life0423.carddock.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.life0423.carddock.R
import com.life0423.carddock.core.model.TemplateCategory
import com.life0423.carddock.ui.theme.DockColors

/** 在统一底纹中绘制模板用途图标；卡片标题和摘要已提供可访问名称。 */
@Composable
internal fun TemplateCategoryIcon(category: TemplateCategory) {
    val resource = when (category) {
        TemplateCategory.PARCEL -> R.drawable.ic_catalog_parcel
        TemplateCategory.FOOD -> R.drawable.ic_task_meal
        TemplateCategory.BILL -> R.drawable.ic_task_receipt
        TemplateCategory.PRICE -> R.drawable.ic_catalog_price
        TemplateCategory.BOOK -> R.drawable.ic_catalog_book
        TemplateCategory.TRAVEL -> R.drawable.ic_catalog_travel
        TemplateCategory.FILE -> R.drawable.ic_catalog_file
        TemplateCategory.CALENDAR -> R.drawable.ic_catalog_calendar
        TemplateCategory.PAGE -> R.drawable.ic_catalog_page
    }
    Box(Modifier.size(40.dp).background(DockColors.Raised, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
        Icon(painterResource(resource), null, Modifier.size(24.dp), tint = DockColors.Mint)
    }
}
