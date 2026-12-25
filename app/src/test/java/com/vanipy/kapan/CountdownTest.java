package com.vanipy.kapan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.widget.Button;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * The countdown notification: off until he turns it on, the next pick carried with the
 * system chronometer counting down to its start, replaced on refresh and gone when there
 * is nothing left to count down to.
 */
@RunWith(RobolectricTestRunner.class)
public class CountdownTest {

    private static final long HOUR = 3_600_000L;

    private Context ctx;

    @Before
    public void setUp() {
        ctx = RuntimeEnvironment.getApplication();
        for (String n : new String[] {"events.json", "films.json", "care.json"}) {
            new File(ctx.getFilesDir(), n).delete();
        }
        ctx.getSharedPreferences("kapan", Context.MODE_PRIVATE).edit().clear().commit();
        KapanData.EVENTS_URL = "http://127.0.0.1:1/events.json";
        KapanData.FILMS_URL = "http://127.0.0.1:1/films.json";
        KapanData.CARE_URL = "http://127.0.0.1:1/care.json";
    }

    @After
    public void tearDown() {
        KapanData.EVENTS_URL = "https://vanipy.com/kapan/events.json";
        KapanData.FILMS_URL = "https://vanipy.com/kapan/films.json";
        KapanData.CARE_URL = "https://vanipy.com/kapan/care.json";
    }

    private NotificationManager nm() {
        return ctx.getSystemService(NotificationManager.class);
    }

    private void cacheCare(String json) throws Exception {
        try (FileOutputStream out = new FileOutputStream(new File(ctx.getFilesDir(), "care.json"))) {
            out.write(json.getBytes(StandardCharsets.UTF_8));
        }
    }

    private void onePick(long start, String role) throws Exception {
        cacheCare("{\"items\":[{\"uid\":\"c1\",\"title\":\"Hexed\",\"start\":\""
                + iso(start) + "\",\"kind\":\"event\",\"role\":\"" + role + "\"}]}");
    }

    private static String iso(long millis) {
        java.text.SimpleDateFormat f =
                new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US);
        f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        return f.format(new java.util.Date(millis));
    }

    private Notification posted() {
        return Shadows.shadowOf(nm()).getNotification(Countdown.ID);
    }

    @Test
    public void offByDefaultAndNothingIsPosted() throws Exception {
        onePick(System.currentTimeMillis() + 2 * HOUR, "going");
        assertFalse(Countdown.enabled(ctx));
        Countdown.refresh(ctx);
        assertNull(posted());
    }

    @Test
    public void onCarriesTheNextPickCountingDownToItsStart() throws Exception {
        long start = System.currentTimeMillis() + 3 * HOUR;
        onePick(start, "hosting");
        Countdown.setEnabled(ctx, true);

        Countdown.refresh(ctx);

        Notification n = posted();
        assertNotNull(n);
        assertEquals("Hexed", n.extras.getCharSequence(Notification.EXTRA_TITLE).toString());
        assertTrue(n.extras.getCharSequence(Notification.EXTRA_TEXT).toString().endsWith("· hosting"));
        assertNotNull("tapping it opens kapan", n.contentIntent);

        // the number is the body, ticking, while the deadline is inside a day
        android.widget.RemoteViews body = Countdown.body(ctx, System.currentTimeMillis(), start,
                "Hexed", "detail");
        assertNotNull(body);
        android.view.View v = body.apply(ctx, null);
        android.widget.Chronometer chrono = v.findViewById(R.id.n_chrono);
        assertEquals(android.view.View.VISIBLE, chrono.getVisibility());
        assertTrue(chrono.isCountDown());
        // a boot-clock base, so the number counts down the time left and never 1970 minus now
        assertEquals(540_000L,
                Countdown.baseFor(start, start - 540_000L, 1_000L) - 1_000L);
        assertTrue("base should be elapsedRealtime-based",
                chrono.getBase() < System.currentTimeMillis());
        assertEquals(android.view.View.GONE, v.findViewById(R.id.n_big).getVisibility());
        assertEquals("time left",
                ((android.widget.TextView) v.findViewById(R.id.n_label)).getText().toString());
        // the header shows the app, not the pick, so the name has to be in the body
        assertEquals("Hexed",
                ((android.widget.TextView) v.findViewById(R.id.n_title)).getText().toString());

        android.app.NotificationChannel ch = nm().getNotificationChannel(Countdown.CHANNEL);
        assertEquals(NotificationManager.IMPORTANCE_LOW, ch.getImportance());
        assertNull("a countdown must not make a sound", ch.getSound());
    }

    @Test
    public void aPickWithNoRoleStillReads() throws Exception {
        long start = System.currentTimeMillis() + HOUR;
        onePick(start, "");
        Countdown.setEnabled(ctx, true);
        Countdown.refresh(ctx);
        String text = posted().extras.getCharSequence(Notification.EXTRA_TEXT).toString();
        // no role to append, so the line is the date and time and nothing else
        assertEquals(Format.when(start, false), text);
    }

    @Test
    public void itIsReplacedOnRefreshAndRemovedWhenNothingIsLeft() throws Exception {
        onePick(System.currentTimeMillis() + HOUR, "going");
        Countdown.setEnabled(ctx, true);
        Countdown.refresh(ctx);
        long first = posted().when;

        onePick(System.currentTimeMillis() + 5 * HOUR, "going");
        Countdown.refresh(ctx);
        assertEquals(1, Shadows.shadowOf(nm()).size());
        assertTrue(posted().when > first);

        cacheCare("{\"items\":[]}");
        Countdown.refresh(ctx);
        assertNull("nothing left to count down to", posted());
    }

    @Test
    @Config(sdk = 30)
    public void before33ThereIsNoPermissionToAskFor() {
        assertTrue(Countdown.canPost(ctx));
    }

    @Test
    @Config(sdk = 34)
    public void aPhoneThatRefusesNotificationsGetsNone() throws Exception {
        onePick(System.currentTimeMillis() + HOUR, "going");
        Countdown.setEnabled(ctx, true);
        Shadows.shadowOf(nm()).setNotificationsEnabled(false);
        assertFalse(Countdown.canPost(ctx));

        Countdown.refresh(ctx);

        assertNull(posted());
    }

    @Test
    @Config(sdk = 34)
    public void turningItOnAsksForThePermissionInsteadOfPosting() throws Exception {
        onePick(System.currentTimeMillis() + HOUR, "going");
        Shadows.shadowOf(nm()).setNotificationsEnabled(false);
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();

        activity.setCountdownOn(true);

        assertEquals("android.permission.POST_NOTIFICATIONS",
                Shadows.shadowOf(activity).getLastRequestedPermission().requestedPermissions[0]);
        assertFalse("nothing is switched on before the answer", Countdown.enabled(ctx));
        assertNull(posted());
    }

    @Test
    @Config(sdk = 30)
    public void turningItOnBefore33NeedsNoAnswer() throws Exception {
        onePick(System.currentTimeMillis() + HOUR, "going");
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();

        activity.setCountdownOn(true);

        assertTrue(Countdown.enabled(ctx));
        assertNotNull(posted());
    }

    @Test
    @Config(sdk = 34)
    public void anEmptyAnswerChangesNothing() throws Exception {
        Shadows.shadowOf(nm()).setNotificationsEnabled(false);
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();

        activity.onRequestPermissionsResult(41, new String[0], new int[0]);

        assertFalse(Countdown.enabled(ctx));
    }

    @Test
    @Config(sdk = 34)
    public void allowingThePermissionTurnsItOn() throws Exception {
        onePick(System.currentTimeMillis() + HOUR, "going");
        Shadows.shadowOf(nm()).setNotificationsEnabled(false);
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();

        activity.onRequestPermissionsResult(41, new String[] {"android.permission.POST_NOTIFICATIONS"},
                new int[] {PackageManager.PERMISSION_GRANTED});

        assertTrue(Countdown.enabled(ctx));
    }

    @Test
    @Config(sdk = 34)
    public void refusingItLeavesTheFeatureOff() throws Exception {
        onePick(System.currentTimeMillis() + HOUR, "going");
        Shadows.shadowOf(nm()).setNotificationsEnabled(false);
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();

        activity.onRequestPermissionsResult(41, new String[] {"android.permission.POST_NOTIFICATIONS"},
                new int[] {PackageManager.PERMISSION_DENIED});
        activity.onRequestPermissionsResult(99, new String[0], new int[0]);

        assertFalse(Countdown.enabled(ctx));
        assertNull(posted());
    }

    @Test
    public void theToggleSwitchesItOnAndOff() throws Exception {
        onePick(System.currentTimeMillis() + HOUR, "going");
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();

        Button toggle = find(activity.getWindow().getDecorView(), "countdown notification: off");
        assertNotNull("the switch is on the screen", toggle);
        toggle.performClick();
        assertTrue(Countdown.enabled(ctx));
        assertNotNull(posted());

        Button on = find(activity.getWindow().getDecorView(), "countdown notification: on");
        on.performClick();
        assertFalse(Countdown.enabled(ctx));
        assertNull(posted());
    }

    private static Button find(android.view.View root, String text) {
        if (root instanceof Button && text.contentEquals(((Button) root).getText())) {
            return (Button) root;
        }
        if (root instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                Button b = find(g.getChildAt(i), text);
                if (b != null) return b;
            }
        }
        return null;
    }

    @Test
    public void aDeadlineFurtherOutShowsDaysInsteadOfAChronometer() throws Exception {
        long start = System.currentTimeMillis() + 3L * 24 * HOUR + 4 * HOUR;
        onePick(start, "going");
        Countdown.setEnabled(ctx, true);
        Countdown.refresh(ctx);
        assertNotNull(posted());

        android.widget.RemoteViews body =
                Countdown.body(ctx, System.currentTimeMillis(), start, "Hexed", "detail");
        android.view.View v = body.apply(ctx, null);
        // a chronometer on a date three days out would read as a four-digit hour count
        assertEquals(android.view.View.GONE, v.findViewById(R.id.n_chrono).getVisibility());
        android.widget.TextView big = v.findViewById(R.id.n_big);
        assertEquals(android.view.View.VISIBLE, big.getVisibility());
        assertTrue(big.getText().toString().startsWith("3d"));
        assertEquals("coming up",
                ((android.widget.TextView) v.findViewById(R.id.n_label)).getText().toString());
    }

    @Test
    public void aLayoutThatWillNotBuildFallsBackToTheSystemChronometer() throws Exception {
        long start = System.currentTimeMillis() + HOUR;
        onePick(start, "going");
        Countdown.setEnabled(ctx, true);
        java.util.function.Function<Context, android.widget.RemoteViews> saved = Countdown.layout;
        try {
            Countdown.layout = c -> null;
            Countdown.refresh(ctx);
        } finally {
            Countdown.layout = saved;
        }
        Notification n = posted();
        assertNotNull(n);
        assertEquals(start, n.when);
        assertTrue(n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER));
        assertTrue(n.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN));
    }

    @Test
    public void aLayoutThatThrowsIsAFallbackNotACrash() throws Exception {
        java.util.function.Function<Context, android.widget.RemoteViews> saved = Countdown.layout;
        try {
            Countdown.layout = c -> {
                throw new IllegalStateException("no layout for you");
            };
            assertNull(Countdown.body(ctx, System.currentTimeMillis(),
                    System.currentTimeMillis() + HOUR, "Hexed", "detail"));
        } finally {
            Countdown.layout = saved;
        }
    }
}
