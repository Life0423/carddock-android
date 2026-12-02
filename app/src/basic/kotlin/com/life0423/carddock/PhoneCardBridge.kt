package com.life0423.carddock

import android.content.Context
import com.life0423.carddock.core.port.PhoneCardSource

/** 基础版保留空间中已有的手机快照，未包含手机执行服务。 */
internal fun phoneCardSource(context: Context): PhoneCardSource? = null
internal fun openPhoneCardReceipt(context: Context, id: String) = Unit
