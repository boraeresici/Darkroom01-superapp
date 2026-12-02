package pmca.superapp.ui;

import java.util.ArrayList;
import java.util.List;

/**
 * Page stack and menu key handling, without any android.* dependency, so the whole key flow can
 * be unit-tested. The activity handles global keys (C1/C2/DISP/exit, sequence stop) first and
 * passes the rest here.
 */
public final class Navigator {
    public interface View {
        void show(Menu.Page p);
        void setPanelVisible(boolean v);
    }

    private final List<Menu.Page> stack = new ArrayList<Menu.Page>();
    private final View view;
    private boolean visible = true;

    public Navigator(View view) { this.view = view; }

    public void reset(Menu.Page root) {
        while (!stack.isEmpty()) stack.remove(stack.size() - 1).onHide();
        push(root);
    }

    public Menu.Page top() { return stack.isEmpty() ? null : stack.get(stack.size() - 1); }

    public int depth() { return stack.size(); }

    public boolean isVisible() { return visible; }

    public void setVisible(boolean v) {
        visible = v;
        view.setPanelVisible(v);
    }

    public void push(Menu.Page p) {
        Menu.Page t = top();
        if (t != null) t.onHide();
        stack.add(p);
        p.onShow();
        p.clampCursor();
        view.show(p);
    }

    public void pop() {
        if (stack.size() <= 1) return;
        stack.remove(stack.size() - 1).onHide();
        Menu.Page t = top();
        t.onShow();
        t.clampCursor();
        view.show(t);
    }

    /** Returns true if the key was used. */
    public boolean handle(KeyMap.Action a) {
        if (!visible) {
            if (a == KeyMap.Action.MENU || a == KeyMap.Action.ENTER || a == KeyMap.Action.FN) {
                setVisible(true);
                return true;
            }
            return false;
        }
        Menu.Page p = top();
        if (p == null) return false;
        Menu.Item it = p.selected();
        switch (a) {
            case UP: case WHEEL_CCW: p.move(-1); return true;
            case DOWN: case WHEEL_CW: p.move(1); return true;
            case LEFT: case DIAL_CCW: case DIAL2_CCW: if (it != null && it.enabled()) it.adjust(-1); return true;
            case RIGHT: case DIAL_CW: case DIAL2_CW: if (it != null && it.enabled()) it.adjust(1); return true;
            case ENTER: if (it != null && it.enabled()) it.activate(); return true;
            case MENU: case DELETE:
                if (stack.size() > 1) pop(); else setVisible(false);
                return true;
            default: return false;
        }
    }
}
