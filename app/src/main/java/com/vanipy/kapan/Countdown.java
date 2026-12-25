package com.vanipy.kapan;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.SystemClock;
import android.widget.RemoteViews;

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
    /** Inside a day a ticking number reads well; further out it would be a four-digit hour count. */
    static final long TICKING_WITHIN_MS = 24L * 3_600_000L;

    // A test swaps this to prove the fallback, which is otherwise unreachable on purpose.
    static volatile java.util.function.Function<Context, RemoteViews> layout = ctx ->
            new RemoteViews(ctx.getPackageName(), R.layout.notification_countdown);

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
     * The body: the name as the title line, the label, the number, the detail. The number is a Chronometer view while the
     * deadline is inside a day, so the system ticks it without the app running; further out the
     * same slot carries "3d 4h", because a chronometer on a date next week reads as a four-digit
     * hour count. Null when the layout cannot be built or filled, which is the caller's cue to
     * fall back to the system chronometer.
     */
    /**
     * A Chronometer's base is elapsedRealtime, not wall-clock: handing it the deadline itself
     * renders a count of half a million hours, which is what a device showed. Pure, so the
     * arithmetic is tested without a clock in the way.
     */
    static long baseFor(long deadlineMillis, long nowMillis, long elapsedMillis) {
        return elapsedMillis + (deadlineMillis - nowMillis);
    }

    static RemoteViews body(Context ctx, long nowMillis, long deadlineMillis, String title,
            String detail) {
        RemoteViews views;
        try {
            views = layout.apply(ctx);
        } catch (RuntimeException e) {
            // a layout that will not build is the caller's cue to fall back, not a crash in a
            // notification: the deadline is still worth showing
            return null;
        }
        if (views == null) return null;
        // DecoratedCustomViewStyle draws the app name in the header and drops the notification's
        // own title, so the name of the pick has to be inside the body or it is nowhere.
        views.setTextViewText(R.id.n_title, title);
        long left = deadlineMillis - nowMillis;
        boolean ticking = left <= TICKING_WITHIN_MS;
        views.setTextViewText(R.id.n_label, ticking ? "time left" : "coming up");
        views.setViewVisibility(R.id.n_chrono,
                ticking ? android.view.View.VISIBLE : android.view.View.GONE);
        views.setViewVisibility(R.id.n_big,
                ticking ? android.view.View.GONE : android.view.View.VISIBLE);
        if (ticking) {
            // A Chronometer's base is elapsedRealtime, not wall-clock: handing it the deadline
            // itself renders a count of half a million hours. Convert, so the number counts down
            // the time actually left.
            views.setChronometer(R.id.n_chrono,
                    baseFor(deadlineMillis, nowMillis, SystemClock.elapsedRealtime()), null, true);
            views.setChronometerCountDown(R.id.n_chrono, true);
        } else {
            views.setTextViewText(R.id.n_big, Format.untilShort(nowMillis, deadlineMillis));
        }
        views.setTextViewText(R.id.n_detail, detail);
        return views;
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

        long now = System.currentTimeMillis();
        Notification.Builder builder = new Notification.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle(next.title)
                .setContentText(meta.toString())
                .setCategory(Notification.CATEGORY_EVENT)
                // the deadline: SystemUI counts down to it, and it is the item's own start
                .setWhen(next.start)
                .setShowWhen(true)
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .setContentIntent(open);

        // the number as the body, the shape he pointed at; the system chronometer is the
        // fallback so a countdown is never simply absent
        RemoteViews views = body(ctx, now, next.start, next.title, meta.toString());
        if (views != null) {
            builder.setStyle(new Notification.DecoratedCustomViewStyle())
                    .setCustomContentView(views)
                    .setCustomBigContentView(views);
        } else {
            builder.setUsesChronometer(true).setChronometerCountDown(true);
        }
        Notification notif = builder.build();
        nm.notify(ID, notif);
    }
}
