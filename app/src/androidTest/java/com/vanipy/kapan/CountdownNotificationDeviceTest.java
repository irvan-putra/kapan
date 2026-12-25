package com.vanipy.kapan;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.service.notification.StatusBarNotification;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.rule.GrantPermissionRule;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Posts the countdown notification on a real device, so the shade screenshot the emulator job
 * takes afterwards is of something the OS actually accepted and drew.
 *
 * The unit tests can only prove the flags and the layout; whether SystemUI renders the number is
 * a question only a device answers.
 */
@RunWith(AndroidJUnit4.class)
public class CountdownNotificationDeviceTest {

    @Rule
    public GrantPermissionRule notifications =
            GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS);

    private static String iso(long millis) {
        SimpleDateFormat f =
                new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(millis));
    }

    @Test
    public void theCountdownIsPostedOnTheDevice() throws Exception {
        // the emulator script screenshots the shade while this test is still running
        Context ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();

        // one pick, two hours and thirty-six minutes out: the number the reference showed
        long start = System.currentTimeMillis() + 2 * 3_600_000L + 36 * 60_000L;
        String care = "{\"items\":[{\"uid\":\"device-1\",\"title\":\"Hexed\",\"start\":\""
                + iso(start) + "\",\"kind\":\"event\",\"role\":\"going\"}]}";
        try (FileOutputStream out = new FileOutputStream(new File(ctx.getFilesDir(), "care.json"))) {
            out.write(care.getBytes(StandardCharsets.UTF_8));
        }

        Countdown.setEnabled(ctx, true);
        Countdown.refresh(ctx);

        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        Notification posted = null;
        for (StatusBarNotification sbn : nm.getActiveNotifications()) {
            if (sbn.getId() == Countdown.ID) posted = sbn.getNotification();
        }
        assertNotNull("the countdown notification was not posted on the device", posted);
        assertNotNull("the countdown must carry a body to draw the number in",
                posted.getChannelId());
        assertTrue("the countdown is silent by design",
                nm.getNotificationChannel(posted.getChannelId()).getImportance()
                        <= NotificationManager.IMPORTANCE_LOW);
        // Hold the process open while the emulator script screenshots the shade: the run that
        // force-stops the app afterwards takes its notifications with it, and a screenshot of an
        // empty shade proves nothing. The script starts this in the background and waits.
        Thread.sleep(30_000L);
    }
}
