package com.life0423.carddock.core.port

import com.life0423.carddock.core.model.TemplateDefinition

/** Success 只是候选模板，控制器在引擎试运行通过之前不会把它存成卡片。 */
sealed interface CompileResult {
    data class Success(val template: TemplateDefinition) : CompileResult
    data class Unsupported(val message: String) : CompileResult
    data object NeedsModel : CompileResult
}

/** 仅忽略句尾标点和空白，数字、筛选条件和正文都必须一致。 */
fun String.trimTaskPrompt(): String = trim().trimEnd('。', '！', '!', '?', '？', '.').trimEnd()

/**
 * A successful compilation is still a candidate: it must pass a real engine trial before saving.
 * 实现不得执行设备读取。空白或无法分流时返回 Unsupported，不要抛给界面。
 */
interface RuleCompiler {
    /** 只在本机匹配，找不到时可以请求本次发送授权。 */
    suspend fun compile(prompt: String): CompileResult
    suspend fun compileWithModel(prompt: String): CompileResult = compile(prompt)
}
