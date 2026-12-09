package pmca.superapp.test;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import pmca.superapp.core.Pairing;
import pmca.superapp.core.RemoteApi;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.Charset;
import java.security.SecureRandom;

/**
 * The camera's remote API on a laptop: RemoteApi over FakeBackend behind the JDK HTTP server, so
 * Darkroom[01] Remote can be developed against it without a camera. HttpServer's default executor runs one
 * exchange at a time, so the server gets a small thread pool: an /api/events long-poll must not block a capture.
 *
 *     app/test/sim.sh [port]      prints the pairing code, serves until Ctrl-C
 */
public final class ApiSimulator {
    public static void main(String[] a) throws Exception {
        int port = a.length > 0 ? Integer.parseInt(a[0]) : 8080;
        Pairing pairing = new Pairing(new SecureRandom());
        final RemoteApi api = new RemoteApi(new FakeBackend(), pairing);
        final Charset utf8 = Charset.forName("UTF-8");
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.createContext("/", (HttpExchange ex) -> {
            try {
                String body = read(ex.getRequestBody(), utf8);
                RemoteApi.Response r;
                String path = ex.getRequestURI().getPath(), query = ex.getRequestURI().getRawQuery();
                String auth = ex.getRequestHeaders().getFirst("Authorization");
                if (path.startsWith("/api/events")) {
                    // A long-poll waits on the event log, not on the API lock, so a capture can wake it.
                    r = api.handle(ex.getRequestMethod(), path, query, body, auth, System.currentTimeMillis());
                } else {
                    synchronized (api) {
                        r = api.handle(ex.getRequestMethod(), path, query, body, auth, System.currentTimeMillis());
                    }
                }
                byte[] out = r.bytes();
                ex.getResponseHeaders().set("Content-Type", r.contentType);
                ex.sendResponseHeaders(r.status, out.length);
                try (OutputStream os = ex.getResponseBody()) { os.write(out); }
            } finally {
                ex.close();
            }
        });
        server.setExecutor(java.util.concurrent.Executors.newFixedThreadPool(8));
        server.start();
        System.out.println("Darkroom[01] API simulator on http://127.0.0.1:" + port + "  pairing code: " + pairing.newCode(System.currentTimeMillis()));
        System.out.println(RemoteApi.beacon("ILCE-6500", "0.0.0-sim", port));
    }

    private static String read(InputStream in, Charset cs) throws java.io.IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) {
            b.write(buf, 0, n);
            if (b.size() > 64 * 1024) break;
        }
        return new String(b.toByteArray(), cs);
    }
}
