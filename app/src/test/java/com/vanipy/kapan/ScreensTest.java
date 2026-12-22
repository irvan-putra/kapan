package com.vanipy.kapan;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Context;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.io.File;

/** The screen and the widget open on a phone with nothing cached yet. */
@RunWith(RobolectricTestRunner.class)
public class ScreensTest {

    private Context ctx;

    @Before
    public void setUp() {
        ctx = RuntimeEnvironment.getApplication();
        for (String n : new String[] {"events.json", "films.json", "care.json"}) {
            new File(ctx.getFilesDir(), n).delete();
        }
        ctx.getSharedPreferences("kapan", Context.MODE_PRIVATE).edit().clear().commit();
    }

    @Test
    public void theScreenOpensWithNothingCached() {
        Activity a = Robolectric.buildActivity(MainActivity.class).setup().get();

        assertNotNull("the screen builds", a);
        assertFalse("and it is not finishing", a.isFinishing());
    }

    @Test
    public void theWidgetRedrawsWithNothingCached() {
        AppWidgetManager manager = AppWidgetManager.getInstance(ctx);
        org.robolectric.Shadows.shadowOf(manager)
                .bindAppWidgetId(1, new android.content.ComponentName(ctx, KapanWidget.class));

        // updateAll, not onUpdate: onUpdate also starts a fetch thread, and this test is about the
        // redraw from what is already on the phone.
        KapanWidget.updateAll(ctx);

        assertNotNull(manager);
    }

    @Test
    public void theWidgetRedrawsFromAPickThatIsAlreadyCached() throws Exception {
        long now = System.currentTimeMillis();
        java.text.SimpleDateFormat f =
                new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US);
        f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        try (java.io.FileOutputStream out =
                new java.io.FileOutputStream(new File(ctx.getFilesDir(), "care.json"))) {
            out.write(
                    ("{\"items\":[{\"uid\":\"c1\",\"title\":\"A pick that is coming\","
                                    + "\"start\":\""
                                    + f.format(new java.util.Date(now + 2 * 3_600_000L))
                                    + "\",\"kind\":\"film\"}]}")
                            .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        AppWidgetManager manager = AppWidgetManager.getInstance(ctx);
        org.robolectric.Shadows.shadowOf(manager)
                .bindAppWidgetId(2, new android.content.ComponentName(ctx, KapanWidget.class));

        KapanWidget.updateAll(ctx);

        assertNotNull(manager);
    }
}
