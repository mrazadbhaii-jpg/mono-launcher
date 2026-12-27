package com.pixelnest.monolauncher;

import android.app.Notification;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/** Feeds the latest notification title/text to the Dynamic Island pill.
 *  Only works after the user enables Notification Access for Mono. */
public class IslandNotificationListener extends NotificationListenerService {
    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        try {
            if (sbn == null || sbn.getPackageName().equals(getPackageName())) return;
            Notification n = sbn.getNotification();
            if (n == null) return;
            Bundle ex = n.extras;
            CharSequence title = ex == null ? null : ex.getCharSequence(Notification.EXTRA_TITLE);
            CharSequence text = ex == null ? null : ex.getCharSequence(Notification.EXTRA_TEXT);
            if (title == null && text == null) return;
            SharedPreferences p = getSharedPreferences("mono", MODE_PRIVATE);
            p.edit()
             .putString("islandNotifTitle", title == null ? "" : title.toString())
             .putString("islandNotifText", text == null ? "" : text.toString())
             .putLong("islandNotifAt", System.currentTimeMillis())
             .apply();
            if (OverlayService.instance != null) OverlayService.instance.refreshIsland();
        } catch (Exception ignored) {}
    }
    @Override public void onNotificationRemoved(StatusBarNotification sbn) {}
}
