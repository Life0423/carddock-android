package com.life0423.carddock.platform.embedding

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.window.WindowSdkExtensions
import androidx.window.embedding.EmbeddingAspectRatio
import androidx.window.embedding.RuleController
import androidx.window.embedding.SplitAttributes
import androidx.window.embedding.SplitController
import androidx.window.embedding.SplitPairFilter
import androidx.window.embedding.SplitPairRule
import androidx.window.embedding.SplitRule
import com.life0423.carddock.ui.theme.CardDockTheme
import com.life0423.carddock.ui.theme.DockCardFrame
import com.life0423.carddock.ui.theme.DockColors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal fun Context.supportsCardActivityEmbedding(): Boolean =
    Build.VERSION.SDK_INT >= 33 && WindowSdkExtensions.getInstance().extensionVersion >= 2 &&
        SplitController.getInstance(this).splitSupportStatus == SplitController.SplitSupportStatus.SPLIT_AVAILABLE

/** Hosts a system-managed activity container in CardDock's own task. Input goes to the source. */
class CardActivityHost : ComponentActivity() {
    private var rule: SplitPairRule? = null
    private var failure by mutableStateOf<String?>(null)
    private var verified = false

    @Suppress("DEPRECATION") // finishActivity(requestCode) lets us close a launch the system failed to embed.
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        val target = intent.getStringExtra(TARGET)?.let(ComponentName::unflattenFromString)
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val title = intent.getStringExtra(TITLE).orEmpty()
        failure = savedInstanceState?.getString("failure")
        verified = savedInstanceState?.getBoolean("verified") == true
        setContent {
            CardDockTheme {
                Box(Modifier.fillMaxSize().background(DockColors.Background)) {
                    Column(Modifier.safeDrawingPadding().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Surface(
                                onClick = ::finish,
                                modifier = Modifier.size(36.dp),
                                shape = CircleShape,
                                color = DockColors.Surface,
                                border = BorderStroke(0.6.dp, DockColors.Outline),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回卡坞", Modifier.size(18.dp), tint = DockColors.Text)
                                }
                            }
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = DockColors.Text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        failure?.let {
                            DockCardFrame(shape = RoundedCornerShape(16.dp)) {
                                Text(it, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = DockColors.Muted)
                            }
                        }
                    }
                }
            }
        }
        if (failure != null) return
        if (target == null || !supportsCardActivityEmbedding() || !canEmbedActivity(target) ||
            (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID && !isCardWidgetEditor(target, widgetId))) {
            failure = "当前设备或来源页面不支持在卡坞内打开。"
            return
        }
        val attrs = SplitAttributes.Builder()
            .setLayoutDirection(SplitAttributes.LayoutDirection.TOP_TO_BOTTOM)
            .setSplitType(SplitAttributes.SplitType.ratio(.20f)).build()
        val pair = SplitPairRule.Builder(setOf(SplitPairFilter(componentName, target, null)))
            .setTag("carddock-source-" + target.flattenToString())
            .setMinWidthDp(0).setMinHeightDp(0).setMinSmallestWidthDp(0)
            .setMaxAspectRatioInPortrait(EmbeddingAspectRatio.ALWAYS_ALLOW)
            .setMaxAspectRatioInLandscape(EmbeddingAspectRatio.ALWAYS_ALLOW)
            .setFinishSecondaryWithPrimary(SplitRule.FinishBehavior.ALWAYS)
            .setDefaultSplitAttributes(attrs).build()
        RuleController.getInstance(this).addRule(pair)
        rule = pair
        if (savedInstanceState == null) {
            val source = if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            } else Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            try {
                startActivityForResult(source.setComponent(target), SOURCE_REQUEST)
            } catch (_: ActivityNotFoundException) {
                failure = "来源页面已不可用。"
                return
            } catch (_: SecurityException) {
                failure = "来源应用未允许打开这个页面。"
                return
            }
        }
        lifecycleScope.launch {
            val visibleSplit = withTimeoutOrNull(8000L) {
                SplitController.getInstance(this@CardActivityHost).splitInfoList(this@CardActivityHost).first { splits ->
                    splits.any { this@CardActivityHost in it.primaryActivityStack && !it.secondaryActivityStack.isEmpty &&
                        it.splitAttributes.layoutDirection == SplitAttributes.LayoutDirection.TOP_TO_BOTTOM &&
                        it.splitAttributes.splitType != SplitAttributes.SplitType.SPLIT_TYPE_EXPAND }
                }
            }
            if (visibleSplit != null && failure == null) {
                verified = true
                setResult(Activity.RESULT_OK)
            } else if (failure == null && !isFinishing) {
                failure = "系统没有在卡坞内显示这个页面。"
                setResult(Activity.RESULT_CANCELED)
                finishActivity(SOURCE_REQUEST)
            }
        }
    }

    @Deprecated("Use the source request code to finish an unembedded launch")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == SOURCE_REQUEST && failure == null) {
            if (verified) finish() else failure = "来源页面已关闭。"
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("verified", verified)
        outState.putString("failure", failure)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        if (!isChangingConfigurations) rule?.let { RuleController.getInstance(this).removeRule(it) }
        super.onDestroy()
    }

    companion object {
        private const val TARGET = "component"
        private const val TITLE = "title"
        private const val SOURCE_REQUEST = 611

        fun openIntent(context: Context, component: ComponentName, title: String, widgetId: Int? = null): Intent =
            Intent(context, CardActivityHost::class.java).putExtra(TARGET, component.flattenToString())
                .putExtra(TITLE, title).apply { widgetId?.let { putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, it) } }
    }
}
