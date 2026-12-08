package pmca.superapp.core;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Unlimited named recipes ("profiles"), one per line: {@code name<TAB>key=v;key=v}, optionally
 * followed by the film shelf keys ({@code ;film.kind=neg;film.iso=400}, see FilmMeta).
 * A plain text file so it can be edited on a computer and copied between bodies.
 * Plain JVM, unit-tested.
 */
public final class ProfileStore {
    public static final class Profile {
        public final String name;
        public final Recipe recipe;
        /** Never null; FilmMeta.EMPTY when the line has no film.* keys. */
        public final FilmMeta meta;
        public Profile(String name, Recipe recipe) { this(name, recipe, FilmMeta.EMPTY); }
        public Profile(String name, Recipe recipe, FilmMeta meta) {
            this.name = name; this.recipe = recipe; this.meta = meta == null ? FilmMeta.EMPTY : meta;
        }
    }

    private final File file;
    private final List<Profile> items = new ArrayList<Profile>();

    public ProfileStore(File file) {
        this.file = file;
        load();
    }

    public List<Profile> all() { return items; }

    public int size() { return items.size(); }

    public Profile get(int i) { return items.get(i); }

    public void load() {
        items.clear();
        if (!file.exists()) return;
        for (String line : SessionGuard.read(file).split("\n")) {
            line = line.replace("\r", ""); // no trim(): it would eat the tab of "name<TAB>" (empty recipe)
            if (line.trim().length() == 0 || line.startsWith("#")) continue;
            int tab = line.indexOf('\t');
            if (tab <= 0) continue;
            java.util.Map<String, String> m = Flat.split(line.substring(tab + 1));
            items.add(new Profile(line.substring(0, tab), Recipe.fromMap(m), FilmMeta.from(m)));
        }
    }

    public void save() {
        StringBuilder sb = new StringBuilder("# pmca.superapp profiles: name<TAB>wire-key=value;...\n");
        for (Profile p : items) sb.append(clean(p.name)).append('\t').append(line(p)).append('\n');
        SessionGuard.write(file, sb.toString());
    }

    /** Adds, or replaces the recipe of a profile with the same name (its film meta is kept). Returns its index. */
    public int put(String name, Recipe r) { return put(name, r, null); }

    /** As put(name, r); meta null keeps the existing meta (EMPTY for a new profile). */
    public int put(String name, Recipe r, FilmMeta meta) {
        name = clean(name);
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).name.equals(name)) {
                items.set(i, new Profile(name, r.copy(), meta != null ? meta : items.get(i).meta));
                save();
                return i;
            }
        }
        items.add(new Profile(name, r.copy(), meta));
        save();
        return items.size() - 1;
    }

    /** Index of the profile with this name, or -1. */
    public int indexOf(String name) {
        for (int i = 0; i < items.size(); i++) if (items.get(i).name.equals(name)) return i;
        return -1;
    }

    /** The recipe column of a profile line: recipe keys, then film.* keys. */
    static String line(Profile p) {
        String r = p.recipe.serialize();
        String f = p.meta.serialize();
        return r.length() == 0 && f.length() > 0 ? f.substring(1) : r + f;
    }

    public void remove(int i) {
        if (i < 0 || i >= items.size()) return;
        items.remove(i);
        save();
    }

    /** First free "<prefix> N" name. */
    public String nextName(String prefix) {
        for (int n = 1; ; n++) {
            String cand = prefix + " " + n;
            boolean used = false;
            for (Profile p : items) if (p.name.equals(cand)) { used = true; break; }
            if (!used) return cand;
        }
    }

    private static String clean(String s) { return s.replace('\t', ' ').replace('\n', ' ').trim(); }
}
