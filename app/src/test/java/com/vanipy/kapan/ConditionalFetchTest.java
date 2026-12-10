package com.vanipy.kapan;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

/**
 * The download asks the host "still the same?" only when it can do something
 * with a 304. The ETag wins when there is one, the date is the fallback, and
 * without a cached copy nothing is asked at all - a 304 with no local file
 * would otherwise look like a successful download of nothing.
 */
public class ConditionalFetchTest {

    @Test
    public void etagWinsWhenBothAreKnown() {
        assertArrayEquals(new String[]{"If-None-Match", "\"5f2c\""},
                KapanData.conditional("\"5f2c\"", "Tue, 01 Dec 2026 00:00:00 GMT", true));
    }

    @Test
    public void dateIsUsedWithoutAnEtag() {
        assertArrayEquals(new String[]{"If-Modified-Since", "Tue, 01 Dec 2026 00:00:00 GMT"},
                KapanData.conditional("", "Tue, 01 Dec 2026 00:00:00 GMT", true));
    }

    @Test
    public void nothingIsAskedWithoutACachedCopy() {
        assertNull(KapanData.conditional("\"5f2c\"", "Tue, 01 Dec 2026 00:00:00 GMT", false));
    }

    @Test
    public void nothingIsAskedWhenTheHostGaveNoValidator() {
        assertNull(KapanData.conditional("", "", true));
        assertNull(KapanData.conditional(null, null, true));
    }
}
