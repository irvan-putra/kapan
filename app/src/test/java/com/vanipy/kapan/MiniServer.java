package com.vanipy.kapan;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * A tiny HTTP server for the download path.
 *
 * <p>The JDK's own server is not on the Android classpath, and a mocked connection would not prove
 * that real HTTP goes through the real code, so this speaks just enough of the protocol: a status
 * line, the two headers the app reads, a length and a body.
 */
final class MiniServer implements AutoCloseable {

    private final ServerSocket socket;
    private final Thread thread;

    volatile int eventsStatus = 200;
    volatile String eventsBody = "{\"events\":[]}";
    volatile String eventsEtag = "\"v1\"";
    volatile boolean filmsBroken = false;

    MiniServer() throws IOException {
        socket = new ServerSocket(0, 0, InetAddress.getByName("127.0.0.1"));
        thread = new Thread(this::serve);
        thread.setDaemon(true);
        thread.start();
    }

    String url(String path) {
        return "http://127.0.0.1:" + socket.getLocalPort() + "/" + path;
    }

    private void serve() {
        while (!socket.isClosed()) {
            try (Socket s = socket.accept()) {
                BufferedReader in =
                        new BufferedReader(
                                new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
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
                        write(out, 200, "OK", null, "{\"films\":[]}".getBytes(StandardCharsets.UTF_8));
                    }
                } else {
                    write(out, 200, "OK", null, "{\"items\":[]}".getBytes(StandardCharsets.UTF_8));
                }
                out.flush();
            } catch (IOException ignored) {
                // closed at the end of the test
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

    @Override
    public void close() throws IOException {
        socket.close();
    }
}
