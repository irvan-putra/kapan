package com.vanipy.kapan;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.UiAutomation;
import android.content.Context;
import android.os.ParcelFileDescriptor;
import android.service.notification.StatusBarNotification;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.rule.GrantPermissionRule;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Posts the countdown notification on a real device, opens the real shade over it, photographs it
 * and keeps the OS's own record of what it drew.
 *
 * The unit tests can only prove the flags and the layout; whether SystemUI renders the number is a
 * question only a device answers. Everything here happens inside the test on purpose: the shade
 * has to be photographed while the app is still alive, because tearing the app down afterwards
 * takes its notifications with it and leaves an empty screenshot.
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

    /** Runs a shell command to completion and returns everything it printed. */
    private static String shell(UiAutomation ui, String command) throws Exception {
        ParcelFileDescriptor pfd = ui.executeShellCommand(command);
        try (InputStream in = new FileInputStream(pfd.getFileDescriptor())) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int n;
            while ((n = in.read(chunk)) > 0) buf.write(chunk, 0, n);
            return buf.toString("UTF-8");
        } finally {
            pfd.close();
        }
    }

    @Test
    public void theCountdownIsPostedOnTheDevice() throws Exception {
        Context ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();

        // one pick, two hours and thirty-six minutes out: the number the reference showed
        long start = System.currentTimeMillis() + 2 * 3_600_000L + 36 * 60_000L;
        String care = "{\"items\":[{\"uid\":\"device-1\",\"title\":\"Hexed\",\"start\":\""
                + iso(start) + "\",\"kind\":\"event\",\"role\":\"going\"}]}";
        try (FileOutputStream out = new FileOutputStream(new File(ctx.getFilesDir(), "care.json"))) {
            out.write(care.getBytes(StandardCharsets.UTF_8));
        }

        // The grant and the notify both settle a moment after they are asked for, and a run that
        // reads once right afterwards sees an empty list often enough to be a flaky gate. Wait for
        // the permission, then keep posting until the OS lists it.
        long waitUntil = System.currentTimeMillis() + 10_000L;
        while (!Countdown.canPost(ctx) && System.currentTimeMillis() < waitUntil) {
            Thread.sleep(100L);
        }
        assertTrue("this device would not let kapan post a notification at all",
                Countdown.canPost(ctx));

        Countdown.setEnabled(ctx, true);
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        Notification posted = null;
        waitUntil = System.currentTimeMillis() + 10_000L;
        while (posted == null && System.currentTimeMillis() < waitUntil) {
            Countdown.refresh(ctx);
            for (StatusBarNotification sbn : nm.getActiveNotifications()) {
                if (sbn.getId() == Countdown.ID) posted = sbn.getNotification();
            }
            if (posted == null) Thread.sleep(500L);
        }
        assertNotNull("the countdown notification was not posted on the device", posted);
        assertNotNull("the countdown must carry a body to draw the number in",
                posted.getChannelId());
        assertTrue("the countdown is silent by design",
                nm.getNotificationChannel(posted.getChannelId()).getImportance()
                        <= NotificationManager.IMPORTANCE_LOW);

        // Open the shade over the live notification, photograph it, and read the OS's own record.
        UiAutomation ui = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        shell(ui, "cmd statusbar expand-notifications");
        Thread.sleep(3_000L);
        shell(ui, "screencap -p /data/local/tmp/kapan-countdown-shade.png");
        String dump = shell(ui, "dumpsys notification --noredact");
        shell(ui, "cmd statusbar collapse");

        // Keep both for the workflow to pull, before asserting: a failed assertion must not cost
        // the evidence that says why it failed.
        File evidence = ctx.getExternalFilesDir(null);
        if (evidence != null) {
            evidence.mkdirs();
            File written = new File(evidence, "notif-countdown.txt");
            try (FileOutputStream out = new FileOutputStream(written)) {
                out.write(dump.getBytes(StandardCharsets.UTF_8));
            }
            // A copy outside the app's own storage survives the app being uninstalled.
            shell(ui, "cp " + written.getAbsolutePath() + " /data/local/tmp/notif-countdown.txt");
        }

        assertTrue("the OS has no record of a countdown notification on the device",
                dump.contains("channel=countdown"));
        assertTrue("the countdown body is not the app's own layout",
                dump.contains("contentView=com.vanipy.kapan/"));
        assertTrue("the countdown is not a decorated custom view",
                dump.contains("android.template=String (android.app.Notification$DecoratedCustomViewStyle)"));
    }
}
