package com.android.launcher3.dagger;

import dagger.Component;

@LauncherAppSingleton
@Component(modules = LauncherAppModule.class)
public interface LauncherAppComponent extends LauncherBaseAppComponent {
    @Component.Builder
    interface Builder extends LauncherBaseAppComponent.Builder {
        LauncherAppComponent build();
    }
}
