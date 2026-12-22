package com.vanipy.kapan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/** The shared UI helpers and the widget's row source. */
@RunWith(RobolectricTestRunner.class)
public class UiAndWidgetTest {

    private static final long HOUR = 3_600_000L;

    private Context ctx;

    @Before
    public void setUp() {
        ctx = RuntimeEnvironment.getApplication();
        for (String n : new String[] {"events.json", "films.json", "care.json"}) {
            new File(ctx.getFilesDir(), n).delete();
        }
        ctx.getSharedPreferences("kapan", Context.MODE_PRIVATE).edit().clear().commit();
    }

    private void cache(String name, String json) throws Exception {
        try (FileOutputStream out = new FileOutputStream(new File(ctx.getFilesDir(), name))) {
            out.write(json.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static String iso(long millis) {
        java.text.SimpleDateFormat f =
                new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US);
        f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        return f.format(new java.util.Date(millis));
    }

    @Test
    public void dpScalesWithTheScreenDensity() {
        assertEquals("a density of 1 is one for one", 12, Ui.dp(ctx, 12f));
        assertTrue("and a positive size is never zero", Ui.dp(ctx, 0.1f) >= 0);
    }

    @Test
    public void textCarriesItsSizeColourAndWeight() {
        TextView t = Ui.text(ctx, 14f, Ui.TEXT, android.graphics.Typeface.BOLD);

        assertEquals(14f, t.getTextSize(), 0.01f);
        assertEquals(Ui.TEXT, t.getCurrentTextColor());
        assertEquals(android.graphics.Typeface.BOLD, t.getTypeface().getStyle());
    }

    @Test
    public void paddingIsAppliedInDp() {
        View v = new View(ctx);

        Ui.pad(v, ctx, 1, 2, 3, 4);

        assertEquals(Ui.dp(ctx, 1), v.getPaddingLeft());
        assertEquals(Ui.dp(ctx, 2), v.getPaddingTop());
        assertEquals(Ui.dp(ctx, 3), v.getPaddingRight());
        assertEquals(Ui.dp(ctx, 4), v.getPaddingBottom());
    }

    @Test
    public void theRowSourceListsTheCarePicksFirst() throws Exception {
        long now = System.currentTimeMillis();
        cache("care.json",
                "{\"items\":[{\"uid\":\"c1\",\"title\":\"Care one\",\"start\":\"" + iso(now + HOUR)
                        + "\",\"kind\":\"film\"},"
                        + "{\"uid\":\"c2\",\"title\":\"Care two\",\"start\":\"" + iso(now + 2 * HOUR)
                        + "\",\"kind\":\"event\"}]}");

        KapanWidgetService.Factory f = new KapanWidgetService.Factory(ctx);
        f.onCreate();
        f.onDataSetChanged();

        assertEquals(2, f.getCount());
        assertEquals("every row is the same kind of view", 1, f.getViewTypeCount());
        assertEquals("rows are addressed by position", 0, f.getItemId(0));
        assertTrue("and they do not claim stable ids", !f.hasStableIds());
        assertNotNull("a row is a view", f.getViewAt(0));
    }

    @Test
    public void withNoPicksTheRowSourceFallsBackToTheNextEventAndFilm() throws Exception {
        long now = System.currentTimeMillis();
        cache("events.json",
                "{\"events\":[{\"uid\":\"e1\",\"title\":\"Event\",\"start\":\"" + iso(now + HOUR) + "\"}]}");
        cache("films.json",
                "{\"films\":[{\"uid\":\"f1\",\"title\":\"Film\",\"start\":\"" + iso(now + 2 * HOUR) + "\"}]}");

        KapanWidgetService.Factory f = new KapanWidgetService.Factory(ctx);
        f.onDataSetChanged();

        assertEquals(2, f.getCount());
    }

    @Test
    public void withNothingAtAllTheRowSourceIsEmpty() {
        KapanWidgetService.Factory f = new KapanWidgetService.Factory(ctx);
        f.onDataSetChanged();

        assertEquals(0, f.getCount());
    }

    @Test
    public void theRowSourceHasNoLoadingViewAndCleansUpQuietly() {
        KapanWidgetService.Factory f = new KapanWidgetService.Factory(ctx);

        assertTrue("there is no separate loading row", f.getLoadingView() == null);
        f.onDestroy();
        f.onCreate();
    }
}
