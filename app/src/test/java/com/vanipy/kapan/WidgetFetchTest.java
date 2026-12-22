package com.vanipy.kapan;

import static org.junit.Assert.assertTrue;

import android.appwidget.AppWidgetManager;
import android.content.BroadcastReceiver;
import android.content.Context;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.io.File;

/**
 * The widget's own download: when it decides to fetch, and what it hands back to the system
 * afterwards.
 *
 * <p>The system's own answer to goAsync() is a PendingResult, and the real one is only handed out
 * while a broadcast is being delivered - which a unit test never is. The shadow below answers with
 * a real PendingResult the way the OS does, so the widget's hand-back is exercised rather than
 * skipped. The download itself runs inline here so the test sees it finish.
 */
@RunWith(RobolectricTestRunner.class)
public class WidgetFetchTest {

    /** The PendingResult the system hands a receiver when it is delivering a broadcast. */
    static void giveTheBroadcastBack(KapanWidget widget) throws Exception {
        java.lang.reflect.Field f =
                BroadcastReceiver.class.getDeclaredField("mPendingResult");
        f.setAccessible(true);
        f.set(widget, aPendingResult());
    }

    /**
     * A PendingResult built the way the framework builds one. Robolectric keeps its own factory for
     * this out of reach, so the test reaches for the same constructor it does.
     */
    static BroadcastReceiver.PendingResult aPendingResult() {
        try {
            java.lang.reflect.Constructor<?> ctor =
                    Class.forName("android.content.BroadcastReceiver$PendingResult")
                            .getDeclaredConstructor(int.class, String.class, android.os.Bundle.class,
                                    int.class, boolean.class, boolean.class, android.os.IBinder.class,
                                    int.class, int.class);
            ctor.setAccessible(true);
            return (BroadcastReceiver.PendingResult)
                    ctor.newInstance(0, null, null, 0, false, false, null, 0, 0);
        } catch (Exception e) {
            throw new RuntimeException("the framework would have handed one over", e);
        }
    }

    private Context ctx;
    private AppWidgetManager manager;

    @Before
    public void setUp() {
        ctx = RuntimeEnvironment.getApplication();
        for (String n : new String[] {"events.json", "films.json", "care.json"}) {
            new File(ctx.getFilesDir(), n).delete();
        }
        ctx.getSharedPreferences("kapan", Context.MODE_PRIVATE).edit().clear().commit();
        manager = AppWidgetManager.getInstance(ctx);
        org.robolectric.Shadows.shadowOf(manager)
                .bindAppWidgetId(21, new android.content.ComponentName(ctx, KapanWidget.class));
    }

    @Test
    public void aFreshCacheWithoutCarePicksIsFetchedAndHandedBack() throws Exception {
        // fetched a moment ago, but the care picks were never downloaded: the widget fetches anyway
        ctx.getSharedPreferences("kapan", Context.MODE_PRIVATE)
                .edit()
                .putLong("fetched_at", System.currentTimeMillis())
                .commit();

        try (MiniServer server = new MiniServer()) {
            KapanData.EVENTS_URL = server.url("events.json");
            KapanData.FILMS_URL = server.url("films.json");
            KapanData.CARE_URL = server.url("care.json");
            // the work the widget hands to a thread, run inline so its hand-back is seen here
            java.util.concurrent.Executor real = KapanWidget.background;
            KapanWidget.background = Runnable::run;
            try {
                KapanWidget widget = new KapanWidget();
                giveTheBroadcastBack(widget);
                widget.onUpdate(ctx, manager, new int[] {21});
            } finally {
                KapanWidget.background = real;
            }
        }

        assertTrue("the missing care picks were fetched", KapanData.hasCareCache(ctx));
    }

    @Test
    public void aStaleCacheIsFetchedOnAThreadOfItsOwn() throws Exception {
        // no inline stand-in here: this is the production path, a thread the widget starts itself
        try (MiniServer server = new MiniServer()) {
            KapanData.EVENTS_URL = server.url("events.json");
            KapanData.FILMS_URL = server.url("films.json");
            KapanData.CARE_URL = server.url("care.json");
            KapanWidget widget = new KapanWidget();
            giveTheBroadcastBack(widget);

            widget.onUpdate(ctx, manager, new int[] {21});

            long deadline = System.currentTimeMillis() + 5000;
            while (System.currentTimeMillis() < deadline && KapanData.lastFetched(ctx) == 0) {
                Thread.sleep(25);
            }
        }

        assertTrue("the download the widget started finished", KapanData.lastFetched(ctx) > 0);
    }

    @Test
    public void aFreshCacheWithCarePicksIsNotFetched() throws Exception {
        try (java.io.FileOutputStream out =
                new java.io.FileOutputStream(new File(ctx.getFilesDir(), "care.json"))) {
            out.write("{\"items\":[]}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        long fetched = System.currentTimeMillis();
        ctx.getSharedPreferences("kapan", Context.MODE_PRIVATE)
                .edit()
                .putLong("fetched_at", fetched)
                .commit();

        java.util.concurrent.Executor real = KapanWidget.background;
        KapanWidget.background = Runnable::run;
        try {
            KapanWidget widget = new KapanWidget();
            giveTheBroadcastBack(widget);
            widget.onUpdate(ctx, manager, new int[] {21});
        } finally {
            KapanWidget.background = real;
        }

        assertTrue("nothing was downloaded", KapanData.lastFetched(ctx) == fetched);
    }
}
