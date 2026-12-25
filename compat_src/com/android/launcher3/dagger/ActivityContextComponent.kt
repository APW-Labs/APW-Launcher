package com.android.launcher3.dagger

import dagger.Subcomponent

@Subcomponent(modules = [LauncherActivityContextModule::class])
@ActivityContextSingleton
interface ActivityContextComponent : BaseActivityContextComponent {

    @Subcomponent.Builder
    interface Builder : BaseActivityContextComponent.Builder {
        override fun build(): ActivityContextComponent
    }
}
