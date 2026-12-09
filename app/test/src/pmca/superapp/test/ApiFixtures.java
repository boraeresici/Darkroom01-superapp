package pmca.superapp.test;

import pmca.superapp.core.Pairing;
import pmca.superapp.core.RemoteApi;
import pmca.superapp.core.RemoteEvents;

import java.io.File;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.util.Random;

/**
 * Golden remote API responses (docs/specs/fixtures/api/*.json) from the real RemoteApi over FakeBackend.
 * Darkroom[01] Remote's darkroom driver is tested against these files.
 *
 *     java ... ApiFixtures <dir>            write
 *     java ... ApiFixtures --check <dir>    exit 1 when a file differs (test/run.sh)
 */
public final class ApiFixtures {
    private static final Charset UTF8 = Charset.forName("UTF-8");

    public static void main(String[] a) throws Exception {
        boolean check = a.length > 0 && a[0].equals("--check");
        File dir = new File(a[a.length - 1]);
        FakeBackend cam = new FakeBackend();
        Pairing pairing = new Pairing(new Random(42));
        final long[] now = {1000};
        RemoteApi api = new RemoteApi(cam, pairing, new RemoteEvents.Clock() { // virtual time: a long-poll does not sleep
            public long now() { return now[0]; }

            public void park(Object lock, long ms) { now[0] += ms; }
        });
        String code = pairing.newCode(0);
        StringBuilder bad = new StringBuilder();
        bad.append(out(dir, check, "system", api, "GET", "/api/system", null, null, null));
        bad.append(out(dir, check, "unauthorized", api, "GET", "/api/status", null, null, null));
        bad.append(out(dir, check, "pair", api, "POST", "/api/pair", null, "code=" + code, null));
        String auth = "Bearer " + pairing.lastToken();
        bad.append(out(dir, check, "status", api, "GET", "/api/status", null, null, auth));
        bad.append(out(dir, check, "props", api, "GET", "/api/props", null, null, auth));
        bad.append(out(dir, check, "set", api, "POST", "/api/set", null,
                "iso-sensitivity=800;contrast=0;color-mode=velvet;storage-fmt=jpeg;whitebalance=daylight", auth));
        bad.append(out(dir, check, "profiles", api, "GET", "/api/profiles", null, null, auth));
        bad.append(out(dir, check, "rolls", api, "GET", "/api/rolls", null, null, auth));
        bad.append(out(dir, check, "contents", api, "GET", "/api/contents", null, null, auth));
        bad.append(out(dir, check, "contents-since-5", api, "GET", "/api/contents", "since=5", null, auth));
        bad.append(out(dir, check, "capture", api, "POST", "/api/action", null, "capture", auth));
        bad.append(out(dir, check, "status-after-capture", api, "GET", "/api/status", null, null, auth));
        bad.append(out(dir, check, "not-found", api, "POST", "/api/format", null, null, auth));
        bad.append(out(dir, check, "recipe-apply", api, "POST", "/api/recipe/apply", null, "name=Portrait, warm", auth));
        bad.append(out(dir, check, "recipe-apply-unknown", api, "POST", "/api/recipe/apply", null, "name=Velvia", auth));
        bad.append(out(dir, check, "thumb", api, "GET", "/api/thumb", "file=101MSDCF/DSC00001", null, auth));
        bad.append(out(dir, check, "thumb-none", api, "GET", "/api/thumb", "file=101MSDCF/DSC00002", null, auth));
        bad.append(out(dir, check, "thumb-bad-name", api, "GET", "/api/thumb", "file=../DARKROOM/ROLL", null, auth));
        cam.setBattery(9);
        bad.append(out(dir, check, "events", api, "GET", "/api/events", "since=0", null, auth));
        long last = cam.events.last();
        bad.append(out(dir, check, "events-wait", api, "GET", "/api/events", "since=" + last + "&wait=5000", null, auth));
        bad.append(out(dir, check, "events-ahead", api, "GET", "/api/events", "since=" + (last + 100), null, auth));
        if (bad.length() > 0) {
            System.err.println("docs/specs/fixtures/api differs from ApiFixtures:" + bad + " (run app/test/sim.sh --fixtures)");
            System.exit(1);
        }
        System.out.println("api fixtures " + (check ? "check ok" : "written to " + dir));
    }

    /**
     * One exchange as {"method","path","query","body","auth","status","response":<raw JSON>}. A binary answer
     * has {"content_type","response_base64"} instead of "response".
     */
    private static String out(File dir, boolean check, String name, RemoteApi api, String method, String path, String query,
                              String body, String auth) throws Exception {
        RemoteApi.Response r = api.handle(method, path, query, body, auth, 1000);
        java.util.Map<String, Object> req = new java.util.LinkedHashMap<String, Object>();
        req.put("method", method);
        req.put("path", path);
        req.put("query", query);
        req.put("body", body);
        req.put("auth", auth != null);
        req.put("status", r.status);
        String head = pmca.superapp.core.Json.write(req);
        String text = head.substring(0, head.length() - 1) + (r.body != null ? ",\"response\":" + r.body
                : ",\"content_type\":\"" + r.contentType + "\",\"response_base64\":\"" + java.util.Base64.getEncoder().encodeToString(r.data) + "\"") + "}\n";
        File f = new File(dir, name + ".json");
        if (check) {
            String have = f.isFile() ? new String(Files.readAllBytes(f.toPath()), UTF8) : "";
            return have.equals(text) ? "" : " " + f.getName();
        }
        dir.mkdirs();
        Files.write(f.toPath(), text.getBytes(UTF8));
        return "";
    }
}
