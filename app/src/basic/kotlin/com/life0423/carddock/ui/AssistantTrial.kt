package com.life0423.carddock.ui

import android.content.Context
import com.life0423.carddock.platform.routes.TaskPageEvidence
import androidx.compose.runtime.Composable
import com.life0423.carddock.ai.TaskUnderstanding

/** 基础包不包含手机助手。界面按 available 明示能力，手动带路可独立使用。 */
internal object AssistantTrial {
    const val available = false
    suspend fun start(context: Context, prefix: String, plan: TaskUnderstanding, source: TaskPageEvidence?,
                      linkTrial: (String) -> Unit): String = error("此版本不包含手机试查")
    @Composable fun status(id: String): AssistantTrialStatus? = null
    @Composable fun phases(): Map<String, String> = emptyMap()
    suspend fun verify(context: Context, id: String, plan: TaskUnderstanding): Unit = error("此版本不包含手机试查")
    suspend fun save(context: Context, id: String): String = error("此版本不包含手机试查")
}
