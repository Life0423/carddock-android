package com.life0423.carddock.ui

import android.app.Activity
import android.app.Application
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAppWidgetHost
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, shadows = [PickerHostShadow::class])
class AppWidgetPagePickerTest {
    @Before fun resetHost() {
        PickerHostShadow.allocations = 0
        PickerHostShadow.deleted.clear()
        PickerHostShadow.configure = null
    }

    private fun bindReaderWidget(activity: Activity, id: Int) {
        val reader = AppWidgetProviderInfo().apply {
            provider = ComponentName("example.reader", "example.reader.ShelfWidget")
            configure = ComponentName("example.reader", "example.reader.SelectBook")
        }
        shadowOf(AppWidgetManager.getInstance(activity)).addBoundWidget(id, reader)
    }

    @Test fun cancelSelectionReleasesAllocatedId() {
        val activity = Robolectric.buildActivity(AppWidgetPagePickerActivity::class.java).setup().get()
        val screen = shadowOf(activity)
        val select = screen.nextStartedActivityForResult
        assertEquals(AppWidgetManager.ACTION_APPWIDGET_PICK, select.intent.action)
        val owned = select.intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        screen.callOnActivityResult(select.requestCode, Activity.RESULT_CANCELED, null)
        assertTrue(activity.isFinishing)
        assertEquals(listOf(owned), PickerHostShadow.deleted)
        assertEquals(Activity.RESULT_CANCELED, screen.resultCode)
    }

    @Test fun removingTaskWhileWaitingForSystemPickerReleasesOwnedId() {
        val controller = Robolectric.buildActivity(AppWidgetPagePickerActivity::class.java).setup()
        val screen = shadowOf(controller.get())
        val owned = screen.nextStartedActivityForResult.intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        controller.get().finishAndRemoveTask()
        controller.pause().stop().destroy()
        assertEquals(listOf(owned), PickerHostShadow.deleted)
    }

    @Test fun wrongReturnedIdDoesNotReleaseOrDeliverSomebodyElsesWidget() {
        val activity = Robolectric.buildActivity(AppWidgetPagePickerActivity::class.java).setup().get()
        val screen = shadowOf(activity)
        val select = screen.nextStartedActivityForResult
        val owned = select.intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        bindReaderWidget(activity, owned)
        screen.callOnActivityResult(select.requestCode, Activity.RESULT_OK,
            Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, owned + 1))
        assertEquals(listOf(owned), PickerHostShadow.deleted)
        assertEquals(Activity.RESULT_CANCELED, screen.resultCode)
    }

    @Test fun restoringExistingCardRejectsDifferentProvider() {
        val expected = ComponentName("example.clock", "example.clock.ClockWidget")
        val intent = Intent(RuntimeEnvironment.getApplication(), AppWidgetPagePickerActivity::class.java)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, expected.flattenToString())
        val activity = Robolectric.buildActivity(AppWidgetPagePickerActivity::class.java, intent).setup().get()
        val screen = shadowOf(activity)
        val bind = screen.nextStartedActivityForResult
        assertEquals(AppWidgetManager.ACTION_APPWIDGET_BIND, bind.intent.action)
        val owned = bind.intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        bindReaderWidget(activity, owned)
        screen.callOnActivityResult(bind.requestCode, Activity.RESULT_OK, bind.intent)
        assertEquals(Activity.RESULT_CANCELED, screen.resultCode)
        assertEquals(listOf(owned), PickerHostShadow.deleted)
        assertNull(PickerHostShadow.configure)
    }

    @Test fun successWithoutAnActualBindingDoesNotCreateACard() {
        val activity = Robolectric.buildActivity(AppWidgetPagePickerActivity::class.java).setup().get()
        val screen = shadowOf(activity)
        val select = screen.nextStartedActivityForResult
        val owned = select.intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        screen.callOnActivityResult(select.requestCode, Activity.RESULT_OK, null)
        assertEquals(listOf(owned), PickerHostShadow.deleted)
        assertEquals(Activity.RESULT_CANCELED, screen.resultCode)
    }

    @Test fun requiredConfigurationCanBeCancelledAfterRotation() {
        val controller = Robolectric.buildActivity(AppWidgetPagePickerActivity::class.java).setup()
        val activity = controller.get()
        val screen = shadowOf(activity)
        val select = screen.nextStartedActivityForResult
        val owned = select.intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        bindReaderWidget(activity, owned)
        screen.callOnActivityResult(select.requestCode, Activity.RESULT_OK, select.intent)
        val config = requireNotNull(PickerHostShadow.configure)
        assertEquals(owned, config.first)
        assertFalse(activity.isFinishing)

        controller.recreate()
        val restored = shadowOf(controller.get())
        assertEquals(1, PickerHostShadow.allocations)
        assertTrue(PickerHostShadow.deleted.isEmpty())
        restored.callOnActivityResult(config.second, Activity.RESULT_CANCELED, null)
        assertEquals(listOf(owned), PickerHostShadow.deleted)
        assertEquals(Activity.RESULT_CANCELED, restored.resultCode)
    }

    @Test fun completedConfigurationTransfersExactlyTheBoundId() {
        val activity = Robolectric.buildActivity(AppWidgetPagePickerActivity::class.java).setup().get()
        val screen = shadowOf(activity)
        val select = screen.nextStartedActivityForResult
        val owned = select.intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        bindReaderWidget(activity, owned)
        screen.callOnActivityResult(select.requestCode, Activity.RESULT_OK, select.intent)
        val config = requireNotNull(PickerHostShadow.configure)
        screen.callOnActivityResult(config.second, Activity.RESULT_OK,
            Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, owned))
        assertEquals(Activity.RESULT_OK, screen.resultCode)
        assertEquals(owned, screen.resultIntent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0))
        assertTrue(PickerHostShadow.deleted.isEmpty())
    }

    @Test fun missingSystemPickerShowsFailureAndReleasesId() {
        val application = shadowOf(RuntimeEnvironment.getApplication())
        application.checkActivities(true)
        try {
            val activity = Robolectric.buildActivity(AppWidgetPagePickerActivity::class.java).setup().get()
            assertTrue(activity.isFinishing)
            assertEquals("当前无法添加这个应用组件", ShadowToast.getTextOfLatestToast())
            assertEquals(1, PickerHostShadow.deleted.size)
            assertNull(shadowOf(activity).resultIntent)
        } finally {
            application.checkActivities(false)
        }
    }
}

/** Robolectric 默认没有可观察的宿主删除或配置回调。绑定信息由它的 AppWidgetManager 提供。 */
@Implements(AppWidgetHost::class)
class PickerHostShadow : ShadowAppWidgetHost() {
    companion object {
        var allocations = 0
        val deleted = mutableListOf<Int>()
        var configure: Pair<Int, Int>? = null
    }

    @Implementation override fun allocateAppWidgetId(): Int = 40 + ++allocations
    @Implementation fun deleteAppWidgetId(id: Int) { deleted.add(id) }
    @Implementation fun startAppWidgetConfigureActivityForResult(
        activity: Activity, id: Int, flags: Int, request: Int, options: Bundle?,
    ) {
        configure = id to request
    }
}
