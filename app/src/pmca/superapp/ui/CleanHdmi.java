package pmca.superapp.ui;

import pmca.superapp.core.Lang;
import pmca.superapp.platform.DisplayControl;

/**
 * Clean HDMI output state. Two methods:
 *  - ALL: hide our HUD, menu and toasts everywhere. Only the live view is left (PMCA-HDMICam's
 *    approach, known to work).
 *  - HDMI_ONLY: switch the graphics layer off on HDMI with DisplayManager.setOSDOutput and keep our
 *    UI on the LCD. ⚠ Experimental; falls back to ALL when the call fails.
 *
 * While clean, MENU / ENTER / DELETE leave clean mode; the shutter stays with the body (direct
 * shutter). With "auto", plugging HDMI in enters clean mode and pulling it out leaves it.
 * No android.* imports: unit-tested.
 */
public final class CleanHdmi {
    public enum Method { ALL, HDMI_ONLY }

    /** The activity's layers. */
    public interface Ui {
        void setHudVisible(boolean v);
        void setMenuVisible(boolean v);
        void setToastsEnabled(boolean v);
        /** Auto power off: off while clean (webcam / recorder use). */
        void setAutoPowerOff(boolean enabled);
        void toast(String msg);
    }

    private final Ui ui;
    private final DisplayControl display;
    public Method method = Method.ALL;
    public boolean auto = true;
    private boolean active;
    private Method activeMethod;
    private boolean menuWasVisible;

    public CleanHdmi(Ui ui, DisplayControl display) { this.ui = ui; this.display = display; }

    public boolean isActive() { return active; }

    public Method activeMethod() { return activeMethod; }

    /** @param menuVisible whether the menu panel was showing, to restore it on exit */
    public void enter(boolean menuVisible) {
        if (active) return;
        menuWasVisible = menuVisible;
        Method m = method;
        if (m == Method.HDMI_ONLY && !display.setHdmiGraphics(false)) {
            ui.toast(Lang.t("Could not turn off the HDMI overlay; clean on all screens", "HDMI katmanı kapatılamadı, tüm ekran temiz modu"));
            m = Method.ALL;
        }
        activeMethod = m;
        active = true;
        if (m == Method.ALL) {
            ui.toast(Lang.t("Clean output: MENU to leave", "Temiz çıkış: MENU ile çık"));
            ui.setMenuVisible(false);
            ui.setHudVisible(false);
            ui.setToastsEnabled(false);
        } else {
            ui.toast(Lang.t("HDMI clean, UI stays on the LCD", "HDMI temiz, LCD'de arayüz açık"));
        }
        ui.setAutoPowerOff(false);
    }

    public void exit() {
        if (!active) return;
        if (activeMethod == Method.HDMI_ONLY) display.setHdmiGraphics(true);
        ui.setToastsEnabled(true);
        ui.setHudVisible(true);
        ui.setMenuVisible(menuWasVisible);
        ui.setAutoPowerOff(true);
        active = false;
        activeMethod = null;
        ui.toast(Lang.t("Clean output off", "Temiz çıkış kapandı"));
    }

    /** Display listener / onResume. */
    public void onDisplayChanged(boolean menuVisible) {
        boolean hdmi = display.hdmiConnected();
        if (auto && hdmi && !active) enter(menuVisible);
        else if (active && !hdmi) exit();
    }

    /**
     * Key while clean. Returns true if consumed. In HDMI_ONLY the LCD UI keeps working, so only
     * keys handled here are taken.
     */
    public boolean onKey(KeyMap.Action a) {
        if (!active) return false;
        if (activeMethod == Method.HDMI_ONLY) return false;
        if (a == KeyMap.Action.MENU || a == KeyMap.Action.ENTER || a == KeyMap.Action.DELETE) exit();
        return true; // swallow everything else so nothing draws over the output
    }
}
