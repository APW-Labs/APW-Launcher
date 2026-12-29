/*
 * Copyright (C) 2025 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.launcher3.qsb

import android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Process.myUserHandle
import android.speech.RecognizerIntent
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.ImageButton
import android.widget.RemoteViews
import androidx.annotation.VisibleForTesting
import androidx.core.view.setPadding
import com.android.launcher3.BubbleTextView
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.R
import com.android.launcher3.allapps.AllAppsStore
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.LauncherAppWidgetInfo
import com.android.launcher3.popup.PopupContainer
import com.android.launcher3.util.ComponentKey
import com.android.launcher3.util.ListenableRefs.skip
import com.android.launcher3.util.SafeCloseable
import com.android.launcher3.util.ViewEx.registerLifecycleTask
import com.android.launcher3.widget.LauncherAppWidgetHostView
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

/**
 * Renders the On-device search engine's widget [RemoteViews] based on [AppWidgetProviderInfo] by
 * listening to OSE changes through [OseWidgetManager]
 */
class OseWidgetView
@AssistedInject
constructor(
    @Assisted context: Context,
    @Assisted val autoUpdateTag: Boolean = true,
    val oseWidgetManager: OseWidgetManager,
    val optionsProvider: OseWidgetOptionsProvider,
    val oseManager: OSEManager,
    val roleApi: SearchRoleApi,
) : LauncherAppWidgetHostView(context) {

    init {
        layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, 0)
        setPadding(0)
        activityContext.appWidgetHolder?.onViewCreationCallback?.accept(this)
        setOnLongClickListener {
            PopupContainer.showForMenuItems(
                activityContext,
                this,
                optionsProvider.getOptionItems(),
            ) != null
        }

        registerLifecycleTask {
            oseWidgetManager.providerInfo.forEach(activityContext.uiExecutor) {
                val currentInfo = appWidgetInfo
                if (currentInfo !== it) {
                    setAppWidget(INVALID_APPWIDGET_ID, it)
                    // If the provider itself has changed, reset current view, until a valid update
                    // is received
                    if (currentInfo?.provider != it?.provider) switchToErrorView()
                    if (autoUpdateTag) tag = getTagInfo(it)
                }
            }
        }

        registerLifecycleTask {
            oseWidgetManager.views.forEach(activityContext.uiExecutor) {
                if (lastRemoteViews !== it) updateAppWidget(it)
                Log.i(TAG, "updateAppWidget view=$it")
            }
        }
        // Delay the ripple effect on the widget view when swiping up from home screen
        // to go to all apps.
        setShouldDelayChildPressedState(true)

        setAppWidget(INVALID_APPWIDGET_ID, oseWidgetManager.providerInfo.value)
        val views = oseWidgetManager.views.value
        if (views != null) {
            updateAppWidget(views)
        } else {
            switchToErrorView()
        }
        if (autoUpdateTag) {
            tag = getTagInfo(appWidgetInfo)
            id = R.id.search_container_hotseat
        }
    }

    @VisibleForTesting(otherwise = VisibleForTesting.PROTECTED)
    public override fun getErrorView(): View {
        val pill = inflate(context, R.layout.ose_expressive_search_bar, null)
        val searchIcon = pill.findViewById<ImageButton>(R.id.ose_search_icon)
        val aiButton = pill.findViewById<ImageButton>(R.id.ose_ai_button)
        val micButton = pill.findViewById<ImageButton>(R.id.ose_mic_button)
        val lensButton = pill.findViewById<ImageButton>(R.id.ose_lens_button)

        val isNightMode =
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        val (pillColor, iconTint) =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (isNightMode) {
                    context.getColor(android.R.color.system_accent2_800) to
                        context.getColor(android.R.color.system_accent2_100)
                } else {
                    context.getColor(android.R.color.system_accent2_50) to
                        context.getColor(android.R.color.system_accent2_900)
                }
            } else {
                context.getColor(R.color.materialColorSurfaceContainerHigh) to
                    context.getColor(R.color.materialColorOnSurface)
            }

        val translucentPillColor =
            android.graphics.Color.argb(
                222,
                android.graphics.Color.red(pillColor),
                android.graphics.Color.green(pillColor),
                android.graphics.Color.blue(pillColor),
            )
        pill.backgroundTintList = ColorStateList.valueOf(translucentPillColor)
        val iconTintList = ColorStateList.valueOf(iconTint)
        searchIcon.imageTintList = iconTintList
        aiButton.imageTintList = iconTintList
        micButton.imageTintList = iconTintList
        lensButton.imageTintList = iconTintList

        val resolveSearchIntent = {
            val oseInfo = oseManager.oseInfo.value
            val osePkg = if (oseInfo.isOseConfigured) oseInfo.pkg else null
            when {
                osePkg != null && oseInfo.supportsSearchIntent ->
                    Intent(Intent.ACTION_SEARCH).setPackage(osePkg)
                osePkg != null ->
                    context.packageManager.getLaunchIntentForPackage(osePkg)
                        ?: Intent(Intent.ACTION_WEB_SEARCH)
                else -> roleApi.getRoleConfigIntent() ?: Intent(Intent.ACTION_WEB_SEARCH)
            }
        }

        val launchSafely: (View, Intent) -> Unit = { view, intent ->
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            activityContext.startActivitySafely(view, intent, tag as? ItemInfo)
        }

        val openSearch = View.OnClickListener { v -> launchSafely(v, resolveSearchIntent()) }
        pill.setOnClickListener(openSearch)
        searchIcon.setOnClickListener(openSearch)

        aiButton.setOnClickListener { v ->
            val aiIntent =
                Intent(Intent.ACTION_WEB_SEARCH).apply {
                    setPackage(GOOGLE_SEARCH_PACKAGE)
                }
            if (aiIntent.resolveActivity(context.packageManager) != null) {
                launchSafely(v, aiIntent)
            } else {
                launchSafely(v, resolveSearchIntent())
            }
        }

        micButton.setOnClickListener { v ->
            val voiceIntent = Intent(RecognizerIntent.ACTION_WEB_SEARCH)
            if (voiceIntent.resolveActivity(context.packageManager) != null) {
                launchSafely(v, voiceIntent)
            } else {
                launchSafely(v, resolveSearchIntent())
            }
        }

        lensButton.setOnClickListener { v ->
            val lensUriIntent = Intent(Intent.ACTION_VIEW, Uri.parse("googleapp://lens"))
            val lensPkgIntent = context.packageManager.getLaunchIntentForPackage(GOOGLE_LENS_PACKAGE)
            val targetIntent =
                when {
                    lensUriIntent.resolveActivity(context.packageManager) != null -> lensUriIntent
                    lensPkgIntent != null -> lensPkgIntent
                    else -> resolveSearchIntent()
                }
            launchSafely(v, targetIntent)
        }

        return pill
    }

    private fun View.setOnClickIntent(intent: Intent) = setOnClickListener {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        if (intent.action == Intent.ACTION_VIEW) {
            // Browser Intent and set the default browser package.
            val resolveInfo =
                runCatching {
                        context.packageManager.resolveActivity(
                            intent,
                            PackageManager.MATCH_DEFAULT_ONLY,
                        )
                    }
                    .getOrNull()
            resolveInfo?.activityInfo?.packageName.apply { intent.setPackage(this) }
        }
        activityContext.startActivitySafely(this, intent, tag as? ItemInfo)
    }

    private class QsbItemInfo : ItemInfo() {

        override fun getStableId() = STABLE_ID
    }

    @AssistedFactory
    interface Factory {

        fun createView(@Assisted context: Context, @Assisted autoUpdateTag: Boolean): OseWidgetView
    }

    companion object {
        private const val TAG = "OseWidgetView"
        private const val GOOGLE_SEARCH_PACKAGE = "com.google.android.googlequicksearchbox"
        private const val GOOGLE_LENS_PACKAGE = "com.google.ar.lens"

        private val STABLE_ID = Object()

        private fun getTagInfo(provider: AppWidgetProviderInfo?): ItemInfo {
            val info =
                provider?.let { LauncherAppWidgetInfo(INVALID_APPWIDGET_ID, it.provider) }
                    ?: QsbItemInfo()
            info.id = R.id.search_container_hotseat
            info.container = Favorites.CONTAINER_HOTSEAT
            return info
        }
    }
}
