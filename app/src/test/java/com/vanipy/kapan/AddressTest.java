package com.vanipy.kapan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;
import android.widget.Button;
import android.widget.EditText;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowToast;

import java.io.File;

/**
 * The listings address: kapan's own site by default, a friend's fork when they set one, and a
 * bad address that says so rather than leaving the app reading nothing.
 */
@RunWith(RobolectricTestRunner.class)
public class AddressTest {

    private Context ctx;
    private String events;
    private String films;
    private String care;

    @Before
    public void setUp() {
        ctx = RuntimeEnvironment.getApplication();
        events = KapanData.EVENTS_URL;
        films = KapanData.FILMS_URL;
        care = KapanData.CARE_URL;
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
        KapanData.EVENTS_URL = events;
        KapanData.FILMS_URL = films;
        KapanData.CARE_URL = care;
    }

    @Test
    public void theDefaultIsKapansOwnSiteAndItChangesNothing() {
        assertEquals("https://vanipy.com/kapan", KapanData.base(ctx));
        assertEquals("https://vanipy.com/kapan", KapanData.normalise(""));
        assertEquals("https://vanipy.com/kapan", KapanData.normalise(null));
        // applying the default leaves the addresses in place, which is what keeps the compiled-in
        // ones (and every test that points them elsewhere) untouched
        KapanData.applyBase(KapanData.DEFAULT_BASE);
        assertEquals("http://127.0.0.1:1/events.json", KapanData.EVENTS_URL);
    }

    @Test
    public void anAddressIsTrimmedAndItsTrailingSlashDoesNotMatter() {
        assertEquals("https://example.org/kapan",
                KapanData.normalise("  https://example.org/kapan/  "));
        assertEquals("http://example.org", KapanData.normalise("http://example.org//"));
    }

    @Test
    public void anAddressThatIsNotReadableIsRefused() {
        for (String bad : new String[] {"example.org/kapan", "ftp://example.org", "https://",
                "http://"}) {
            try {
                KapanData.normalise(bad);
                fail("accepted an address this app cannot read: " + bad);
            } catch (IllegalArgumentException expected) {
                assertNotNull(expected.getMessage());
            }
        }
    }

    @Test
    public void aFriendsAddressPointsAllThreeListingsAtTheirSite() {
        String used = KapanData.setBase(ctx, "https://friend.example/kapan/");

        assertEquals("https://friend.example/kapan", used);
        assertEquals(used, KapanData.base(ctx));
        assertEquals("https://friend.example/kapan/events.json", KapanData.EVENTS_URL);
        assertEquals("https://friend.example/kapan/films.json", KapanData.FILMS_URL);
        assertEquals("https://friend.example/kapan/care.json", KapanData.CARE_URL);

        // a later screen open applies it again without a restart
        KapanData.EVENTS_URL = "http://127.0.0.1:1/events.json";
        KapanData.useOwnBase(ctx);
        assertEquals("https://friend.example/kapan/events.json", KapanData.EVENTS_URL);
    }

    @Test
    public void clearingTheAddressGoesBackToKapansOwn() {
        KapanData.setBase(ctx, "https://friend.example/kapan");
        assertEquals("https://friend.example/kapan", KapanData.base(ctx));
        KapanData.setBase(ctx, "");
        assertEquals(KapanData.DEFAULT_BASE, KapanData.base(ctx));
    }

    @Test
    public void theScreenShowsTheAddressItIsReadingAndCanChangeIt() {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        EditText field = find(activity.getWindow().getDecorView(), EditText.class);
        assertNotNull("the address is on the screen", field);
        assertEquals(KapanData.DEFAULT_BASE, field.getText().toString());

        field.setText("https://friend.example/kapan");
        use(activity).performClick();
        assertEquals("https://friend.example/kapan", KapanData.base(ctx));
        assertTrue(ShadowToast.getTextOfLatestToast().contains("friend.example"));
    }

    @Test
    public void aBadAddressSaysSoAndKeepsTheOneInUse() {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        String before = KapanData.base(ctx);

        find(activity.getWindow().getDecorView(), EditText.class).setText("friend.example/kapan");
        use(activity).performClick();

        assertEquals("the previous address is still the one in use", before, KapanData.base(ctx));
        assertNotEquals("https://friend.example/kapan", KapanData.base(ctx));
        assertTrue(ShadowToast.getTextOfLatestToast().contains("http://"));
    }

    /** The button beside the field, the way a reader would use it. */
    private static Button use(MainActivity activity) {
        return find(activity.getWindow().getDecorView(), Button.class, "use this address");
    }

    private static Button find(android.view.View root, Class<Button> type, String text) {
        if (root instanceof Button && text.contentEquals(((Button) root).getText())) {
            return (Button) root;
        }
        if (root instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                Button b = find(g.getChildAt(i), type, text);
                if (b != null) return b;
            }
        }
        return null;
    }

    private static <T extends android.view.View> T find(android.view.View root, Class<T> type) {
        if (type.isInstance(root)) return type.cast(root);
        if (root instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                T found = find(g.getChildAt(i), type);
                if (found != null) return found;
            }
        }
        return null;
    }
}
