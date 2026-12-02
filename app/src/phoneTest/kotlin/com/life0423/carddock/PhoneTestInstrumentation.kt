package com.life0423.carddock

import android.app.Application
import android.app.Instrumentation
import android.content.Context
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowInstrumentation

@Implements(Instrumentation::class)
class PhoneTestInstrumentation : ShadowInstrumentation() {
    @Implementation
    protected fun callApplicationOnCreate(application: Application) {
        // A device package manager populates this before the runtime starts.
        if (application.applicationInfo.nativeLibraryDir == null) {
            application.applicationInfo.nativeLibraryDir =
                application.getDir("robolectric-native-libs", Context.MODE_PRIVATE).absolutePath
        }
        application.onCreate()
    }
}
