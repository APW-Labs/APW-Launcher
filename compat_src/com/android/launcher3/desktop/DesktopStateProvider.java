package com.android.launcher3.desktop;

import android.content.Context;

public final class DesktopStateProvider {
    private static final DesktopState DEFAULT = new DesktopState();

    private DesktopStateProvider() {}

    public static DesktopState getDesktopState(Context context) {
        return DEFAULT;
    }

    public static final class DesktopState {
        public boolean shouldShowHomeBehindDesktop() {
            return false;
        }

        public boolean shouldShowHomeBehindDesktop(int displayId) {
            return false;
        }
    }
}
