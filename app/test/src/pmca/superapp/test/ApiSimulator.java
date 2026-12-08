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
 * Darkroom[01] Remote can be developed against it without a camera (prd/04 R3).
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
                synchronized (api) {
                    r = api.handle(ex.getRequestMethod(), ex.getRequestURI().getPath(), ex.getRequestURI().getRawQuery(), body,
                            ex.getRequestHeaders().getFirst("Authorization"), System.currentTimeMillis());
                }
                byte[] out = r.body.getBytes(utf8);
                ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
                ex.sendResponseHeaders(r.status, out.length);
                try (OutputStream os = ex.getResponseBody()) { os.write(out); }
            } finally {
                ex.close();
            }
        });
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
