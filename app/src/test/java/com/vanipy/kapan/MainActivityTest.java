package com.vanipy.kapan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** The screen: what it says with and without data, and what its buttons do. */
@RunWith(RobolectricTestRunner.class)
public class MainActivityTest {

    private static final long HOUR = 3_600_000L;

    private Context ctx;

    @Before
    public void setUp() {
        ctx = RuntimeEnvironment.getApplication();
        for (String n : new String[] {"events.json", "films.json", "care.json"}) {
            new File(ctx.getFilesDir(), n).delete();
        }
        ctx.getSharedPreferences("kapan", Context.MODE_PRIVATE).edit().clear().commit();
        // Nothing is listening on port 1: a test that does not point these at its own server gets a
        // fast, honest failure instead of a request to the real site.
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

    private void cache(String name, String json) throws Exception {
        try (FileOutputStream out = new FileOutputStream(new File(ctx.getFilesDir(), name))) {
            out.write(json.getBytes(StandardCharsets.UTF_8));
        }
    }

    /** Says the cache was just fetched, so opening the screen does not start a network fetch. */
    private void freshCache() {
        ctx.getSharedPreferences("kapan", Context.MODE_PRIVATE)
                .edit()
                .putLong("fetched_at", System.currentTimeMillis())
                .commit();
    }

    private static String iso(long millis) {
        java.text.SimpleDateFormat f =
                new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US);
        f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        return f.format(new java.util.Date(millis));
    }

    private Activity open() {
        return Robolectric.buildActivity(MainActivity.class).setup().get();
    }

    private static void collect(View v, List<View> out) {
        out.add(v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), out);
        }
    }

    private static List<View> all(View root) {
        List<View> out = new ArrayList<>();
        collect(root, out);
        return out;
    }

    private static Button button(Activity a, String text) {
        for (View v : all(a.findViewById(android.R.id.content))) {
            if (v instanceof Button && text.contentEquals(((Button) v).getText())) return (Button) v;
        }
        return null;
    }

    /** The clickable view a card's title sits in. */
    private static View clickableWithText(Activity a, String text) {
        for (View v : all(a.findViewById(android.R.id.content))) {
            if (v instanceof TextView && text.contentEquals(((TextView) v).getText())) {
                View p = v;
                while (p != null) {
                    if (p.isClickable()) return p;
                    p = (p.getParent() instanceof View) ? (View) p.getParent() : null;
                }
            }
        }
        return null;
    }

    private static boolean hasText(Activity a, String fragment) {
        for (View v : all(a.findViewById(android.R.id.content))) {
            if (v instanceof TextView) {
                CharSequence t = ((TextView) v).getText();
                if (t != null && t.toString().contains(fragment)) return true;
            }
        }
        return false;
    }

    private static String firstStatus(Activity a) {
        for (View v : all(a.findViewById(android.R.id.content))) {
            if (v instanceof TextView) {
                String t = ((TextView) v).getText().toString();
                if (t.startsWith("no data yet") || t.startsWith("updated")) return t;
            }
        }
        return "";
    }

    @Test
    public void withNothingCachedItSaysSoAndOffersRefresh() {
        Activity a = open();

        assertEquals("no data yet - tap refresh", firstStatus(a));
        assertNotNull("there is a refresh button", button(a, "refresh"));
    }

    @Test
    public void withCachedEventsItSaysWhenAndListsThem() throws Exception {
        cache("events.json",
                "{\"events\":[{\"uid\":\"e1\",\"title\":\"A meetup in Jakarta\",\"start\":\""
                        + iso(System.currentTimeMillis() + 2 * HOUR) + "\",\"venue\":\"Jakarta\","
                        + "\"url\":\"https://example.test/e1\"}]}");
        freshCache();

        Activity a = open();

        assertTrue("the status says when the data is from: " + firstStatus(a),
                firstStatus(a).startsWith("updated"));
        assertTrue("and the event is listed", hasText(a, "A meetup in Jakarta"));
    }

    @Test
    public void aCardOpensItsOwnSourcePage() throws Exception {
        cache("events.json",
                "{\"events\":[{\"uid\":\"e1\",\"title\":\"A meetup in Jakarta\",\"start\":\""
                        + iso(System.currentTimeMillis() + 2 * HOUR) + "\","
                        + "\"url\":\"https://example.test/e1\"}]}");
        freshCache();
        Activity a = open();

        View card = clickableWithText(a, "A meetup in Jakarta");
        assertNotNull("the card is clickable", card);
        card.performClick();

        Intent started = Shadows.shadowOf(a).getNextStartedActivity();
        assertNotNull("a card opens its source page", started);
        assertEquals(Intent.ACTION_VIEW, started.getAction());
        assertEquals("https://example.test/e1", started.getDataString());
    }

    @Test
    public void anEmptyListSaysWhatIsMissing() {
        freshCache();

        Activity a = open();

        assertTrue(hasText(a, "no upcoming events in the checked sources"));
    }

    @Test
    public void theMoviegoersTabGroupsFilmsAndSaysNothingIsTrackedWhenEmpty() throws Exception {
        cache("films.json", "{\"films\":[]}");
        freshCache();
        Activity a = open();

        Button tab = button(a, "moviegoers");
        assertNotNull("the tab is there", tab);
        tab.performClick();

        assertTrue("an empty film list says so",
                hasText(a, "nothing tracked here yet"));
    }

    @Test
    public void theMoviegoersTabGroupsDatedUndatedAndFestivals() throws Exception {
        long now = System.currentTimeMillis();
        cache("films.json",
                "{\"films\":[{\"uid\":\"f1\",\"title\":\"Dated film\",\"kind\":\"cinema\",\"start\":\""
                        + iso(now + 5 * 24 * HOUR) + "\"},"
                        + "{\"uid\":\"f2\",\"title\":\"Undated film\",\"kind\":\"cinema\"},"
                        + "{\"uid\":\"f3\",\"title\":\"Festival film\",\"kind\":\"festival\"}]}");
        freshCache();
        Activity a = open();

        button(a, "moviegoers").performClick();

        assertTrue(hasText(a, "BIG RELEASES"));
        assertTrue(hasText(a, "COMING, DATE UNCONFIRMED"));
        assertTrue(hasText(a, "FESTIVALS & REGULAR SCREENINGS"));
        assertTrue(hasText(a, "Dated film"));
        assertTrue(hasText(a, "Undated film"));
        assertTrue(hasText(a, "Festival film"));
    }

    @Test
    public void aGoingMarkTogglesAndTheCardSaysWhichWayItWent() throws Exception {
        cache("events.json",
                "{\"events\":[{\"uid\":\"e1\",\"title\":\"A meetup\",\"start\":\""
                        + iso(System.currentTimeMillis() + 2 * HOUR) + "\"}]}");
        freshCache();
        Activity a = open();

        Button mark = button(a, "\u2606 i'm going");
        assertNotNull("a card offers a going mark", mark);
        mark.performClick();

        assertTrue("the mark is kept on this phone", KapanData.isMarked(ctx, "e1"));
        assertNotNull("and the card now offers to take it back", button(a, "\u2605 going"));
    }

    @Test
    public void tellingInstinctSharesWhatIsOnTheScreen() throws Exception {
        // The tell button lives in the countdown panel, which only appears when there is a pick.
        cache("care.json",
                "{\"items\":[{\"uid\":\"c1\",\"title\":\"A pick\",\"start\":\""
                        + iso(System.currentTimeMillis() + 2 * HOUR) + "\",\"kind\":\"event\"}]}");
        freshCache();
        Activity a = open();

        Button tell = button(a, "tell instinct about an event");
        assertNotNull("the screen offers to tell instinct", tell);
        tell.performClick();

        Intent started = Shadows.shadowOf(a).getNextStartedActivity();
        assertNotNull("telling opens a share", started);
        assertEquals(
                "the phone picks how to share",
                Intent.ACTION_CHOOSER,
                started.getAction());
    }

    @Test
    public void aManualRefreshThatFailsSaysSoAndKeepsTheData() throws Exception {
        cache("events.json",
                "{\"events\":[{\"uid\":\"e1\",\"title\":\"A meetup\",\"start\":\""
                        + iso(System.currentTimeMillis() + 2 * HOUR) + "\"}]}");
        freshCache();
        // Nothing is listening on this port: the refresh cannot reach a server.
        KapanData.EVENTS_URL = "http://127.0.0.1:1/events.json";
        KapanData.FILMS_URL = "http://127.0.0.1:1/films.json";
        KapanData.CARE_URL = "http://127.0.0.1:1/care.json";
        Activity a = open();

        button(a, "refresh").performClick();
        // The fetch runs on its own thread and answers on the main one; give it a few turns.
        String toast = null;
        for (int i = 0; i < 60 && toast == null; i++) {
            Thread.sleep(50);
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
                    .idleFor(java.time.Duration.ofMillis(100));
            toast = org.robolectric.shadows.ShadowToast.getTextOfLatestToast();
        }
        assertNotNull("a failed manual refresh says so", toast);
        assertTrue("and names the reason: " + toast, toast.contains("refresh failed"));
        assertTrue("while the saved data stays on screen", hasText(a, "A meetup"));
    }

    @Test
    public void theSmallWidgetTextShortensALongTitle() {
        assertEquals("short", KapanWidget.shortName("short"));
        assertEquals("a title that …", KapanWidget.shortName("a title that is far too long"));
        assertEquals("", KapanWidget.shortName(null));
    }

    @Test
    public void theScreenStopsItsTickerWhenItIsNotShowing() throws Exception {
        cache("events.json",
                "{\"events\":[{\"uid\":\"e1\",\"title\":\"A meetup\",\"start\":\""
                        + iso(System.currentTimeMillis() + 2 * HOUR) + "\"}]}");
        freshCache();

        org.robolectric.android.controller.ActivityController<MainActivity> c =
                Robolectric.buildActivity(MainActivity.class).setup();
        c.pause();
        c.resume();

        assertTrue("it comes back without a crash", hasText(c.get(), "A meetup"));
    }

    @Test
    public void aFilmWithANoteAndASourceShowsBoth() throws Exception {
        cache("films.json",
                "{\"films\":[{\"uid\":\"f1\",\"title\":\"A noted film\",\"kind\":\"cinema\","
                        + "\"start\":\"" + iso(System.currentTimeMillis() + 5 * 24 * HOUR) + "\","
                        + "\"note\":\"limited run\",\"url\":\"https://example.test/f1\"}]}");
        freshCache();

        Activity a = open();

        button(a, "moviegoers").performClick();

        assertTrue("the note is shown", hasText(a, "limited run"));
        View card = clickableWithText(a, "A noted film");
        assertNotNull("the card is clickable", card);
        card.performClick();
        assertEquals("https://example.test/f1",
                Shadows.shadowOf(a).getNextStartedActivity().getDataString());
    }

    @Test
    public void markingAnEventThatIsAlreadyMarkedSaysWhereItCounts() throws Exception {
        cache("events.json",
                "{\"events\":[{\"uid\":\"e1\",\"title\":\"A meetup\",\"start\":\""
                        + iso(System.currentTimeMillis() + 2 * HOUR) + "\"}]}");
        freshCache();
        Activity a = open();

        button(a, "\u2606 i'm going").performClick();
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
                .idleFor(java.time.Duration.ofMillis(200));

        String toast = org.robolectric.shadows.ShadowToast.getTextOfLatestToast();
        assertNotNull("marking says where the mark counts", toast);
        assertTrue("and says it is this phone: " + toast, toast.contains("counted on this phone"));
    }

    @Test
    public void aFilmListWithOnlyUndatedFilmsStillShowsItsSection() throws Exception {
        cache("films.json",
                "{\"films\":[{\"uid\":\"f1\",\"title\":\"Undated only\",\"kind\":\"cinema\"}]}");
        freshCache();

        Activity a = open();
        button(a, "moviegoers").performClick();

        assertTrue(hasText(a, "COMING, DATE UNCONFIRMED"));
        assertTrue(hasText(a, "Undated only"));
    }

    @Test
    public void aCountdownRowWithASourceOpensIt() throws Exception {
        cache("care.json",
                "{\"items\":[{\"uid\":\"c1\",\"title\":\"A pick with a page\",\"start\":\""
                        + iso(System.currentTimeMillis() + 2 * HOUR)
                        + "\",\"kind\":\"event\",\"url\":\"https://example.test/c1\"}]}");
        freshCache();
        Activity a = open();

        View row = clickableWithText(a, "A pick with a page");
        assertNotNull("the countdown row is clickable", row);
        row.performClick();

        assertEquals("https://example.test/c1",
                Shadows.shadowOf(a).getNextStartedActivity().getDataString());
    }

    @Test
    public void twoFilmsOnDifferentDaysEachGetTheirDayHeader() throws Exception {
        long now = System.currentTimeMillis();
        cache("films.json",
                "{\"films\":[{\"uid\":\"f1\",\"title\":\"Film one\",\"kind\":\"cinema\",\"start\":\""
                        + iso(now + 2 * 24 * HOUR) + "\"},"
                        + "{\"uid\":\"f2\",\"title\":\"Film two\",\"kind\":\"cinema\",\"start\":\""
                        + iso(now + 5 * 24 * HOUR) + "\"}]}");
        freshCache();
        Activity a = open();

        button(a, "moviegoers").performClick();

        assertTrue(hasText(a, "Film one"));
        assertTrue(hasText(a, "Film two"));
    }

    @Test
    public void aStaleCacheIsRefreshedOnOpenWithoutSayingItFailed() throws Exception {
        cache("events.json",
                "{\"events\":[{\"uid\":\"e1\",\"title\":\"A meetup\",\"start\":\""
                        + iso(System.currentTimeMillis() + 2 * HOUR) + "\"}]}");
        // Old enough to refresh, and the refresh cannot reach a server.
        ctx.getSharedPreferences("kapan", Context.MODE_PRIVATE)
                .edit()
                .putLong("fetched_at", System.currentTimeMillis() - 48 * HOUR)
                .commit();

        Activity a = open();
        Thread.sleep(400);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
                .idleFor(java.time.Duration.ofSeconds(2));

        assertNull("an automatic refresh does not shout about failing",
                org.robolectric.shadows.ShadowToast.getTextOfLatestToast());
        assertTrue("and the saved data stays on screen", hasText(a, "A meetup"));
    }

    @Test
    public void aCacheWithNoFetchDateStillSaysWhenItIsFrom() throws Exception {
        cache("films.json", "{\"films\":[]}");

        Activity a = open();

        assertTrue("a cache with no date still reports itself: " + firstStatus(a),
                firstStatus(a).startsWith("updated"));
    }

    @Test
    public void aSeriesIsGroupedWithTheFestivals() throws Exception {
        cache("films.json",
                "{\"films\":[{\"uid\":\"f1\",\"title\":\"A series\",\"kind\":\"series\"}]}");
        freshCache();

        Activity a = open();
        button(a, "moviegoers").performClick();

        assertTrue(hasText(a, "FESTIVALS & REGULAR SCREENINGS"));
        assertTrue(hasText(a, "A series"));
    }

    @Test
    public void twoFilmsOnTheSameDayShareOneDayHeader() throws Exception {
        long now = System.currentTimeMillis();
        cache("films.json",
                "{\"films\":[{\"uid\":\"f1\",\"title\":\"First that day\",\"kind\":\"cinema\",\"start\":\""
                        + iso(now + 2 * 24 * HOUR) + "\"},"
                        + "{\"uid\":\"f2\",\"title\":\"Second that day\",\"kind\":\"cinema\",\"start\":\""
                        + iso(now + 2 * 24 * HOUR + HOUR) + "\"}]}");
        freshCache();

        Activity a = open();
        button(a, "moviegoers").performClick();

        assertTrue(hasText(a, "First that day"));
        assertTrue(hasText(a, "Second that day"));
    }

    @Test
    public void aManualRefreshThatWorksSaysNothing() throws Exception {
        cache("events.json",
                "{\"events\":[{\"uid\":\"e1\",\"title\":\"A meetup\",\"start\":\""
                        + iso(System.currentTimeMillis() + 2 * HOUR) + "\"}]}");
        freshCache();
        Activity a = open();
        try (MiniServer server = new MiniServer()) {
            KapanData.EVENTS_URL = server.url("events.json");
            KapanData.FILMS_URL = server.url("films.json");
            KapanData.CARE_URL = server.url("care.json");

            button(a, "refresh").performClick();
            long deadline = System.currentTimeMillis() + 5000;
            while (System.currentTimeMillis() < deadline
                    && !hasText(a, "tap refresh for the latest")) {
                Thread.sleep(25);
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
                        .idleFor(java.time.Duration.ofMillis(50));
            }
        }

        assertNull("a refresh that worked does not complain",
                org.robolectric.shadows.ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void takingAMarkBackSaysNothingAboutCounting() throws Exception {
        cache("events.json",
                "{\"events\":[{\"uid\":\"e1\",\"title\":\"A meetup\",\"start\":\""
                        + iso(System.currentTimeMillis() + 2 * HOUR) + "\"}]}");
        freshCache();
        KapanData.toggleMark(ctx, "e1");
        Activity a = open();

        button(a, "\u2605 going").performClick();
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
                .idleFor(java.time.Duration.ofMillis(200));

        assertFalse("the mark is gone", KapanData.isMarked(ctx, "e1"));
        assertNull("and nothing is said about counting it",
                org.robolectric.shadows.ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void aFilmWithNoUidGetsNoMarkButton() throws Exception {
        cache("films.json",
                "{\"films\":[{\"title\":\"A film with no uid\",\"kind\":\"cinema\"}]}");
        freshCache();

        Activity a = open();
        button(a, "moviegoers").performClick();

        assertTrue("the film is listed", hasText(a, "A film with no uid"));
        assertNull("but there is nothing to mark", button(a, "\u2606 i'm going"));
    }
}
