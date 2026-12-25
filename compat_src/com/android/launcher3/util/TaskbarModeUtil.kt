package com.android.launcher3.util

import androidx.annotation.VisibleForTesting
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.LauncherPrefs.Companion.TASKBAR_PINNING_IN_TOUCH_FIRST_MODE
import com.android.launcher3.dagger.LauncherAppComponent
import com.android.launcher3.dagger.LauncherAppSingleton
import com.android.launcher3.display.LauncherDisplayInfo
import javax.inject.Inject

/** Standalone [TaskbarModeUtil] without Quickstep DesktopVisibilityController dependency. */
@LauncherAppSingleton
class TaskbarModeUtil @Inject constructor(private val launcherPrefs: LauncherPrefs) {
    fun isTransient(info: LauncherDisplayInfo): Boolean =
        info.navigationMode == NavigationMode.NO_BUTTON && !isPinned(info)

    @VisibleForTesting
    fun isPinned(info: LauncherDisplayInfo): Boolean =
        info.showDesktopTaskbarForFreeformDisplay ||
            launcherPrefs.get(TASKBAR_PINNING_IN_TOUCH_FIRST_MODE)

    companion object {
        @JvmField val INSTANCE = DaggerSingletonObject(LauncherAppComponent::getTaskbarModeUtil)
    }
}
