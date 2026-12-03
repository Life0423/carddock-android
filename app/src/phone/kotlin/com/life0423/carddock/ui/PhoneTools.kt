package com.life0423.carddock.ui

import android.content.Context
import androidx.compose.runtime.Composable
import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.life0423.carddock.phone.PhoneSettingsActivity

internal val DockButtonShape = RoundedCornerShape(12.dp)

internal object PhoneTools {
    const val available = true
    fun trial(context: Context) = context.openRoutes()
    fun tasks(context: Context) = context.openFreeTask()
    fun vision(context: Context) = context.startActivity(Intent(context, VisionSettingsActivity::class.java))
    fun settings(context: Context) = context.startActivity(Intent(context, PhoneSettingsActivity::class.java))

    @Composable fun Library() {
        val context = LocalContext.current
        val rows = rememberedRoutes().filter { !it.isCard }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("个人路线", style = MaterialTheme.typography.titleMedium)
                TextButton({ trial(context) }) { Text("新建试查") }
            }
            ShoppingTools()
            for (row in rows) key(row.id) { RouteTicket(row, enabled = true, library = true) }
        }
    }
}
