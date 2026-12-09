package com.life0423.carddock.phone

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent

/** 用户从我的页配置和恢复手机助手。 */
internal class PhoneSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MikaPhoneSettings(::finish) }
    }
}
