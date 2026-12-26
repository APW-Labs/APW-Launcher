package com.android.launcher3.uioverrides.states;

import static com.android.launcher3.Utilities.shouldReduceWorkspaceBlurUsage;
import static com.android.launcher3.logging.StatsLogManager.LAUNCHER_STATE_ALLAPPS;

import com.android.launcher3.DeviceProfile;
import com.android.launcher3.Flags;
import com.android.launcher3.Launcher;
import com.android.launcher3.LauncherState;
import com.android.launcher3.LauncherUiState;
import com.android.launcher3.R;
import com.android.launcher3.util.Themes;
import com.android.launcher3.views.ActivityContext;

/** Standalone AllApps state mirroring quickstep behavior without jank instrumentation. */
public class AllAppsState extends LauncherState {
    private static final int STATE_FLAGS =
            FLAG_WORKSPACE_INACCESSIBLE | FLAG_CLOSE_POPUPS | FLAG_HOTSEAT_INACCESSIBLE;

    public AllAppsState(int id) {
        super(id, LAUNCHER_STATE_ALLAPPS, STATE_FLAGS);
    }

    @Override
    public int getTransitionDuration(ActivityContext context, boolean isToState) {
        if (Flags.allAppsSurface() && !isToState) {
            return 100;
        }
        return isToState
                ? context.getDeviceProfile().getAllAppsProfile().getOpenDuration()
                : context.getDeviceProfile().getAllAppsProfile().getCloseDuration();
    }

    @Override
    public String getDescription(Launcher launcher) {
        return launcher.getAppsView().getDescription();
    }

    @Override
    public int getTitle() {
        return R.string.all_apps_list_label;
    }

    @Override
    public float getVerticalProgress(Launcher launcher) {
        return 0f;
    }

    @Override
    public ScaleAndTranslation getWorkspaceScaleAndTranslation(Launcher launcher) {
        final float scale = shouldReduceWorkspaceBlurUsage(launcher)
                ? NO_SCALE
                : launcher.getDeviceProfile().getWorkspaceProfile().getWorkspaceContentScale();
        return new ScaleAndTranslation(scale, NO_OFFSET, NO_OFFSET);
    }

    @Override
    protected float getDepthUnchecked(ActivityContext context) {
        return Flags.allAppsSurface() || shouldReduceWorkspaceBlurUsage(context.asContext())
                ? 0f
                : context.getDeviceProfile().getBottomSheetProfile().getBottomSheetDepth();
    }

    @Override
    public boolean shouldBlurWorkspace(Launcher launcher, LauncherState targetState) {
        return !shouldReduceWorkspaceBlurUsage(launcher) && (targetState == ALL_APPS
                || targetState == NORMAL);
    }

    @Override
    public int getVisibleElements(LauncherUiState launcherUiState) {
        return Flags.allAppsSurface() ? HOTSEAT_ICONS
                : ALL_APPS_CONTENT | FLOATING_SEARCH_BAR | HOTSEAT_ICONS;
    }

    @Override
    public int getFloatingSearchBarRestingMarginBottom(Launcher launcher) {
        return 0;
    }

    @Override
    public int getFloatingSearchBarRestingMarginStart(Launcher launcher) {
        DeviceProfile dp = launcher.getDeviceProfile();
        return dp.getAllAppsProfile().getLeftRightMargin() + dp.getAllAppsIconStartMargin(launcher);
    }

    @Override
    public int getFloatingSearchBarRestingMarginEnd(Launcher launcher) {
        DeviceProfile dp = launcher.getDeviceProfile();
        return dp.getAllAppsProfile().getLeftRightMargin() + dp.getAllAppsIconStartMargin(launcher);
    }

    @Override
    public boolean shouldFloatingSearchBarUsePillWhenUnfocused(Launcher launcher) {
        DeviceProfile dp = launcher.getDeviceProfile();
        return dp.getDeviceProperties().isPhone() && !dp.getDeviceProperties().isLandscape();
    }

    @Override
    public int getWorkspaceScrimColor(Launcher launcher) {
        if (Flags.allAppsSurface()) {
            return super.getWorkspaceScrimColor(launcher);
        }
        return Themes.getAttrColor(launcher, R.attr.allAppsScrimColor);
    }
}
