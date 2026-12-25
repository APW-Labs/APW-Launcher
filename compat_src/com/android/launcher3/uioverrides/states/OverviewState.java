package com.android.launcher3.uioverrides.states;

import com.android.launcher3.LauncherState;
import com.android.launcher3.views.ActivityContext;

public class OverviewState extends LauncherState {
    public OverviewState(int id) {
        super(id, 0, 0);
    }

    @Override
    public int getTransitionDuration(ActivityContext context, boolean isToState) {
        return 250;
    }

    public static OverviewState newOverviewState(int id) {
        return new OverviewState(id);
    }

    public static OverviewState newModalTaskState(int id) {
        return new OverviewState(id);
    }

    public static OverviewState newSwitchState(int id) {
        return new OverviewState(id);
    }

    public static OverviewState newBackgroundState(int id) {
        return new OverviewState(id);
    }

    public static OverviewState newSplitSelectState(int id) {
        return new OverviewState(id);
    }
}
