package com.vanipy.kapan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** The cached listings, the on-device marks and the next-up logic, without a network in sight. */
@RunWith(RobolectricTestRunner.class)
public class KapanDataTest {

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
    public void anEventCarriesItsVenueOrganizerAndWhen() throws Exception {
        long start = 1_800_000_000_000L;
        cache("events.json",
                "{\"events\":[{\"uid\":\"e1\",\"title\":\"Meetup\",\"start\":\"" + iso(start) + "\","
                        + "\"venue\":\"Jakarta\",\"organizer\":\"luma\",\"source\":\"luma\","
                        + "\"url\":\"https://x/e1\"}]}");

        List<KapanData.Item> items = KapanData.items(ctx, KapanData.AUD_DEVELOPERS);

        assertEquals(1, items.size());
        KapanData.Item it = items.get(0);
        assertEquals("e1", it.uid);
        assertEquals("Jakarta", it.where);
        assertEquals("luma · luma", it.tags);
        assertEquals(start, it.start);
        assertEquals("event", it.kind);
        assertFalse("a dated event has a when", it.when.isEmpty());
    }

    @Test
    public void anOnlineEventSaysOnlineAndARepeatingOneSaysSo() throws Exception {
        cache("events.json",
                "{\"events\":[{\"uid\":\"e2\",\"title\":\"Stream\",\"online\":true,"
                        + "\"recurring\":true}]}");

        KapanData.Item it = KapanData.items(ctx, KapanData.AUD_DEVELOPERS).get(0);

        assertEquals("online", it.where);
        assertEquals("online · repeats", it.tags);
        assertEquals("an undated event has no when", "", it.when);
    }

    @Test
    public void anEventWithNoVenueSaysItIsToBeAnnounced() throws Exception {
        cache("events.json", "{\"events\":[{\"uid\":\"e3\",\"title\":\"TBA\"}]}");

        assertEquals("venue to be announced",
                KapanData.items(ctx, KapanData.AUD_DEVELOPERS).get(0).where);
    }

    @Test
    public void aFilmCarriesItsKindWhereAndDateOnlyFlag() throws Exception {
        cache("films.json",
                "{\"films\":[{\"uid\":\"f1\",\"title\":\"Film\",\"kind\":\"cinema\","
                        + "\"start\":\"" + iso(1_800_000_000_000L) + "\",\"verified\":false,"
                        + "\"source\":\"imdb\",\"note\":\"limited\"}]}");

        KapanData.Item it = KapanData.items(ctx, KapanData.AUD_MOVIEGOERS).get(0);

        assertEquals("cinemas across indonesia", it.where);
        assertEquals("cinema · date unconfirmed · imdb", it.tags);
        assertEquals("limited", it.note);
        assertTrue("a film's date is a date, not a time", it.dateOnly);
    }

    @Test
    public void aStreamingFilmSaysStreamingAndOneWithCitiesListsThem() throws Exception {
        cache("films.json",
                "{\"films\":[{\"uid\":\"f2\",\"kind\":\"streaming\"},"
                        + "{\"uid\":\"f3\",\"kind\":\"festival\",\"cities\":[\"Jakarta\",\"Bandung\"]},"
                        + "{\"uid\":\"f4\",\"kind\":\"festival\"}]}");

        List<KapanData.Item> items = KapanData.items(ctx, KapanData.AUD_MOVIEGOERS);

        assertEquals("streaming", items.get(0).where);
        assertEquals("Jakarta · Bandung", items.get(1).where);
        assertEquals("indonesia", items.get(2).where);
        assertEquals("an undated film says so", "date unconfirmed", items.get(0).when);
    }

    @Test
    public void aBrokenCacheReadsAsNoDataRatherThanACrash() throws Exception {
        cache("events.json", "not json");

        assertTrue(KapanData.items(ctx, KapanData.AUD_DEVELOPERS).isEmpty());
    }

    @Test
    public void anEmptyCacheFileReadsAsNoData() throws Exception {
        cache("events.json", "");

        assertTrue(KapanData.items(ctx, KapanData.AUD_DEVELOPERS).isEmpty());
    }

    @Test
    public void theCacheIsThereOnlyOnceAFeedHasBeenWritten() throws Exception {
        assertFalse(KapanData.hasCache(ctx));
        assertFalse(KapanData.hasCareCache(ctx));

        cache("films.json", "{\"films\":[]}");
        cache("care.json", "{\"items\":[]}");

        assertTrue(KapanData.hasCache(ctx));
        assertTrue(KapanData.hasCareCache(ctx));
    }

    @Test
    public void theNextItemIsTheEarliestOneStillAhead() throws Exception {
        long now = 1_800_000_000_000L;
        cache("events.json",
                "{\"events\":[{\"uid\":\"past\",\"start\":\"" + iso(now - HOUR) + "\"},"
                        + "{\"uid\":\"soon\",\"start\":\"" + iso(now + HOUR) + "\"},"
                        + "{\"uid\":\"later\",\"start\":\"" + iso(now + 2 * HOUR) + "\"}]}");

        assertEquals("soon", KapanData.next(ctx, KapanData.AUD_DEVELOPERS, now).uid);
    }

    @Test
    public void withNothingAheadThereIsNoNext() throws Exception {
        long now = 1_800_000_000_000L;
        cache("events.json", "{\"events\":[{\"uid\":\"past\",\"start\":\"" + iso(now - HOUR) + "\"}]}");

        assertNull(KapanData.next(ctx, KapanData.AUD_DEVELOPERS, now));
    }

    @Test
    public void theNextAnywhereComesFromWhicheverListingIsSooner() throws Exception {
        long now = 1_800_000_000_000L;
        cache("events.json", "{\"events\":[{\"uid\":\"e\",\"start\":\"" + iso(now + 2 * HOUR) + "\"}]}");
        cache("films.json", "{\"films\":[{\"uid\":\"f\",\"start\":\"" + iso(now + HOUR) + "\"}]}");

        assertEquals("f", KapanData.nextAny(ctx, now).uid);
    }

    @Test
    public void withOnlyOneListingTheOtherOneIsNoAnswer() throws Exception {
        long now = 1_800_000_000_000L;
        cache("films.json", "{\"films\":[{\"uid\":\"f\",\"start\":\"" + iso(now + HOUR) + "\"}]}");
        assertEquals("f", KapanData.nextAny(ctx, now).uid);

        new File(ctx.getFilesDir(), "films.json").delete();
        cache("events.json", "{\"events\":[{\"uid\":\"e\",\"start\":\"" + iso(now + HOUR) + "\"}]}");
        assertEquals("e", KapanData.nextAny(ctx, now).uid);
    }

    @Test
    public void withNeitherListingThereIsNoNextAnywhere() {
        assertNull(KapanData.nextAny(ctx, 1_800_000_000_000L));
    }

    @Test
    public void aMarkIsAFlagOnThisPhoneAndTogglesBothWays() {
        assertFalse(KapanData.isMarked(ctx, "e1"));

        KapanData.toggleMark(ctx, "e1");
        assertTrue(KapanData.isMarked(ctx, "e1"));

        KapanData.toggleMark(ctx, "e1");
        assertFalse(KapanData.isMarked(ctx, "e1"));
    }

    @Test
    public void anEmptyUidIsNeverAMark() {
        KapanData.toggleMark(ctx, "");

        assertTrue(KapanData.marked(ctx).isEmpty());
        assertFalse(KapanData.isMarked(ctx, ""));
    }

    @Test
    public void theCareListIsUpcomingFirstAndLeavesOutWhatIsOver() throws Exception {
        long now = 1_800_000_000_000L;
        cache("care.json",
                "{\"items\":[{\"uid\":\"c1\",\"title\":\"Later\",\"start\":\"" + iso(now + 3 * HOUR)
                        + "\",\"kind\":\"event\"},"
                        + "{\"uid\":\"c2\",\"title\":\"Sooner\",\"start\":\"" + iso(now + HOUR)
                        + "\",\"kind\":\"film\"},"
                        + "{\"uid\":\"c3\",\"title\":\"Over\",\"start\":\"" + iso(now - 5 * HOUR)
                        + "\"}]}");

        List<KapanData.Item> items = KapanData.careItems(ctx, now);

        assertEquals(2, items.size());
        assertEquals("c2", items.get(0).uid);
        assertEquals("c1", items.get(1).uid);
    }

    @Test
    public void aMarkOnThisPhoneJoinsTheCareListEvenWhenTheFeedDoesNotHaveIt() throws Exception {
        long now = 1_800_000_000_000L;
        cache("events.json",
                "{\"events\":[{\"uid\":\"e9\",\"title\":\"Marked\",\"start\":\"" + iso(now + HOUR) + "\"}]}");
        KapanData.toggleMark(ctx, "e9");

        List<KapanData.Item> items = KapanData.careItems(ctx, now);

        assertEquals(1, items.size());
        assertEquals("e9", items.get(0).uid);
        assertEquals("going (this phone)", items.get(0).role);
        assertEquals("event", items.get(0).kind);
    }

    @Test
    public void aMarkedItemTheFeedAlreadyCarriesIsNotListedTwice() throws Exception {
        long now = 1_800_000_000_000L;
        cache("care.json",
                "{\"items\":[{\"uid\":\"c1\",\"title\":\"Carried\",\"start\":\"" + iso(now + HOUR) + "\"}]}");
        cache("events.json",
                "{\"events\":[{\"uid\":\"c1\",\"title\":\"Carried\",\"start\":\"" + iso(now + HOUR) + "\"}]}");
        KapanData.toggleMark(ctx, "c1");

        assertEquals(1, KapanData.careItems(ctx, now).size());
    }

    @Test
    public void aCareItemWithoutADateIsLeftOutOfTheUpcomingList() throws Exception {
        cache("care.json", "{\"items\":[{\"uid\":\"c1\",\"title\":\"Undated\"}]}");

        assertTrue(KapanData.careItems(ctx, 1_800_000_000_000L).isEmpty());
    }

    @Test
    public void theNextCareItemCanBeAskedForOneKindOnly() throws Exception {
        long now = 1_800_000_000_000L;
        cache("care.json",
                "{\"items\":[{\"uid\":\"c1\",\"start\":\"" + iso(now + HOUR) + "\",\"kind\":\"event\"},"
                        + "{\"uid\":\"c2\",\"start\":\"" + iso(now + 2 * HOUR) + "\",\"kind\":\"film\"}]}");

        assertEquals("c2", KapanData.nextCare(ctx, "film", now).uid);
        assertEquals("c1", KapanData.nextCare(ctx, null, now).uid);
        assertNull(KapanData.nextCare(ctx, "series", now));
    }

    @Test
    public void aConditionalAskNeedsACopyToFallBackOn() {
        assertNull("nothing cached, nothing to ask conditionally", KapanData.conditional("etag", "date", false));
        assertNull("a copy with no headers to offer", KapanData.conditional("", "", true));
        assertNull("no etag and no date", KapanData.conditional(null, null, true));
        assertEquals("If-None-Match", KapanData.conditional("etag", "date", true)[0]);
        assertEquals("If-Modified-Since", KapanData.conditional("", "date", true)[0]);
    }

    @Test
    public void anEventWithAnUnreadableDateIsUndatedRatherThanDropped() throws Exception {
        cache("events.json",
                "{\"events\":[{\"uid\":\"e1\",\"title\":\"Bad date\",\"start\":\"not-a-date\"}]}");

        KapanData.Item it = KapanData.items(ctx, KapanData.AUD_DEVELOPERS).get(0);

        assertEquals("an unreadable date reads as no date", 0L, it.start);
        assertEquals("", it.when);
    }

    @Test
    public void anOrganizerThatIsTheWordNullIsNotATag() throws Exception {
        cache("events.json",
                "{\"events\":[{\"uid\":\"e1\",\"organizer\":\"null\",\"source\":\"luma\"}]}");

        assertEquals("luma", KapanData.items(ctx, KapanData.AUD_DEVELOPERS).get(0).tags);
    }

    @Test
    public void aDateOnlyCareItemKeepsItsWindowForMostOfADay() throws Exception {
        long now = 1_800_000_000_000L;
        cache("care.json",
                "{\"items\":[{\"uid\":\"c1\",\"start\":\"" + iso(now - 5 * HOUR)
                        + "\",\"date_only\":true}]}");

        assertEquals("a date-only item is still on today after five hours", 1,
                KapanData.careItems(ctx, now).size());
    }

    @Test
    public void anItemWithAnEndTimeIsUpUntilThatEnd() throws Exception {
        long now = 1_800_000_000_000L;
        cache("care.json",
                "{\"items\":[{\"uid\":\"c1\",\"start\":\"" + iso(now - 5 * HOUR)
                        + "\",\"end\":\"" + iso(now + 5 * HOUR) + "\"}]}");

        assertEquals("an end time extends the window", 1, KapanData.careItems(ctx, now).size());
    }

    @Test
    public void anEventsFileAloneIsACache() throws Exception {
        cache("events.json", "{\"events\":[]}");

        assertTrue(KapanData.hasCache(ctx));
        assertFalse("but not a care cache", KapanData.hasCareCache(ctx));
    }

    @Test
    public void theNextAnywhereCanComeFromTheEventsListingToo() throws Exception {
        long now = 1_800_000_000_000L;
        cache("events.json", "{\"events\":[{\"uid\":\"e\",\"start\":\"" + iso(now + HOUR) + "\"}]}");
        cache("films.json", "{\"films\":[{\"uid\":\"f\",\"start\":\"" + iso(now + 2 * HOUR) + "\"}]}");

        assertEquals("e", KapanData.nextAny(ctx, now).uid);
    }

    @Test
    public void aBrokenCareCacheStillLetsTheMarksThrough() throws Exception {
        long now = 1_800_000_000_000L;
        cache("care.json", "not json");
        cache("events.json",
                "{\"events\":[{\"uid\":\"e1\",\"title\":\"Marked\",\"start\":\"" + iso(now + HOUR) + "\"}]}");
        KapanData.toggleMark(ctx, "e1");

        List<KapanData.Item> items = KapanData.careItems(ctx, now);

        assertEquals("the mark still counts", 1, items.size());
        assertEquals("e1", items.get(0).uid);
    }

    @Test
    public void aMarkedFilmIsListedAsAFilm() throws Exception {
        long now = 1_800_000_000_000L;
        cache("films.json",
                "{\"films\":[{\"uid\":\"f1\",\"title\":\"Marked film\",\"start\":\""
                        + iso(now + HOUR) + "\"}]}");
        KapanData.toggleMark(ctx, "f1");

        assertEquals("film", KapanData.careItems(ctx, now).get(0).kind);
        assertEquals("going (this phone)", KapanData.careItems(ctx, now).get(0).role);
    }

    @Test
    public void aFeedEntryWithNoIdIsNeverPulledInByAMark() throws Exception {
        long now = 1_800_000_000_000L;
        cache("events.json",
                "{\"events\":[{\"title\":\"No id at all\",\"start\":\"" + iso(now + HOUR) + "\"}]}");
        KapanData.toggleMark(ctx, "e1");

        assertTrue("an entry with no id cannot be the one that was marked",
                KapanData.careItems(ctx, now).isEmpty());
    }

    @Test
    public void anUnmarkedItemIsNotPulledIntoTheCareList() throws Exception {
        long now = 1_800_000_000_000L;
        cache("events.json",
                "{\"events\":[{\"uid\":\"e1\",\"start\":\"" + iso(now + HOUR) + "\"}]}");
        KapanData.toggleMark(ctx, "other");

        assertTrue("only marked items join", KapanData.careItems(ctx, now).isEmpty());
    }

    @Test
    public void aCareItemThatHasStartedIsNotTheNextOne() throws Exception {
        long now = 1_800_000_000_000L;
        cache("care.json",
                "{\"items\":[{\"uid\":\"c1\",\"start\":\"" + iso(now - HOUR) + "\",\"kind\":\"event\"}]}");

        assertNull(KapanData.nextCare(ctx, null, now));
    }

    @Test
    public void theNextCareItemPrefersTheSoonerOneOfTheSameKind() throws Exception {
        long now = 1_800_000_000_000L;
        cache("care.json",
                "{\"items\":[{\"uid\":\"late\",\"start\":\"" + iso(now + 3 * HOUR) + "\",\"kind\":\"event\"},"
                        + "{\"uid\":\"soon\",\"start\":\"" + iso(now + HOUR) + "\",\"kind\":\"event\"}]}");

        assertEquals("soon", KapanData.nextCare(ctx, "event", now).uid);
    }

    @Test
    public void aDateWithNoMillisecondsIsStillRead() throws Exception {
        cache("events.json",
                "{\"events\":[{\"uid\":\"e1\",\"start\":\"2027-01-02T03:04:05Z\"}]}");

        assertTrue("the second accepted form is read",
                KapanData.items(ctx, KapanData.AUD_DEVELOPERS).get(0).start > 0);
    }

    @Test
    public void aMissingDateIsNoDate() throws Exception {
        cache("events.json", "{\"events\":[{\"uid\":\"e1\"}]}");

        assertEquals(0L, KapanData.items(ctx, KapanData.AUD_DEVELOPERS).get(0).start);
    }

    @Test
    public void anEmptyDateStringIsNoDate() throws Exception {
        cache("events.json", "{\"events\":[{\"uid\":\"e1\",\"start\":\"\"}]}");

        assertEquals(0L, KapanData.items(ctx, KapanData.AUD_DEVELOPERS).get(0).start);
    }

    @Test
    public void anUndatedItemIsNeverTheNextOne() throws Exception {
        long now = 1_800_000_000_000L;
        cache("events.json",
                "{\"events\":[{\"uid\":\"undated\"},"
                        + "{\"uid\":\"later\",\"start\":\"" + iso(now + HOUR) + "\"}]}");

        assertEquals("later", KapanData.next(ctx, KapanData.AUD_DEVELOPERS, now).uid);
    }

    @Test
    public void theNextCareItemSkipsTheOtherKindsAndTheLaterOnes() throws Exception {
        long now = 1_800_000_000_000L;
        cache("care.json",
                "{\"items\":[{\"uid\":\"event\",\"start\":\"" + iso(now + HOUR) + "\",\"kind\":\"event\"},"
                        + "{\"uid\":\"film-late\",\"start\":\"" + iso(now + 3 * HOUR) + "\",\"kind\":\"film\"},"
                        + "{\"uid\":\"film-soon\",\"start\":\"" + iso(now + 2 * HOUR) + "\",\"kind\":\"film\"}]}");

        assertEquals("film-soon", KapanData.nextCare(ctx, "film", now).uid);
        assertEquals("event", KapanData.nextCare(ctx, null, now).uid);
    }

    @Test
    public void anEventListedLaterFirstStillFindsTheSoonerOne() throws Exception {
        long now = 1_800_000_000_000L;
        cache("events.json",
                "{\"events\":[{\"uid\":\"later\",\"start\":\"" + iso(now + 3 * HOUR) + "\"},"
                        + "{\"uid\":\"sooner\",\"start\":\"" + iso(now + HOUR) + "\"}]}");

        assertEquals("sooner", KapanData.next(ctx, KapanData.AUD_DEVELOPERS, now).uid);
    }

    @Test
    public void aCareItemWithNoUidIsStillListed() throws Exception {
        long now = 1_800_000_000_000L;
        cache("care.json",
                "{\"items\":[{\"title\":\"No uid here\",\"start\":\"" + iso(now + HOUR) + "\"}]}");

        List<KapanData.Item> items = KapanData.careItems(ctx, now);

        assertEquals(1, items.size());
        assertEquals("", items.get(0).uid);
    }
}
