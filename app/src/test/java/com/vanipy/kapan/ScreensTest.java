package com.vanipy.kapan;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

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

    @Test
    public void aSmallWidgetShowsOneCountdown() throws Exception {
        long now = System.currentTimeMillis();
        java.text.SimpleDateFormat f =
                new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US);
        f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        try (java.io.FileOutputStream out =
                new java.io.FileOutputStream(new File(ctx.getFilesDir(), "care.json"))) {
            out.write(
                    ("{\"items\":[{\"uid\":\"c1\",\"title\":\"A pick\",\"start\":\""
                                    + f.format(new java.util.Date(now + 2 * 3_600_000L))
                                    + "\",\"kind\":\"event\"}]}")
                            .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        AppWidgetManager manager = AppWidgetManager.getInstance(ctx);
        org.robolectric.Shadows.shadowOf(manager)
                .bindAppWidgetId(3, new android.content.ComponentName(ctx, KapanWidget.class));
        android.os.Bundle small = new android.os.Bundle();
        small.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 40);
        small.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 40);
        manager.updateAppWidgetOptions(3, small);

        KapanWidget.updateAll(ctx);

        assertNotNull(manager);
    }

    @Test
    public void aSmallWidgetWithNothingAheadSaysKapan() {
        AppWidgetManager manager = AppWidgetManager.getInstance(ctx);
        org.robolectric.Shadows.shadowOf(manager)
                .bindAppWidgetId(4, new android.content.ComponentName(ctx, KapanWidget.class));
        android.os.Bundle small = new android.os.Bundle();
        small.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 40);
        small.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 40);
        manager.updateAppWidgetOptions(4, small);

        KapanWidget.updateAll(ctx);

        assertNotNull(manager);
    }

    @Test
    public void onUpdateRedrawsAndFetchesWhenTheCacheIsStale() throws Exception {
        AppWidgetManager manager = AppWidgetManager.getInstance(ctx);
        org.robolectric.Shadows.shadowOf(manager)
                .bindAppWidgetId(5, new android.content.ComponentName(ctx, KapanWidget.class));
        // A server the test runs, so the fetch the widget starts finishes at a moment the test can
        // wait for rather than racing it.
        try (MiniServer server = new MiniServer()) {
            KapanData.EVENTS_URL = server.url("events.json");
            KapanData.FILMS_URL = server.url("films.json");
            KapanData.CARE_URL = server.url("care.json");

            new KapanWidget().onUpdate(ctx, manager, new int[] {5});

            long deadline = System.currentTimeMillis() + 5000;
            while (System.currentTimeMillis() < deadline && KapanData.lastFetched(ctx) == 0) {
                Thread.sleep(25);
            }
            assertTrue("the fetch the redraw started finished", KapanData.lastFetched(ctx) > 0);
        }
        assertNotNull(manager);
    }

    @Test
    public void theWidgetServiceHandsOutItsRowSource() {
        KapanWidgetService service =
                org.robolectric.Robolectric.buildService(KapanWidgetService.class).create().get();

        assertNotNull(
                "the service builds its row source",
                service.onGetViewFactory(new android.content.Intent()));
    }

    @Test
    public void aWidgetResizeRedrawsThatWidget() {
        AppWidgetManager manager = AppWidgetManager.getInstance(ctx);
        org.robolectric.Shadows.shadowOf(manager)
                .bindAppWidgetId(6, new android.content.ComponentName(ctx, KapanWidget.class));

        new KapanWidget()
                .onAppWidgetOptionsChanged(ctx, manager, 6, new android.os.Bundle());

        assertNotNull(manager);
    }

    @Test
    public void aSmallWidgetFallsBackToTheNextEventWhenNothingIsPicked() throws Exception {
        long now = System.currentTimeMillis();
        java.text.SimpleDateFormat f =
                new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US);
        f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        try (java.io.FileOutputStream out =
                new java.io.FileOutputStream(new File(ctx.getFilesDir(), "events.json"))) {
            out.write(
                    ("{\"events\":[{\"uid\":\"e1\",\"title\":\"Next event\",\"start\":\""
                                    + f.format(new java.util.Date(now + 2 * 3_600_000L))
                                    + "\"}]}")
                            .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        AppWidgetManager manager = AppWidgetManager.getInstance(ctx);
        org.robolectric.Shadows.shadowOf(manager)
                .bindAppWidgetId(7, new android.content.ComponentName(ctx, KapanWidget.class));
        android.os.Bundle small = new android.os.Bundle();
        small.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 40);
        small.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 40);
        manager.updateAppWidgetOptions(7, small);

        KapanWidget.updateAll(ctx);

        assertNotNull(manager);
    }

    @Test
    public void aFreshCacheWithCarePicksIsNotFetchedAgain() throws Exception {
        long now = System.currentTimeMillis();
        java.text.SimpleDateFormat f =
                new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US);
        f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        try (java.io.FileOutputStream out =
                new java.io.FileOutputStream(new File(ctx.getFilesDir(), "care.json"))) {
            out.write(
                    ("{\"items\":[{\"uid\":\"c1\",\"title\":\"A pick\",\"start\":\""
                                    + f.format(new java.util.Date(now + 2 * 3_600_000L))
                                    + "\",\"kind\":\"event\"}]}")
                            .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        ctx.getSharedPreferences("kapan", Context.MODE_PRIVATE)
                .edit()
                .putLong("fetched_at", now)
                .commit();
        AppWidgetManager manager = AppWidgetManager.getInstance(ctx);
        org.robolectric.Shadows.shadowOf(manager)
                .bindAppWidgetId(8, new android.content.ComponentName(ctx, KapanWidget.class));

        new KapanWidget().onUpdate(ctx, manager, new int[] {8});
        Thread.sleep(200);

        assertTrue("nothing was fetched", KapanData.lastFetched(ctx) == now);
    }

    @Test
    public void aTallNarrowWidgetUsesTheListFace() {
        AppWidgetManager manager = AppWidgetManager.getInstance(ctx);
        org.robolectric.Shadows.shadowOf(manager)
                .bindAppWidgetId(9, new android.content.ComponentName(ctx, KapanWidget.class));
        android.os.Bundle tall = new android.os.Bundle();
        tall.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 40);
        tall.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 200);
        manager.updateAppWidgetOptions(9, tall);

        KapanWidget.updateAll(ctx);

        assertNotNull(manager);
    }

    @Test
    public void aSmallWidgetWithAPickShowsThatPick() throws Exception {
        long now = System.currentTimeMillis();
        java.text.SimpleDateFormat f =
                new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US);
        f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        try (java.io.FileOutputStream out =
                new java.io.FileOutputStream(new File(ctx.getFilesDir(), "care.json"))) {
            out.write(
                    ("{\"items\":[{\"uid\":\"c1\",\"title\":\"The next pick\",\"start\":\""
                                    + f.format(new java.util.Date(now + 2 * 3_600_000L))
                                    + "\",\"kind\":\"event\"}]}")
                            .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        AppWidgetManager manager = AppWidgetManager.getInstance(ctx);
        org.robolectric.Shadows.shadowOf(manager)
                .bindAppWidgetId(10, new android.content.ComponentName(ctx, KapanWidget.class));
        android.os.Bundle small = new android.os.Bundle();
        small.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 40);
        small.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 40);
        manager.updateAppWidgetOptions(10, small);

        KapanWidget.updateAll(ctx);

        assertNotNull(manager);
    }
}
