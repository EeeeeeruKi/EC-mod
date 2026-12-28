package com.eeeeeeruki.claudeupdater.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Small HTTP client on HttpURLConnection, so the same code runs on every game version, including the Java 8 ones
 * (java.net.http only exists from Java 11). Follows redirects, also from one host to another (GitHub and Modrinth
 * send downloads on to their CDN).
 */
public final class Http {
    private Http() {
    }

    /** An open response: read {@link #body} and close it. */
    public static final class Response implements AutoCloseable {
        public final int status;
        public final InputStream body;
        private final HttpURLConnection conn;

        Response(int status, InputStream body, HttpURLConnection conn) {
            this.status = status;
            this.body = body;
            this.conn = conn;
        }

        public String text() throws IOException {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16 * 1024];
            int n;
            while ((n = body.read(buf)) > 0) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }

        @Override
        public void close() {
            try {
                if (body != null) body.close();
            } catch (IOException ignored) {
            }
            conn.disconnect();
        }
    }

    /**
     * Sends a GET request.
     *
     * @param timeoutSeconds connect timeout; reading waits up to four times as long (downloads can be large)
     */
    public static Response get(String url, String userAgent, int timeoutSeconds) throws IOException {
        String current = url;
        for (int hops = 0; hops < 8; hops++) {
            HttpURLConnection c = (HttpURLConnection) new URL(current).openConnection();
            c.setInstanceFollowRedirects(false); // done here, so https -> https on another host works too
            c.setConnectTimeout(timeoutSeconds * 1000);
            c.setReadTimeout(timeoutSeconds * 4000);
            c.setRequestProperty("User-Agent", userAgent);
            c.setRequestProperty("Cache-Control", "no-cache");
            c.setRequestProperty("Accept-Encoding", "identity");
            int status = c.getResponseCode();
            if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                String next = c.getHeaderField("Location");
                c.disconnect();
                if (next == null) throw new IOException("HTTP " + status + Lang.t("（転送先がありません）", " (redirect without a target)"));
                current = new URL(new URL(current), next).toString();
                continue;
            }
            InputStream in = status >= 400 ? c.getErrorStream() : c.getInputStream();
            if (in == null) in = new java.io.ByteArrayInputStream(new byte[0]);
            return new Response(status, in, c);
        }
        throw new IOException(Lang.t("転送が多すぎます: ", "Too many redirects: ") + url);
    }

    /** GET and read the whole body as UTF-8 text. */
    public static String getText(String url, String userAgent, int timeoutSeconds, int[] status) throws IOException {
        try (Response r = get(url, userAgent, timeoutSeconds)) {
            status[0] = r.status;
            return r.text();
        }
    }
}
