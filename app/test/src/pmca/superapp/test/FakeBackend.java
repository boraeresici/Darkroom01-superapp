package pmca.superapp.test;

import pmca.superapp.core.CardIndex;
import pmca.superapp.core.FilmMeta;
import pmca.superapp.core.Flat;
import pmca.superapp.core.ProfileStore;
import pmca.superapp.core.Recipe;
import pmca.superapp.core.RemoteApi;
import pmca.superapp.core.Roll;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A pretend camera behind the remote API, with the same pictures and rolls as the shared test card
 * (docs/specs/fixtures/card). Used by CoreTests, ApiFixtures (golden responses for Remote) and ApiSimulator.
 */
public final class FakeBackend implements RemoteApi.Backend {
    public final Map<String, String> params = Flat.split(
            "color-mode=standard;contrast=0;saturation=0;sharpness=0;whitebalance=auto;exposure-compensation=0;"
                    + "iso-sensitivity=auto;drive-mode=single;focus-mode=af-s;storage-fmt=raw+jpeg;preview-size=640x480");
    public final List<CardIndex.Entry> entries = new ArrayList<CardIndex.Entry>();
    public final List<String> writes = new ArrayList<String>();
    public Roll open;
    /** Keys whose write fails (to test "refused"). */
    public final List<String> failing = new ArrayList<String>();

    public FakeBackend() {
        int[][] shots = {{100, 9995, 1, 1}, {100, 9996, 1, 0}, {100, 9997, 1, 1}, {100, 9998, 1, 0}, {100, 9999, 1, 1},
                {101, 1, 1, 1}, {101, 2, 1, 0}, {101, 3, 0, 1}, {101, 4, 1, 0}};
        for (int i = 0; i < shots.length; i++) add(shots[i][0], shots[i][1], shots[i][2] == 1, shots[i][3] == 1);
        open = Roll.parse("id=R0003;film=Mono 400%3B pushed%3D1;frames=24;shot=1;push=0;blind=1;lock=0;viewed=0;edited=0;"
                + "start=2026-12-09T09:30;rec0=9;first=101MSDCF/DSC00004;last=101MSDCF/DSC00004");
    }

    private void add(int folder, int file, boolean jpeg, boolean raw) {
        String name = String.format("/mnt/sdcard/DCIM/%dMSDCF/DSC%05d.%s", folder, file, jpeg ? "JPG" : "ARW");
        entries.add(new CardIndex.Entry(folder, file, entries.size() + 1, jpeg, raw, name));
    }

    public String model() { return "ILCE-6500"; }
    public String version() { return "0.0.0-sim"; }
    public String mode() { return "P"; }
    public int battery() { return 80; }
    public Map<String, String> current() { return new LinkedHashMap<String, String>(params); }

    public String[] allowed(String key) {
        if (key.equals("iso-sensitivity")) return new String[] {"auto", "100", "200", "400", "800", "1600", "3200", "6400"};
        if (key.equals("color-mode")) return new String[] {"standard", "vivid", "neutral", "portrait", "landscape", "mono", "sepia"};
        if (key.equals("drive-mode")) return new String[] {"single", "burst"};
        return null;
    }

    public List<String> write(Map<String, String> plan) {
        List<String> done = new ArrayList<String>();
        for (Map.Entry<String, String> e : plan.entrySet()) {
            writes.add(e.getKey());
            if (failing.contains(e.getKey())) continue;
            params.put(e.getKey(), e.getValue());
            done.add(e.getKey());
        }
        return done;
    }

    public boolean capture() {
        CardIndex.Entry last = entries.get(entries.size() - 1);
        add(last.folder, last.file + 1, true, true);
        if (open != null) {
            open.onFrame();
            open.lastFile = entries.get(entries.size() - 1).dcfName();
        }
        return true;
    }

    public List<ProfileStore.Profile> profiles() {
        return Arrays.asList(
                new ProfileStore.Profile("Portrait, warm", Recipe.parse("color-mode=portrait;contrast=-1;saturation=1"),
                        new FilmMeta("neg", 400, 36, null, Arrays.asList("warm", "skin"))),
                new ProfileStore.Profile("Mono 400", Recipe.parse("color-mode=mono;contrast=2"),
                        new FilmMeta("bw", 400, 24, null, new ArrayList<String>())),
                new ProfileStore.Profile("Mine", Recipe.parse("contrast=1")));
    }

    public Roll openRoll() { return open; }

    public List<String> rollsCsv() {
        return Arrays.asList(Roll.CSV_HEADER,
                "R0001,\"Portrait, warm\",1,800,12,6,2026-12-08T14:02,2026-12-08T15:00,100MSDCF/DSC09997,101MSDCF/DSC00003,early,2,1",
                "R0002,Mono,0,,0,0,2026-12-08T16:00,2026-12-08T16:05,,,dropped,0,0");
    }

    public List<CardIndex.Entry> entries() { return entries; }
}
