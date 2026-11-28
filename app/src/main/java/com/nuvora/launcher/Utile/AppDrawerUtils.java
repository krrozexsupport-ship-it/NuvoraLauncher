package com.nuvora.launcher.Utile;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;

import com.nuvora.launcher.Model.AppInfo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Utility methods for loading, filtering, and A-Z indexing installed applications.
 */
public final class AppDrawerUtils {

    private AppDrawerUtils() {
    }

    /**
     * Queries all launchable apps on the device and returns them sorted alphabetically.
     */
    public static List<AppInfo> loadInstalledApps(Context context) {
        PackageManager pm = context.getPackageManager();
        Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
        mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);

        List<ResolveInfo> resolveInfos = pm.queryIntentActivities(mainIntent, 0);
        List<AppInfo> apps = new ArrayList<>(resolveInfos.size());
        String selfPackage = context.getPackageName();

        for (ResolveInfo info : resolveInfos) {
            String pkg = info.activityInfo.packageName;
            if (selfPackage.equals(pkg)) {
                continue;
            }
            CharSequence rawLabel = info.loadLabel(pm);
            String label = rawLabel != null ? rawLabel.toString().trim() : pkg;
            Drawable icon = info.loadIcon(pm);
            apps.add(new AppInfo(label, pkg, icon));
        }

        Collections.sort(apps, (a, b) ->
                a.getLabel().compareToIgnoreCase(b.getLabel()));
        return apps;
    }

    /**
     * Filters the app list by a case-insensitive substring match on app label.
     */
    public static List<AppInfo> filterApps(List<AppInfo> allApps, String query) {
        if (query == null || query.trim().isEmpty()) {
            return new ArrayList<>(allApps);
        }
        String lowerQuery = query.trim().toLowerCase(Locale.ENGLISH);
        List<AppInfo> filtered = new ArrayList<>();
        for (AppInfo app : allApps) {
            if (app.getLabel().toLowerCase(Locale.ENGLISH).contains(lowerQuery)) {
                filtered.add(app);
            }
        }
        return filtered;
    }

    /**
     * Finds the first adapter position matching the selected A-Z letter or '#' for non-alphabetic.
     * Returns -1 if no matching app exists.
     */
    public static int findPositionForLetter(List<AppInfo> apps, String letter) {
        if (apps == null || apps.isEmpty() || letter == null || letter.isEmpty()) {
            return -1;
        }
        if ("#".equals(letter)) {
            for (int i = 0; i < apps.size(); i++) {
                String label = apps.get(i).getLabel();
                if (!label.isEmpty() && !Character.isLetter(label.charAt(0))) {
                    return i;
                }
            }
            return apps.size() - 1;
        }

        char target = Character.toUpperCase(letter.charAt(0));
        int nearestAfter = -1;
        for (int i = 0; i < apps.size(); i++) {
            String label = apps.get(i).getLabel();
            if (!label.isEmpty()) {
                char first = Character.toUpperCase(label.charAt(0));
                if (first == target) {
                    return i;
                }
                if (nearestAfter == -1 && Character.isLetter(first) && first > target) {
                    nearestAfter = i;
                }
            }
        }
        return nearestAfter != -1 ? nearestAfter : apps.size() - 1;
    }

    /**
     * Returns the A-Z index letter (or '#' for non-alphabetic) for the given app.
     */
    public static String getIndexLetter(AppInfo app) {
        if (app == null || app.getLabel() == null || app.getLabel().isEmpty()) {
            return "";
        }
        char first = Character.toUpperCase(app.getLabel().charAt(0));
        if (first >= 'A' && first <= 'Z') {
            return String.valueOf(first);
        }
        return "#";
    }
}
