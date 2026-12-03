// Adapted from nathanrcast/pmca-timelapse @ 30bbb55, main/java/io/github/nathanrcast/timelapse/core/WallClock.java
// MIT: (c) 2017 Jonas Juffinger, (c) 2023 Frosbe, (c) 2026 nathanrcast and TimeLapse+ contributors.
// Full license: app/licenses/pmca-timelapse.txt. Changed: package only.
package pmca.superapp.core;

/** Source of real wall time. The camera implementation lives in the app; this keeps the policy testable. */
public interface WallClock {
    WallTime now();
}
