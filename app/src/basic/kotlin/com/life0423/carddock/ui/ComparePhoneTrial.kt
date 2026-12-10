package com.life0423.carddock.ui

import android.content.Context
import androidx.compose.runtime.Composable
import com.life0423.carddock.ai.ComparePlan
import com.life0423.carddock.ai.CompareMember

/** 基础版没有手机助手，不展示其入口；可在真实来源应用里手动选取所有共同字段。 */
internal object ComparePhoneTrial {
    const val available = false
    fun start(context: Context, plan: ComparePlan, member: CompareMember, pkg: String, appName: String): String = error("此版本不包含手机助手")
    @Composable fun progress(id: String) = CompareTrialProgress(false, false, "此版本不包含手机助手")
    fun receipt(context: Context, id: String) {}

    suspend fun stop(context: Context, id: String) {}
    suspend fun finish(context: Context, id: String, plan: ComparePlan, member: CompareMember): List<CompareReading> = emptyList()
    suspend fun discard(context: Context, id: String) {}
}
