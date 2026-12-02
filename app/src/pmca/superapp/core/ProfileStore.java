package pmca.superapp.core;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Unlimited named recipes ("profiles"), one per line: {@code name<TAB>key=v;key=v}.
 * A plain text file so it can be edited on a computer and copied between bodies.
 * Plain JVM, unit-tested.
 */
public final class ProfileStore {
    public static final class Profile {
        public final String name;
        public final Recipe recipe;
        public Profile(String name, Recipe recipe) { this.name = name; this.recipe = recipe; }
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
            items.add(new Profile(line.substring(0, tab), Recipe.parse(line.substring(tab + 1))));
        }
    }

    public void save() {
        StringBuilder sb = new StringBuilder("# pmca.superapp profiles: name<TAB>wire-key=value;...\n");
        for (Profile p : items) sb.append(clean(p.name)).append('\t').append(p.recipe.serialize()).append('\n');
        SessionGuard.write(file, sb.toString());
    }

    /** Adds, or replaces a profile with the same name. Returns its index. */
    public int put(String name, Recipe r) {
        name = clean(name);
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).name.equals(name)) { items.set(i, new Profile(name, r.copy())); save(); return i; }
        }
        items.add(new Profile(name, r.copy()));
        save();
        return items.size() - 1;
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
