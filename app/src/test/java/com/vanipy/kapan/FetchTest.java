package com.vanipy.kapan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

/** The download path, against a server the test runs itself. */
@RunWith(RobolectricTestRunner.class)
public class FetchTest {

    private Context ctx;
    private ServerSocket server;
    private Thread serverThread;
    private final AtomicInteger eventsHits = new AtomicInteger();
    private volatile int eventsStatus = 200;
    private volatile String eventsBody = "{\"events\":[]}";
    private volatile String eventsEtag = "\"v1\"";
    private volatile boolean filmsBroken = false;

    @Before
    public void setUp() throws Exception {
        ctx = RuntimeEnvironment.getApplication();
        for (String n : new String[] {"events.json", "films.json", "care.json"}) {
            new File(ctx.getFilesDir(), n).delete();
        }
        ctx.getSharedPreferences("kapan", Context.MODE_PRIVATE).edit().clear().commit();

        // A socket server rather than a mock connection: the download path is exercised against
        // real HTTP, and the JDK's own http server is not on the Android classpath.
        server = new ServerSocket(0, 0, java.net.InetAddress.getByName("127.0.0.1"));
        serverThread = new Thread(this::serve);
        serverThread.setDaemon(true);
        serverThread.start();
        String base = "http://127.0.0.1:" + server.getLocalPort() + "/";
        KapanData.EVENTS_URL = base + "events.json";
        KapanData.FILMS_URL = base + "films.json";
        KapanData.CARE_URL = base + "care.json";
    }

    @After
    public void tearDown() throws Exception {
        server.close();
        KapanData.EVENTS_URL = "https://vanipy.com/kapan/events.json";
        KapanData.FILMS_URL = "https://vanipy.com/kapan/films.json";
        KapanData.CARE_URL = "https://vanipy.com/kapan/care.json";
    }

    private void serve() {
        while (!server.isClosed()) {
            try (Socket s = server.accept()) {
                BufferedReader in =
                        new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                String path = null;
                String ifNoneMatch = null;
                String line;
                while ((line = in.readLine()) != null && !line.isEmpty()) {
                    if (line.startsWith("GET ")) path = line.split(" ")[1];
                    if (line.toLowerCase().startsWith("if-none-match:")) {
                        ifNoneMatch = line.substring(line.indexOf(':') + 1).trim();
                    }
                }
                OutputStream out = s.getOutputStream();
                if (path != null && path.startsWith("/events.json")) {
                    eventsHits.incrementAndGet();
                    if (eventsStatus == 304 && eventsEtag.equals(ifNoneMatch)) {
                        write(out, 304, "Not Modified", eventsEtag, null);
                    } else if (eventsStatus != 200) {
                        write(out, eventsStatus, "Error", null, null);
                    } else {
                        write(out, 200, "OK", eventsEtag,
                                eventsBody.getBytes(StandardCharsets.UTF_8));
                    }
                } else if (path != null && path.startsWith("/films.json")) {
                    if (filmsBroken) {
                        write(out, 500, "Error", null, null);
                    } else {
                        write(out, 200, "OK", null,
                                "{\"films\":[]}".getBytes(StandardCharsets.UTF_8));
                    }
                } else {
                    write(out, 200, "OK", null, "{\"items\":[]}".getBytes(StandardCharsets.UTF_8));
                }
                out.flush();
            } catch (IOException ignored) {
                // the server is closed at the end of the test
            }
        }
    }

    private static void write(OutputStream out, int code, String reason, String etag, byte[] body)
            throws IOException {
        StringBuilder head = new StringBuilder("HTTP/1.1 " + code + " " + reason + "\r\n");
        head.append("Connection: close\r\n");
        if (etag != null) head.append("ETag: ").append(etag).append("\r\n");
        head.append("Last-Modified: Wed, 17 Dec 2026 09:00:00 GMT\r\n");
        head.append("Content-Length: ").append(body == null ? 0 : body.length).append("\r\n\r\n");
        out.write(head.toString().getBytes(StandardCharsets.UTF_8));
        if (body != null) out.write(body);
    }

    @Test
    public void aGoodFetchWritesBothListingsAndRemembersWhenItRan() {
        assertNull("nothing went wrong", KapanData.fetch(ctx));

        assertTrue(new File(ctx.getFilesDir(), "events.json").isFile());
        assertTrue(new File(ctx.getFilesDir(), "films.json").isFile());
        assertTrue("the care feed comes too", new File(ctx.getFilesDir(), "care.json").isFile());
        assertTrue("and the fetch is dated", KapanData.lastFetched(ctx) > 0);
    }

    @Test
    public void aSecondFetchAsksConditionallyAndKeepsTheCacheOnNotModified() throws Exception {
        assertNull(KapanData.fetch(ctx));
        byte[] first = java.nio.file.Files.readAllBytes(new File(ctx.getFilesDir(), "events.json").toPath());
        eventsStatus = 304;

        assertNull("a 304 is a success, not a failure", KapanData.fetch(ctx));

        assertArrayEqualsBytes(first);
        assertTrue("the cached copy was kept", KapanData.lastFetched(ctx) > 0);
    }

    private void assertArrayEqualsBytes(byte[] first) throws Exception {
        byte[] second =
                java.nio.file.Files.readAllBytes(new File(ctx.getFilesDir(), "events.json").toPath());
        org.junit.Assert.assertArrayEquals(first, second);
    }

    @Test
    public void aListingThatAnswersWithAnErrorIsReportedAndTheOtherOneStillLands() {
        filmsBroken = true;

        assertEquals("http 500", KapanData.fetch(ctx));

        assertTrue("the listing that worked is still written",
                new File(ctx.getFilesDir(), "events.json").isFile());
    }

    @Test
    public void a304WithNoCachedCopyIsNotMistakenForSuccess() throws Exception {
        eventsStatus = 304;

        String err = KapanData.fetch(ctx);

        assertNotNull("without a copy there is nothing to keep", err);
        assertFalse(new File(ctx.getFilesDir(), "events.json").isFile());
    }

    @Test
    public void aServerThatIsNotThereIsReportedByItsOwnName() throws Exception {
        server.close();

        String err = KapanData.fetch(ctx);

        assertNotNull("a connection that cannot be made is an error", err);
        assertTrue("and it names what went wrong: " + err, err.toLowerCase().contains("connect"));
    }

    @Test
    public void aCachedCopyWithNoBytesIsNotACopyToFallBackOn() throws Exception {
        // An empty file: there is a name on disk but nothing to keep.
        new File(ctx.getFilesDir(), "events.json").createNewFile();

        assertNull("a good fetch still lands", KapanData.fetch(ctx));
        assertTrue(new File(ctx.getFilesDir(), "events.json").length() > 0);
    }

    @Test
    public void aUrlThatCannotEvenBeOpenedIsReported() {
        KapanData.EVENTS_URL = "not a url at all";

        String err = KapanData.fetch(ctx);

        assertNotNull("a URL that cannot be opened is an error", err);
    }
}
