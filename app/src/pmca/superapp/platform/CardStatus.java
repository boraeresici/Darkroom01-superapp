package pmca.superapp.platform;

import android.os.Environment;
import android.os.StatFs;

import pmca.superapp.core.StatusIcons;

/**
 * Card state for the HUD card icon (prd/10 D-9), from plain Android calls (API 1): the external storage
 * state and its free space. No Sony call. ⚠ To verify on the body: that the memory card is what
 * Environment reports on PMCA (DumpFile and CardWriter assume it already), and how a removed or locked
 * card shows up. States we cannot place (shared over USB, checking, read-only) stay UNKNOWN: icon hidden.
 */
public final class CardStatus {
    private CardStatus() {}

    /** Sets {@code s.card} and {@code s.freeBytes}; never throws. */
    public static void read(StatusIcons.State s) {
        s.card = StatusIcons.Card.UNKNOWN;
        s.freeBytes = -1;
        try {
            String st = Environment.getExternalStorageState();
            if (Environment.MEDIA_MOUNTED.equals(st)) {
                StatFs fs = new StatFs(Environment.getExternalStorageDirectory().getPath());
                s.card = StatusIcons.Card.OK;
                s.freeBytes = (long) fs.getAvailableBlocks() * fs.getBlockSize();
            } else if (Environment.MEDIA_REMOVED.equals(st) || Environment.MEDIA_BAD_REMOVAL.equals(st)
                    || Environment.MEDIA_UNMOUNTABLE.equals(st) || Environment.MEDIA_NOFS.equals(st)) {
                s.card = StatusIcons.Card.NONE;
            }
        } catch (RuntimeException e) {
            s.card = StatusIcons.Card.UNKNOWN;
            s.freeBytes = -1;
        }
    }
}
