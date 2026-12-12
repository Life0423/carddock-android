package com.life0423.carddock.ui

import android.content.Context
import androidx.compose.runtime.Composable

/** 基础包沿用原有建卡和模板入口。 */
internal object PhoneTools {
    const val available = false
    fun trial(context: Context) = Unit
    fun settings(context: Context) = Unit
    fun receipt(context: Context, id: String) = Unit
    @Composable fun readyLabel(): String? = null
    @Composable fun Library(query: String) = Unit
    @Composable fun Picker(dismiss: () -> Unit, onCreated: (String) -> Unit) = Unit
}
