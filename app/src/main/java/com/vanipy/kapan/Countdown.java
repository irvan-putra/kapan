package com.vanipy.kapan;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

/**
 * The countdown notification: the next pick from the personal list, with the system
 * chronometer counting down to its start.
 *
 * Off until he turns it on in the app, because kapan posting a silent persistent
 * notification without being asked for one is how an app gets muted. Once on, the
 * notification is replaced on every refresh and removed when there is no next pick, so
 * it never outlives the thing it counts down to.
 *
 * The clock is the system's, not the app's: setUsesChronometer with a countdown makes
 * SystemUI draw the remaining time from the notification's `when` and tick it in place,
 * so nothing here schedules a redraw and the app stays asleep.
 */
public final class Countdown {

    static final String CHANNEL = "countdown";
    static final int ID = 1;
    private static final String KEY_ON = "countdown_on";

    private Countdown() {}

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences("kapan", Context.MODE_PRIVATE);
    }

    /** Off by default: the feature is his to turn on. */
    public static boolean enabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_ON, false);
    }

    public static void setEnabled(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(KEY_ON, on).apply();
    }

    /** Whether this phone would actually show a notification: the permission on 33+. */
    public static boolean canPost(Context ctx) {
        if (Build.VERSION.SDK_INT < 33) return true;
        // a real context always answers this service; there is no arm to write for null
        return ctx.getSystemService(NotificationManager.class).areNotificationsEnabled();
    }

    /**
     * Post the next pick, replace the one before it, or remove it. Called after every
     * refresh and widget redraw so the countdown always names the item that is next.
     */
    public static void refresh(Context ctx) {
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        KapanData.Item next = null;
        if (enabled(ctx) && canPost(ctx)) {
            next = KapanData.nextCare(ctx, null, System.currentTimeMillis());
        }
        if (next == null) {
            nm.cancel(ID);
            return;
        }

        NotificationChannel channel =
                new NotificationChannel(CHANNEL, "countdowns", NotificationManager.IMPORTANCE_LOW);
        channel.setSound(null, null);
        channel.enableVibration(false);
        nm.createNotificationChannel(channel);

        // the same line the app's own countdown row shows: when, then what he is to it
        StringBuilder meta = new StringBuilder(Format.when(next.start, next.dateOnly));
        if (!next.role.isEmpty()) meta.append(" · ").append(next.role);

        PendingIntent open = PendingIntent.getActivity(ctx, 0,
                new Intent(ctx, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);

        Notification notif = new Notification.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle(next.title)
                .setContentText(meta.toString())
                .setCategory(Notification.CATEGORY_EVENT)
                // the deadline: SystemUI counts down to it, and it is the item's own start
                .setWhen(next.start)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .setContentIntent(open)
                .build();
        nm.notify(ID, notif);
    }
}
