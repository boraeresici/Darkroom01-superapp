package pmca.superapp.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The remote API (docs/specs/remote-api.md; prd/07 G7, prd/10 D-1) as a pure function: request in,
 * status + JSON out. The camera side is a {@link Backend}; the HTTP server (NanoHTTPD on the camera, the
 * JDK server in the JVM simulator) only moves bytes. No format, delete, firmware or free method call
 * exists here, and /api/set only takes SettingsPack keys. Plain JVM, unit-tested.
 */
public final class RemoteApi {
    public static final int API = 1, MAX_ITEMS = 500;
    /** Longest /api/events wait; NanoHTTPD keeps one thread per open request. */
    public static final long MAX_WAIT_MS = 25000;
    public static final String[] CAPS = {"status", "props", "set", "capture", "profiles", "rolls", "contents",
            "thumb", "recipe_apply", "events"};
    /** "100MSDCF/DSC01234": DCF folder (3 digits + 5 characters) and file (4 characters + 4 digits). */
    private static final java.util.regex.Pattern DCF = java.util.regex.Pattern.compile("[1-9][0-9]{2}[A-Za-z0-9_]{5}/[A-Za-z0-9_]{4}[0-9]{4}");

    /** What the API reads and does on the camera. */
    public interface Backend {
        String model();
        String version();
        String mode();
        /** 0…100, -1 unknown. */
        int battery();
        /** Camera parameters, flattened (all keys; the API filters). */
        Map<String, String> current();
        /** Allowed values of a key, null = not known (any value). */
        String[] allowed(String key);
        /** Writes in the given order; returns the keys that were written. */
        List<String> write(Map<String, String> plan);
        boolean capture();
        List<ProfileStore.Profile> profiles();
        /** null = no open roll. */
        Roll openRoll();
        /** DARKROOM/ROLLS.CSV lines, header included (empty when there is none). */
        List<String> rollsCsv();
        /** Card index rows. */
        List<CardIndex.Entry> entries();
        /** The picture's thumbnail as JPEG bytes (EmbeddedJpeg.smallest of its RAW, else its JPEG); null = none. */
        byte[] thumb(String dcfName);
        /** The event log the camera side adds to (prop, shot, contents_changed, roll, warn). */
        RemoteEvents events();
    }

    public static final class Response {
        public static final String JSON = "application/json; charset=utf-8", JPEG = "image/jpeg";
        public final int status;
        /** JSON text; null for a binary answer (see data). */
        public final String body;
        public final String contentType;
        /** Bytes of a binary answer; null for JSON. */
        public final byte[] data;

        Response(int status, Object json) {
            this.status = status;
            this.body = Json.write(json);
            this.contentType = JSON;
            this.data = null;
        }

        Response(String contentType, byte[] data) {
            this.status = 200;
            this.body = null;
            this.contentType = contentType;
            this.data = data;
        }

        /** What goes on the wire. */
        public byte[] bytes() {
            if (data != null) return data;
            try {
                return body.getBytes("UTF-8");
            } catch (java.io.UnsupportedEncodingException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    private final Backend cam;
    private final Pairing pairing;
    private final RemoteEvents.Clock clock;

    public RemoteApi(Backend cam, Pairing pairing) {
        this(cam, pairing, RemoteEvents.SYSTEM);
    }

    /** clock: how /api/events waits (virtual in tests). */
    public RemoteApi(Backend cam, Pairing pairing, RemoteEvents.Clock clock) {
        this.cam = cam;
        this.pairing = pairing;
        this.clock = clock;
    }

    /** The discovery broadcast payload. */
    public static String beacon(String model, String version, int port) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("darkroom", API);
        m.put("port", port);
        m.put("model", model);
        m.put("ver", version);
        return Json.write(m);
    }

    /**
     * One request. path without host ("/api/contents"), query without '?' (may be null), body as text,
     * auth = the Authorization header (may be null), now in ms. /api/events may block for up to its wait;
     * every other path answers at once.
     */
    public Response handle(String method, String path, String query, String body, String auth, long now) {
        String p = path == null ? "" : path;
        while (p.length() > 1 && p.endsWith("/")) p = p.substring(0, p.length() - 1);
        boolean get = "GET".equals(method), post = "POST".equals(method);
        try {
            if (p.equals("/api/system")) return get ? ok(system()) : notAllowed();
            if (p.equals("/api/pair")) return post ? pair(body, now) : notAllowed();
            if (!known(p)) return error(404, "not found");
            if (!pairing.authorized(auth)) return error(401, "pair first");
            if (p.equals("/api/status")) return get ? ok(status()) : notAllowed();
            if (p.equals("/api/props")) return get ? ok(props()) : notAllowed();
            if (p.equals("/api/set")) return post ? ok(set(body)) : notAllowed();
            if (p.equals("/api/action")) return post ? action(body) : notAllowed();
            if (p.equals("/api/profiles")) return get ? ok(profiles()) : notAllowed();
            if (p.equals("/api/rolls")) return get ? ok(rolls()) : notAllowed();
            if (p.equals("/api/recipe/apply")) return post ? apply(body) : notAllowed();
            if (p.equals("/api/thumb")) return get ? thumb(query) : notAllowed();
            if (p.equals("/api/events")) return get ? events(query) : notAllowed();
            return get ? ok(contents(query)) : notAllowed();
        } catch (RuntimeException e) {
            return error(500, "camera error");
        }
    }

    private static boolean known(String p) {
        return Arrays.asList("/api/status", "/api/props", "/api/set", "/api/action", "/api/profiles", "/api/rolls", "/api/contents",
                "/api/recipe/apply", "/api/thumb", "/api/events").contains(p);
    }

    // ---------------------------------------------------------------- endpoints

    private Map<String, Object> system() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("api", API);
        m.put("app", "darkroom01");
        m.put("ver", cam.version());
        m.put("model", cam.model());
        m.put("caps", CAPS);
        return m;
    }

    private Response pair(String body, long now) {
        String code = Flat.split(body == null ? "" : body).get("code");
        Pairing.Result r = pairing.exchange(code, now);
        switch (r.status) {
            case Pairing.OK: {
                Map<String, Object> m = new LinkedHashMap<String, Object>();
                m.put("token", r.token);
                return ok(m);
            }
            case Pairing.LOCKED: return error(429, "locked, try again in a minute");
            case Pairing.NO_CODE: return error(400, "no code on the camera screen");
            default: return error(400, "wrong code");
        }
    }

    private Map<String, Object> status() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("mode", cam.mode());
        int b = cam.battery();
        m.put("battery", b < 0 ? null : (Object) b);
        m.put("shots", cam.entries().size());
        Roll r = cam.openRoll();
        m.put("roll", r == null ? null : rollJson(r));
        return m;
    }

    private Map<String, Object> props() {
        Map<String, String> cur = cam.current();
        List<Object> list = new ArrayList<Object>();
        for (String k : SettingsPack.keys()) {
            if (!cur.containsKey(k)) continue;
            Map<String, Object> e = new LinkedHashMap<String, Object>();
            e.put("key", k);
            e.put("value", cur.get(k));
            String[] a = cam.allowed(k);
            e.put("values", a == null ? new String[0] : a);
            list.add(e);
        }
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("props", list);
        return m;
    }

    private Map<String, Object> set(String body) {
        return write(Flat.split(body == null ? "" : body), false, new LinkedHashMap<String, Object>());
    }

    /**
     * Writes like loading a settings pack (SettingsPack.plan): only keys that differ, in Flat.restoreOrder.
     * Keys off the white list or with a value outside allowed() are refused; with needPresent, so is a key the
     * body does not report (a profile load skips those). Results go into m: written, unchanged, refused.
     */
    private Map<String, Object> write(Map<String, String> want, boolean needPresent, Map<String, Object> m) {
        Map<String, String> cur = cam.current();
        List<String> keys = SettingsPack.keys(), refused = new ArrayList<String>(), unchanged = new ArrayList<String>();
        Map<String, String> diff = new LinkedHashMap<String, String>();
        for (Map.Entry<String, String> e : want.entrySet()) {
            String k = e.getKey(), v = e.getValue();
            String[] a = cam.allowed(k);
            if (!keys.contains(k) || (a != null && !Arrays.asList(a).contains(v)) || (needPresent && !cur.containsKey(k))) refused.add(k);
            else if (v.equals(cur.get(k))) unchanged.add(k);
            else diff.put(k, v);
        }
        Map<String, String> plan = new LinkedHashMap<String, String>();
        for (String k : Flat.restoreOrder(diff)) plan.put(k, diff.get(k));
        List<String> written = plan.isEmpty() ? new ArrayList<String>() : cam.write(plan);
        for (String k : plan.keySet()) if (!written.contains(k)) refused.add(k);
        m.put("written", written);
        m.put("unchanged", unchanged);
        m.put("refused", refused);
        return m;
    }

    /** Body "name=<profile>": everything after "name=" is the name, as is (a name may hold ';' or '='). */
    private Response apply(String body) {
        String b = body == null ? "" : body;
        while (b.endsWith("\n") || b.endsWith("\r")) b = b.substring(0, b.length() - 1);
        if (!b.startsWith("name=") || b.length() == 5) return error(400, "no profile name");
        String name = b.substring(5);
        for (ProfileStore.Profile pr : cam.profiles()) {
            if (!pr.name.equals(name)) continue;
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("profile", pr.name);
            return ok(write(SettingsPack.sanitize(pr.recipe.toMap()), true, m));
        }
        return error(404, "no such profile");
    }

    private Response thumb(String query) {
        String name = param(query, "file");
        if (name == null || !DCF.matcher(name).matches()) return error(400, "bad file name");
        boolean known = false;
        for (CardIndex.Entry e : cam.entries()) if (e.dcfName().equals(name)) { known = true; break; }
        if (!known) return error(404, "no such picture");
        byte[] jpeg = cam.thumb(name);
        if (jpeg == null || jpeg.length == 0) return error(404, "no thumbnail");
        return new Response(Response.JPEG, jpeg);
    }

    private Response events(String query) {
        long since = -1, wait = 0;
        try {
            String s = param(query, "since"), w = param(query, "wait");
            if (s != null) since = Long.parseLong(s);
            if (w != null) wait = Long.parseLong(w);
        } catch (NumberFormatException e) {
            return error(400, "since and wait are numbers");
        }
        if ((since < 0 && param(query, "since") != null) || wait < 0) return error(400, "since and wait are 0 or more");
        RemoteEvents.Page page = cam.events().await(since, Math.min(MAX_WAIT_MS, wait), clock);
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("events", page.events);
        m.put("cursor", page.cursor);
        m.put("reset", page.reset);
        return ok(m);
    }

    private Response action(String body) {
        String a = body == null ? "" : body.trim();
        if (!a.equals("capture")) return error(400, "unknown action");
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("ok", cam.capture());
        return ok(m);
    }

    private Map<String, Object> profiles() {
        List<Object> list = new ArrayList<Object>();
        for (ProfileStore.Profile p : cam.profiles()) {
            Map<String, Object> e = new LinkedHashMap<String, Object>();
            e.put("name", p.name);
            e.put("recipe", p.recipe.toMap());
            Map<String, Object> f = new LinkedHashMap<String, Object>();
            f.put("kind", p.meta.kind);
            f.put("iso", p.meta.iso > 0 ? (Object) p.meta.iso : null);
            f.put("frames", p.meta.frames > 0 ? (Object) p.meta.frames : null);
            f.put("process", p.meta.processOrDefault());
            f.put("tags", p.meta.tags);
            f.put("shelf", p.meta.shelf());
            e.put("film", f);
            list.add(e);
        }
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("profiles", list);
        return m;
    }

    private Map<String, Object> rolls() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        Roll open = cam.openRoll();
        m.put("open", open == null ? null : rollJson(open));
        List<Object> done = new ArrayList<Object>();
        List<String> lines = cam.rollsCsv();
        if (!lines.isEmpty()) {
            String[] head = FrameNotes.splitCsv(lines.get(0));
            for (int i = 1; i < lines.size(); i++) {
                if (lines.get(i).trim().length() == 0) continue;
                String[] f = FrameNotes.splitCsv(lines.get(i));
                Map<String, String> row = new LinkedHashMap<String, String>();
                for (int k = 0; k < head.length && k < f.length; k++) row.put(head[k], f[k]);
                if (empty(row.get("roll_id"))) continue;
                done.add(finishedJson(row));
            }
        }
        m.put("finished", done);
        return m;
    }

    private Map<String, Object> contents(String query) {
        long since = -1;
        if (query != null) for (String part : query.split("&")) {
            if (part.startsWith("since=")) {
                try { since = Long.parseLong(part.substring(6)); } catch (NumberFormatException ignored) { /* -1 */ }
            }
        }
        List<CardIndex.Entry> news = CardIndex.newSince(cam.entries(), since);
        List<Object> items = new ArrayList<Object>();
        long cursor = since;
        for (CardIndex.Entry e : news) {
            if (items.size() >= MAX_ITEMS) break;
            items.add(itemJson(e));
            cursor = e.recOrder;
        }
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("items", items);
        m.put("cursor", cursor);
        return m;
    }

    // ---------------------------------------------------------------- shapes

    /** A roll as the API shows it (also the payload of a "roll" event). */
    public static Map<String, Object> rollJson(Roll r) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("roll_id", r.id);
        m.put("open", true);
        m.put("film", r.film);
        m.put("push", r.push);
        m.put("iso", null);
        m.put("frames", r.frames);
        m.put("shot", r.shot);
        m.put("start", r.start);
        m.put("end", null);
        m.put("ended", null);
        m.put("viewed", r.viewed);
        m.put("edited", r.edited);
        m.put("blind", r.blind);
        m.put("lock", r.lock);
        m.put("rec0", r.rec0 >= 0 ? (Object) r.rec0 : null);
        m.put("first_file", r.firstFile);
        m.put("last_file", r.lastFile);
        return m;
    }

    static Map<String, Object> finishedJson(Map<String, String> row) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("roll_id", row.get("roll_id"));
        m.put("open", false);
        m.put("film", nz(row.get("film")));
        m.put("push", num(row.get("push"), 0));
        int iso = num(row.get("iso"), 0);
        m.put("iso", iso > 0 ? (Object) iso : null);
        m.put("frames", num(row.get("frames"), 0));
        m.put("shot", num(row.get("shot"), 0));
        m.put("start", nz(row.get("start")));
        m.put("end", empty(row.get("end")) ? null : row.get("end"));
        String ended = row.get("ended");
        m.put("ended", Roll.DONE.equals(ended) || Roll.EARLY.equals(ended) || Roll.DROPPED.equals(ended) ? ended : null);
        m.put("viewed", num(row.get("viewed"), 0));
        m.put("edited", "1".equals(row.get("edited")));
        m.put("blind", false);
        m.put("lock", false);
        m.put("rec0", null);
        m.put("first_file", empty(row.get("first_file")) ? null : row.get("first_file"));
        m.put("last_file", empty(row.get("last_file")) ? null : row.get("last_file"));
        return m;
    }

    static Map<String, Object> itemJson(CardIndex.Entry e) {
        String name = e.dcfName();
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", "cam:" + e.folder + "-" + pad4(e.file));
        m.put("dir", e.folder);
        m.put("file", e.file);
        m.put("name", name);
        m.put("date", null);
        m.put("rec_order", e.recOrder);
        m.put("rating", 0);
        m.put("protected", false);
        List<Object> files = new ArrayList<Object>();
        if (e.jpeg) files.add(file("jpeg", "DCIM/" + name + ".JPG"));
        if (e.raw) files.add(file("raw", "DCIM/" + name + ".ARW"));
        m.put("files", files);
        m.put("roll", null);
        m.put("frame", null);
        m.put("flag", null);
        return m;
    }

    private static Map<String, Object> file(String kind, String path) {
        Map<String, Object> f = new LinkedHashMap<String, Object>();
        f.put("kind", kind);
        f.put("path", path);
        f.put("size", null);
        return f;
    }

    // ---------------------------------------------------------------- helpers

    private static Response ok(Object json) { return new Response(200, json); }

    private static Response notAllowed() { return error(405, "method not allowed"); }

    private static Response error(int status, String why) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("error", why);
        return new Response(status, m);
    }

    /** A query parameter, percent-decoded; null when absent. */
    static String param(String query, String name) {
        if (query == null) return null;
        for (String part : query.split("&")) {
            int eq = part.indexOf('=');
            String k = eq < 0 ? part : part.substring(0, eq);
            if (!k.equals(name)) continue;
            try {
                return java.net.URLDecoder.decode(eq < 0 ? "" : part.substring(eq + 1), "UTF-8");
            } catch (Exception e) {
                return null;
            }
        }
        return null;
    }

    private static boolean empty(String s) { return s == null || s.trim().length() == 0; }

    private static String nz(String s) { return s == null ? "" : s; }

    private static int num(String s, int def) {
        if (empty(s)) return def;
        try { return Integer.parseInt(s.trim()); } catch (NumberFormatException e) { return def; }
    }

    private static String pad4(int n) {
        String s = String.valueOf(n);
        while (s.length() < 4) s = "0" + s;
        return s;
    }
}
