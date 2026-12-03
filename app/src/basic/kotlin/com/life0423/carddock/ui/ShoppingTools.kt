package com.life0423.carddock.ui

import androidx.compose.runtime.Composable
import com.life0423.carddock.core.model.TemplateDefinition

/** 基础版保留普通页面卡，专项选购入口仅随增强版提供。 */
@Composable
internal fun ShoppingTools() = Unit

/** 基础版目录没有专项选购规则。 */
@Composable
@Suppress("UNUSED_PARAMETER")
internal fun ShoppingRuleOptions(template: TemplateDefinition, enabled: Boolean, apply: (TemplateDefinition) -> Unit) = Unit
