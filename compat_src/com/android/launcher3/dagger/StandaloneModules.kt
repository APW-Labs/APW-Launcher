package com.android.launcher3.dagger

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.view.Display
import com.android.launcher3.AbstractFloatingViewHelper
import com.android.launcher3.DeviceProfile
import com.android.launcher3.Launcher
import com.android.launcher3.automation.AutomationNoOpRepository
import com.android.launcher3.automation.AutomationRepository
import com.android.launcher3.display.DisplayController
import com.android.launcher3.display.DisplayControllerImpl
import com.android.launcher3.dragndrop.SystemDragController
import com.android.launcher3.dragndrop.SystemDragControllerStub
import com.android.launcher3.homescreenfiles.HomeScreenFilesNoOpProvider
import com.android.launcher3.homescreenfiles.HomeScreenFilesProvider
import com.android.launcher3.popup.PopupDataMapper
import com.android.launcher3.popup.PopupDataRepository.Companion.ICON_POPUP_DATA_MAPPER
import com.android.launcher3.qsb.QsbAppWidgetHost
import com.android.launcher3.qsb.SearchRoleApi
import com.android.launcher3.qsb.SearchRoleApiImpl
import com.android.launcher3.secondarydisplay.SecondaryDisplayDelegate
import com.android.launcher3.util.BaseDefaultsValueProvider
import com.android.launcher3.util.BlurBackgroundHelper
import com.android.launcher3.util.ContextTracker
import com.android.launcher3.util.DefaultsValueProvider
import com.android.launcher3.util.ListenableRef
import com.android.launcher3.util.MutableListenableRef
import com.android.launcher3.util.WindowBlurStateConstants
import com.android.launcher3.util.window.RefreshRateTracker
import com.android.launcher3.views.ActivityContext
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.multibindings.ElementsIntoSet
import javax.inject.Named

@Module
object ActivityContextModule {
    @Provides
    @ActivityContextSingleton
    fun provideBackgroundBlurHelper(): BlurBackgroundHelper = BlurBackgroundHelper()

    @Provides
    @ActivityContextSingleton
    fun provideSecondaryDisplayDelegate(): SecondaryDisplayDelegate = SecondaryDisplayDelegate()

    @JvmStatic
    @Provides
    @ActivityContextSingleton
    @DisplayId
    fun provideDisplayId(activityContext: ActivityContext): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            activityContext.asContext().display?.displayId ?: Display.DEFAULT_DISPLAY
        } else {
            Display.DEFAULT_DISPLAY
        }

    @Provides
    fun provideDeviceProfile(context: ActivityContext): DeviceProfile = context.deviceProfile
}

@Module
abstract class AppModule {
    @Binds
    abstract fun bindBaseDefaultsValueProvider(
        impl: BaseDefaultsValueProvider
    ): DefaultsValueProvider
}

@Module abstract class ProductionAppModule

@Module abstract class AppActivityContextModule

@Module abstract class WindowManagerProxyModule

@Module abstract class ApiWrapperModule

@Module abstract class PluginManagerWrapperModule

@Module
abstract class PerDisplayModule {
    @Binds abstract fun bindDisplayController(impl: DisplayControllerImpl): DisplayController
}

@Module(includes = [NoOpLoggerModule::class]) abstract class StatsLoggerModule

@Module abstract class DesktopModule

@Module abstract class TaskOverlayModule

@Module
object HomeScreenFilesModule {
    @Provides
    @LauncherAppSingleton
    fun provideHomeScreenFilesProvider(): HomeScreenFilesProvider = HomeScreenFilesNoOpProvider()
}

@Module
object AutomationModule {
    @Provides
    @LauncherAppSingleton
    fun provideAutomationRepository(impl: AutomationNoOpRepository): AutomationRepository = impl

    @Provides
    @ElementsIntoSet
    @Named(ICON_POPUP_DATA_MAPPER)
    fun providePopupDataMappers(): Set<PopupDataMapper> = emptySet()
}

@Module
object RecentsModelModule {
    @Provides
    @LauncherAppSingleton
    @Named("taskDescriptionAllowlist")
    fun provideTaskDescriptionAllowlist(@ApplicationContext context: Context): Set<String> =
        emptySet()
}

@Module
object StaticObjectModule {
    @Provides fun provideElapsedRealTime(): () -> Long = SystemClock::elapsedRealtime

    @Provides
    @Named(WindowBlurStateConstants.WINDOW_BLUR_STATE)
    fun provideWindowBlurState(): ListenableRef<Boolean> = MutableListenableRef(false)

    @Provides fun provideAbstractFloatingViewHelper() = AbstractFloatingViewHelper

    @Provides
    fun provideActivityTracker(): ContextTracker.ActivityTracker<Launcher> =
        ContextTracker.ActivityTracker()

    @Provides fun provideQsbAppWidgetHost(): QsbAppWidgetHost = QsbAppWidgetHost

    @Provides
    fun provideSystemDragController(): SystemDragController = SystemDragControllerStub()

    @Provides
    fun provideSearchRoleApi(impl: SearchRoleApiImpl): SearchRoleApi = impl

    @Provides
    fun provideRefreshRateTracker(
        impl: RefreshRateTracker.RefreshRateTrackerImpl
    ): RefreshRateTracker = impl

    @Provides
    fun provideSearchEntryPointsDefault(@ApplicationContext ctx: Context): Set<Uri> = emptySet()
}
