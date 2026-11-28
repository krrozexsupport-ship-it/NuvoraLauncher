package com.nuvora.launcher.Model;

import android.graphics.drawable.Drawable;

/**
 * Represents a launchable application entry in the app drawer.
 */
public class AppInfo {
    private final String label;
    private final String packageName;
    private final Drawable icon;

    public AppInfo(String label, String packageName, Drawable icon) {
        this.label = label;
        this.packageName = packageName;
        this.icon = icon;
    }

    public String getLabel() {
        return label;
    }

    public String getPackageName() {
        return packageName;
    }

    public Drawable getIcon() {
        return icon;
    }
}
