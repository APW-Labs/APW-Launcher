package com.android.quickstep;

import android.content.Context;

public final class SystemUiProxy {
    public static final Provider INSTANCE = new Provider();

    private SystemUiProxy() {}

    public void notifyDoubleTapToSleep(float x, float y) {}

    public static final class Provider {
        private final SystemUiProxy mProxy = new SystemUiProxy();

        public SystemUiProxy get(Context context) {
            return mProxy;
        }
    }
}
