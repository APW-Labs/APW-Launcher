package com.android.launcher3.uioverrides.states;

import com.android.launcher3.LauncherState;
import com.android.launcher3.views.ActivityContext;

public class HintState extends LauncherState {
    public HintState(int id) {
        super(id, 0, 0);
    }

    public HintState(int id, int statsLogOrdinal) {
        super(id, statsLogOrdinal, 0);
    }

    @Override
    public int getTransitionDuration(ActivityContext context, boolean isToState) {
        return 80;
    }
}
