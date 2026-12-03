// Adapted from nathanrcast/pmca-timelapse @ 30bbb55, main/java/io/github/nathanrcast/timelapse/core/StartMode.java
// MIT: (c) 2017 Jonas Juffinger, (c) 2023 Frosbe, (c) 2026 nathanrcast and TimeLapse+ contributors.
// Full license: app/licenses/pmca-timelapse.txt. Changed: package only.
package pmca.superapp.core;

// When the first shot is due: right away, after the delay setting, or at a wall-clock time. Persisted as the ordinal.
public enum StartMode {
    NOW, DELAY, AT;

    public static StartMode fromOrdinal(int ordinal, StartMode fallback) {
        StartMode[] all = values();
        return ordinal >= 0 && ordinal < all.length ? all[ordinal] : fallback;
    }
}
