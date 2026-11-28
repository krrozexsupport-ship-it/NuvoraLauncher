package com.nuvora.launcher.Service;

import android.content.Context;
import android.service.notification.NotificationListenerService;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationManagerCompat;

/**
 * NotificationListenerService required by Android's MediaSessionManager
 * to query and observe active media sessions from external music players.
 */
public class MediaNotificationListenerService extends NotificationListenerService {

    /**
     * Returns true if the user has granted Notification Access to this launcher.
     */
    public static boolean isNotificationAccessEnabled(@NonNull Context context) {
        return NotificationManagerCompat
                .getEnabledListenerPackages(context)
                .contains(context.getPackageName());
    }
}
