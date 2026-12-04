package com.life0423.carddock.ui

import android.content.Context
import androidx.compose.runtime.Composable

internal object PhoneTools {
    const val available = false
    fun trial(context: Context) = Unit
    fun vision(context: Context) = Unit
    fun settings(context: Context) = Unit
    fun tasks(context: Context) = Unit
    @Composable fun Library(focusId: String? = null) = Unit
    @Composable fun PublishedTemplates(onCreated: (String) -> Unit) = Unit
}
