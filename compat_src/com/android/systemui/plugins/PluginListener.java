package com.android.systemui.plugins;

import android.content.Context;

import androidx.annotation.NonNull;

public interface PluginListener<T extends Plugin> {
    default void onPluginConnected(T plugin, Context pluginContext) {}

    default void onPluginDisconnected(T plugin) {}

    default void onPluginLoaded(
            @NonNull T plugin,
            @NonNull Context pluginContext,
            @NonNull PluginLifecycleManager<T> manager) {
        onPluginConnected(plugin, pluginContext);
    }

    default void onPluginUnloaded(
            @NonNull T plugin,
            @NonNull PluginLifecycleManager<T> manager) {
        onPluginDisconnected(plugin);
    }
}
