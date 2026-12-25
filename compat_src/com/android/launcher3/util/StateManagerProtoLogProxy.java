package com.android.launcher3.util;

public final class StateManagerProtoLogProxy {
    private StateManagerProtoLogProxy() {}

    public static void logGoToState(Object fromState, Object toState, String trace) {}

    public static void logCreateAtomicAnimation(Object fromState, Object toState, String trace) {}

    public static void logOnStateTransitionStart(Object state) {}

    public static void logOnStateTransitionEnd(Object state) {}

    public static void logOnRepeatStateSetAborted(Object state) {}

    public static void logCancelAnimation(String trace) {}
}
