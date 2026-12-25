package com.android.systemui.plugins;

import android.content.ComponentName;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public interface PluginLifecycleManager<T extends Plugin> {
    @NonNull
    ComponentName getComponentName();

    @NonNull
    String getPackage();

    @Nullable
    default T getPlugin() {
        return null;
    }
}
