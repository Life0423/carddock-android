package com.life0423.carddock.ui

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** 在 Robolectric 的包管理器中登记空白测试 Activity，正式安装包无需包含测试宿主。 */
internal fun dockComposeRule() = createAndroidComposeRule<ComponentActivity>().also {
    val app = RuntimeEnvironment.getApplication()
    shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
}
