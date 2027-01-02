package net.runelite.host;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.MotionEvent;
import android.view.Window;
import java.awt.Component;
import java.awt.Container;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.swing.AbstractButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JScrollPane;
import javax.swing.JToggleButton;
import javax.swing.text.JTextComponent;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;

/**
 * The RL menu: its pages (MenuPages, and here the plugins' own side panels, which are headless Swing), what MenuView shows of them, and the
 * router of the window's touches. A page's rows are made on the event thread (Edt), where the taps on them run too; MenuView draws them on
 * the main one.
 */
final class Sidebar {
    /** Last touch/key event seen by the touch router (uptime ms), for the idle-tick getters. */
    static volatile long lastInputMillis = android.os.SystemClock.uptimeMillis();

    // The "mouse" for plugins on a touch screen: where the finger is (or last lifted), in window
    // pixels; it counts as hovering while down and for HOVER_LINGER_MS after it lifts.
    static final long HOVER_LINGER_MS = 3000;
    static volatile float touchX = -1, touchY = -1;
    static volatile boolean touchDown;
    static volatile long touchUpMillis;

    static void noteTouch(int action, float x, float y) {
        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_MOVE:
                touchX = x;
                touchY = y;
                touchDown = true;
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                touchUpMillis = android.os.SystemClock.uptimeMillis();
                touchDown = false;
                break;
            default:
                break;
        }
    }

    /** The hover point in window pixels, or null when nothing is touched (or it lifted a while ago). */
    static float[] hoverPoint() {
        if (touchX < 0) return null;
        if (!touchDown && android.os.SystemClock.uptimeMillis() - touchUpMillis > HOVER_LINGER_MS) return null;
        return new float[] {touchX, touchY};
    }

    private static final String TAG = Host.TAG;
    private static ClientToolbar toolbar;
    private static Field scrollView;

    private Sidebar() {}

    static void start(ClientToolbar tb) { toolbar = tb; }

    /** Game thread, as a game starts: it has an Activity of its own, and what of ours is a window's is made for this one. */
    static void newScreen() {
        dirty = true;   // the menu
        installTouchRouter();
    }

    // --- what is shown ---

    private static final MenuPages.Page PLUGINS = new MenuPages.Plugins();
    /** The menu's own tabs, above the plugins' panels, each with its icon in the game's cache. A further one is a page here. */
    private static final java.util.Map<MenuPages.Page, Integer> OWN = new java.util.LinkedHashMap<>();
    static { OWN.put(PLUGINS, GameArt.WRENCH); OWN.put(new HubPage(), GameArt.PLUS); }
    private static volatile MenuView view;
    private static volatile boolean open, shift;
    private static volatile List<String> strip = new ArrayList<>();
    private static volatile java.awt.Rectangle stripAt;
    private static MenuPages.Page page = PLUGINS;   // the event thread's
    private static volatile boolean dirty = true;
    private static int cycles;

    static boolean isOpen() { return open; }
    static MenuView view() { return view; }

    /** The virtual Shift, which plugins read as the key held: a tap holds it, another lets it go. */
    static boolean shiftHeld() { return shift; }
    static void toggleShift() { shift = !shift; dirty = true; }

    /** Any thread: opens the menu where it was, or closes it. */
    static void toggle() {
        open = !open;
        if (!open) javax.swing.SwingUtilities.invokeLater(() -> activate(null));
        dirty = true;
    }

    /** Any thread: has the menu made and shown once more. */
    static void refresh() { dirty = true; }

    /** Event thread: that page. */
    static void open(MenuPages.Page p) { page = p; }

    static void back() { run(() -> { if (page.from != null) { page.left(); page = page.from; } }); }

    /** Any thread: a tap's work, on the event thread as Swing's own; the page is made again after it. */
    static void run(Runnable r) {
        if (r == null) return;
        javax.swing.SwingUtilities.invokeLater(() -> {
            try {
                r.run();
            } catch (Throwable t) {
                Log.e(TAG, "a tap on the menu threw", t);
            }
        });
        dirty = true;
    }

    /** Game thread: the entries plugins add to the game's menu, shown beside it at those canvas bounds; none: gone. */
    static void strip(String[] labels, java.awt.Rectangle menu) {
        stripAt = menu;
        strip = labels == null ? new ArrayList<>() : java.util.Arrays.asList(labels);
        dirty = true;
    }

    static void stripTapped(int index) { Host.invoke(() -> AndroidMenu.tapped(index, Host.eventBus())); }

    /** A build is queued on the event thread (not queued twice while that is busy or in a dialog). */
    private static final java.util.concurrent.atomic.AtomicBoolean buildQueued = new java.util.concurrent.atomic.AtomicBoolean();

    /** Game thread, every client cycle: has the menu made again when a tap or a plugin may have changed it, then lets the event thread run (Edt.yieldToEdt). */
    static void onCycle() {
        if (toolbar != null && GameArt.load()) {
            GameHud.onCycle();
            NavigationButton req = toolbar.takeRequested();
            if (req != null) {
                run(() -> page = new PanelPage(req));
                open = true;
            }
            if ((dirty || open && ++cycles % 10 == 0) && buildQueued.compareAndSet(false, true)) {
                dirty = false;
                javax.swing.SwingUtilities.invokeLater(Sidebar::rebuild);
            }
        }
        Edt.yieldToEdt();
    }

    /** Event thread. */
    private static void rebuild() {
        buildQueued.set(false);
        MenuView.Shown s = new MenuView.Shown();
        s.open = open;
        s.shift = shift;
        s.strip = strip;
        java.awt.Dimension canvas = OverlayRenderer.canvasSize();
        java.awt.Rectangle at = stripAt;
        if (at != null && canvas.width > 0) s.stripAt = new float[] {at.x / (float) canvas.width, at.y / (float) canvas.height,
            (at.x + at.width) / (float) canvas.width, (at.y + at.height) / (float) canvas.height};
        if (open) {
            try {
                List<NavigationButton> buttons = toolbar.getButtons();
                if (page instanceof PanelPage && !buttons.contains(((PanelPage) page).button)) page = PLUGINS;
                page = page.now();
                MenuPages.Page top = page;
                while (top.from != null) top = top.from;
                for (java.util.Map.Entry<MenuPages.Page, Integer> own : OWN.entrySet())
                    s.tabs.add(tab(own.getKey().title, GameArt.sprite(own.getValue()), own.getValue(), top == own.getKey(), own.getKey()));
                for (NavigationButton b : buttons) {
                    boolean on = top instanceof PanelPage && ((PanelPage) top).button == b;
                    Row.Cell image = picture(b.getIcon());
                    s.tabs.add(tab(clean(b.getTooltip()), image == null ? null : image.image, image == null ? 0 : image.imageId, on, on ? top : new PanelPage(b)));
                }
                activate(page instanceof PanelPage ? ((PanelPage) page).button.getPanel() : null);
                s.title = page.title;
                s.back = page.from != null;
                s.page = System.identityHashCode(page);
                s.pinned = page.pinned();
                s.rows = page.rows();
            } catch (Throwable t) {
                Log.e(TAG, "the menu's page failed", t);
            }
        }
        new Handler(Looper.getMainLooper()).post(() -> {
            try {
                Activity a = currentActivity();
                if (a == null) return;
                if (view == null || view.activity != a) {
                    MenuView v = new MenuView(a);
                    ((android.view.ViewGroup) a.getWindow().getDecorView()).addView(v, new android.view.ViewGroup.LayoutParams(-1, -1));
                    view = v;
                }
                view.show(s);
            } catch (Throwable t) {
                Log.e(TAG, "the menu is not shown", t);
            }
        });
    }

    /** A tab's stone; on the one that is open it closes the menu, as the game's do. */
    private static Row.Cell tab(String name, android.graphics.Bitmap icon, int id, boolean on, MenuPages.Page to) {
        Row.Cell c = Row.image(icon, id, () -> { if (page == to) toggle(); else page = to; });
        Row.Cell t = new Row.Cell(Row.Kind.IMAGE, name);
        t.image = c.image; t.imageId = c.imageId; t.tap = c.tap; t.on = on;
        return t;
    }

    /** A plugin's side panel. */
    private static final class PanelPage extends MenuPages.Page {
        final NavigationButton button;
        PanelPage(NavigationButton b) { super(clean(b.getTooltip()), null); button = b; }
        @Override List<Row> rows() {
            List<Row> out = new ArrayList<>();
            if (button.getPanel() != null) new Walk(out).walk(button.getPanel(), 0);
            return out;
        }
    }

    private static void focusLost(Component c) {
        for (java.awt.event.FocusListener l : c.getFocusListeners()) {
            try {
                l.focusLost(new java.awt.event.FocusEvent());
            } catch (Throwable t) {
                Log.e(TAG, "FocusListener threw", t);
            }
        }
    }

    /**
     * The text a combo box shows for an item: its renderer's label text when the renderer is a
     * JLabel-like component (plugins render items with names), else the item's toString.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static String comboLabel(JComboBox box, Object item, int index) {
        try {
            javax.swing.ListCellRenderer r = box.getRenderer();
            if (r != null) {
                java.awt.Component c = r.getListCellRendererComponent(new javax.swing.JList(), item, index, false, false);
                if (c instanceof javax.swing.JLabel) {
                    String t = ((javax.swing.JLabel) c).getText();
                    if (t != null && !t.isEmpty()) return clean(t);
                }
            }
        } catch (Throwable ignored) { }
        return clean(String.valueOf(item));
    }

    /** Combo box: a tap opens the list of its items. */
    private static void promptChoice(JComboBox box) {
        final List<Object> items = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (int i = 0; i < box.getItemCount(); i++) {
            items.add(box.getItemAt(i));
            labels.add(comboLabel(box, items.get(i), i));
        }
        if (items.isEmpty()) return;
        open(new MenuPages.Choice(page.title, labels, box.getSelectedIndex(), which -> {
            Log.i(TAG, "combo box '" + box.getSelectedItem() + "' -> '" + items.get(which) + "'");
            box.setSelectedItem(items.get(which));
        }, page));
    }

    /** What is typed in a spinner's field, in the kind of number it has: of none, or one past its limits, it keeps its own, as desktop's does. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void spin(javax.swing.JSpinner spinner, String typed) {
        Object now = spinner.getValue(), v;
        try {
            java.math.BigDecimal d = new java.math.BigDecimal(typed.trim());
            v = now instanceof Integer ? (Object) d.intValueExact() : now instanceof Long ? (Object) d.longValueExact() : now instanceof Float ? (Object) d.floatValue() : (Object) d.doubleValue();
        } catch (ArithmeticException | NumberFormatException e) {
            return;
        }
        if (v.getClass() != now.getClass()) return;
        if (spinner.getModel() instanceof javax.swing.SpinnerNumberModel) {
            javax.swing.SpinnerNumberModel m = (javax.swing.SpinnerNumberModel) spinner.getModel();
            if (m.getMinimum() != null && m.getMinimum().compareTo(v) > 0 || m.getMaximum() != null && m.getMaximum().compareTo(v) < 0) return;
        }
        spinner.setValue(v);
    }

    /**
     * Sets a text field's text as typing would, its document telling the listeners of it, between a key's press and its release: which key is not
     * known, but Enter as it is done, when `enter`, which ActionListeners hear too. EDT only.
     */
    static void setFieldText(JTextComponent field, String text, boolean enter) {
        String old = field.getText();
        if (!old.equals(text)) {
            Log.i(TAG, "text field '" + old + "' -> '" + text + "'");
            key(field, java.awt.event.KeyEvent.VK_UNDEFINED, () -> field.setText(text));
        }
        if (enter && field instanceof javax.swing.JTextField) key(field, java.awt.event.KeyEvent.VK_ENTER, () -> {
            for (java.awt.event.ActionListener l : ((javax.swing.JTextField) field).getActionListeners()) l.actionPerformed(action(field, text));
        });
    }

    private static void key(Component c, int code, Runnable does) {
        char said = code == java.awt.event.KeyEvent.VK_ENTER ? '\n' : java.awt.event.KeyEvent.CHAR_UNDEFINED;
        long now = System.currentTimeMillis();
        for (java.awt.event.KeyListener l : c.getKeyListeners()) l.keyPressed(new java.awt.event.KeyEvent(c, java.awt.event.KeyEvent.KEY_PRESSED, now, 0, code, said));
        does.run();
        for (java.awt.event.KeyListener l : c.getKeyListeners()) l.keyReleased(new java.awt.event.KeyEvent(c, java.awt.event.KeyEvent.KEY_RELEASED, now, 0, code, said));
    }

    private static java.awt.event.ActionEvent action(Component of, String command) {
        return new java.awt.event.ActionEvent(of, java.awt.event.ActionEvent.ACTION_PERFORMED, command, System.currentTimeMillis(), 0);
    }

    /** EDT: a tap on what stands for that component. */
    private static void tapped(Component c) {
        Log.i(TAG, "menu tap on " + c.getClass().getName() + " '" + text(c) + "'");
        if (c instanceof TabHead) {
            TabHead h = (TabHead) c;
            h.pane.setSelectedIndex(h.index);
            return;
        }
        if (c instanceof ListRow) {  // select the row, then the list's own mouse listeners (locationToIndex = it)
            ListRow row = (ListRow) c;
            row.list.setSelectedIndex(row.index);
            c = row.list;
        }
        if (c instanceof AbstractButton) {
            AbstractButton b = (AbstractButton) c;
            javax.swing.JPopupMenu.__shown = null;
            press(b);
            // Buttons driven by mouse listeners only (ConfigPanel's colour button) fall through.
            if (b.getActionListeners().length > 0 || b.getMouseListeners().length == 0) {
                shown();   // one that opens a menu (Loot Lookup's filter)
                return;
            }
        }
        if (c instanceof JComboBox) {
            if (c.isEnabled()) promptChoice((JComboBox) c);
            return;
        }
        click(c, 1);
        shown();
    }

    /** A toggle changes over, unless it is the one chosen of its group, and the listeners are told; one that is off does nothing. */
    private static void press(AbstractButton b) {
        if (!b.isEnabled()) return;
        if (toggles(b)) b.setSelected(!b.isSelected());
        for (java.awt.event.ActionListener l : b.getActionListeners()) l.actionPerformed(action(b, b.getActionCommand()));
    }

    private static boolean toggles(AbstractButton b) { return b instanceof JToggleButton || b instanceof javax.swing.JCheckBoxMenuItem; }

    /** EDT: a hold on what stands for that component, which is desktop's right click: its listeners', or the menu set on it or on what it is in. */
    private static void held(Component c) {
        Log.i(TAG, "menu hold on " + c.getClass().getName() + " '" + text(c) + "'");
        if (c instanceof ListRow) {
            ((ListRow) c).list.setSelectedIndex(((ListRow) c).index);
            c = ((ListRow) c).list;
        }
        click(c, 3);
        if (javax.swing.JPopupMenu.__shown == null) javax.swing.JPopupMenu.__shown = menuOf(c);
        shown();
    }

    /** The nearest menu set by setComponentPopupMenu that a right click there would open; null: none. */
    private static javax.swing.JPopupMenu menuOf(Component c) {
        for (Component p = c instanceof ListRow ? ((ListRow) c).list : c; p != null; p = p.getParent()) {
            javax.swing.JPopupMenu m = p instanceof javax.swing.JComponent ? ((javax.swing.JComponent) p).getComponentPopupMenu() : null;
            if (m != null && m.getComponentCount() > 0) return m;
            if (p.getMouseListeners().length > 0) return null;   // the click is its own
        }
        return null;
    }

    private static void click(Component c, int button) {
        long now = System.currentTimeMillis();
        javax.swing.JPopupMenu.__shown = null;
        for (java.awt.event.MouseListener l : c.getMouseListeners()) {
            try {
                l.mousePressed(new java.awt.event.MouseEvent(c, 501, now, 0, 1, 1, 1, false, button));
                l.mouseReleased(new java.awt.event.MouseEvent(c, 502, now, 0, 1, 1, 1, button == 3, button));
                l.mouseClicked(new java.awt.event.MouseEvent(c, 500, now, 0, 1, 1, 1, false, button));
            } catch (Throwable t) {
                Log.e(TAG, "MouseListener threw", t);
            }
        }
    }

    /** A JPopupMenu that a listener opened (Inventory Setups' "+"): its items in a picker. */
    private static void shown() {
        javax.swing.JPopupMenu popup = javax.swing.JPopupMenu.__shown;
        javax.swing.JPopupMenu.__shown = null;
        if (popup == null) return;
        javax.swing.event.PopupMenuEvent e = new javax.swing.event.PopupMenuEvent(popup);
        for (javax.swing.event.PopupMenuListener l : popup.getPopupMenuListeners()) l.popupMenuWillBecomeVisible(e);
        promptItems(popup);
        for (javax.swing.event.PopupMenuListener l : popup.getPopupMenuListeners()) l.popupMenuWillBecomeInvisible(e);   // the list is the app's own
    }

    /** A menu's items that are on, as a list; one that is a menu itself opens its own, any other is pressed. */
    private static void promptItems(Container menu) {
        final List<javax.swing.JMenuItem> items = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (Component k : menu.getComponents())
            if (k instanceof javax.swing.JMenuItem && k.isVisible() && k.isEnabled()) {
                javax.swing.JMenuItem i = (javax.swing.JMenuItem) k;
                items.add(i);
                labels.add(clean(i.getText()) + (toggles(i) ? i.isSelected() ? ": on" : ": off" : ""));
            }
        if (items.isEmpty()) return;
        open(new MenuPages.Choice(page.title, labels, -1, which -> {
            if (items.get(which) instanceof javax.swing.JMenu) promptItems(items.get(which));
            else press(items.get(which));
        }, page));
    }

    private static net.runelite.client.ui.PluginPanel active;

    /** As desktop, whose panels learn of it by a HierarchyListener (Shortest Path's refreshes itself only while it shows). */
    private static void show(net.runelite.client.ui.PluginPanel p, boolean on) {
        if (p == null) return;
        p.__showing = on;
        told(p, new java.awt.event.HierarchyEvent(p, java.awt.event.HierarchyEvent.HIERARCHY_CHANGED, p, p.getParent(), java.awt.event.HierarchyEvent.SHOWING_CHANGED));
    }

    private static void told(Component c, java.awt.event.HierarchyEvent e) {
        e.setSource(c);
        for (java.awt.event.HierarchyListener l : c.getHierarchyListeners()) {
            try {
                l.hierarchyChanged(e);
            } catch (Throwable t) {
                Log.e(TAG, "HierarchyListener threw", t);
            }
        }
        if (c instanceof java.awt.Container) for (Component k : ((java.awt.Container) c).getComponents()) told(k, e);
    }

    /**
     * Desktop's ClientUI calls onActivate/onDeactivate when a panel is shown/hidden; panels gate their
     * updates on it (Time Tracking's update() is a no-op while inactive).
     */
    private static void activate(net.runelite.client.ui.PluginPanel p) {
        if (p == active) return;
        try {
            if (active != null) active.onDeactivate();
        } catch (Throwable t) {
            Log.e(TAG, "panel onDeactivate threw", t);
        }
        show(active, false);
        active = p;
        show(p, true);
        try {
            if (p != null) p.onActivate();
        } catch (Throwable t) {
            Log.e(TAG, "panel onActivate threw", t);
        }
    }

    /** A JList row in the model: a tap selects it (Sidebar.handle). Text and colour from the cell renderer. */
    static final class ListRow extends JLabel {
        final javax.swing.JList list;
        final int index;

        ListRow(javax.swing.JList list, int index) {
            this.list = list;
            this.index = index;
        }
    }

    private static final int MAX_LIST_ROWS = 400;

    /** A JTabbedPane tab header in the model: a tap selects the tab. */
    public static final class TabHead extends JLabel {
        final javax.swing.JTabbedPane pane;
        final int index;

        TabHead(javax.swing.JTabbedPane pane, int index) {
            this.pane = pane;
            this.index = index;
        }

        public boolean isSelected() { return pane.getSelectedIndex() == index; }
    }

    /** A component tree as rows: its labels, buttons, fields and lists in their order, each tapped as Swing would have it clicked. */
    private static final class Walk {
        private final List<Row> out;
        private Row last;              // what a small button or an image may stand beside
        private Component lastOf;
        private boolean said;

        Walk(List<Row> out) { this.out = out; }

        private Row row(int depth) {
            Row r = new Row();
            r.depth = Math.max(0, depth - 2);
            out.add(r);
            last = null;
            return r;
        }

        private static int colour(Component c) {
            java.awt.Color fg = c.getForeground();
            return fg == null || fg == java.awt.Color.BLACK ? MenuView.WHITE : fg.getRGB() & 0xffffff;
        }

        private void line(int depth, Component c, String text, java.awt.Image icon, Runnable tap) {
            Row r = row(depth);
            Row.Cell i = picture(icon);
            if (i != null) r.add(i);
            r.add(Row.text(text, c.isEnabled() ? colour(c) : MenuView.GREY)).tap(tap);
            hold(r, c);
            last = r;
            lastOf = c;
        }

        /** A hold where a right click would do something, and a tap too where a tap has nothing else to do. */
        private void hold(Row r, Component c) {
            boolean menu = menuOf(c) != null;
            if (menu || (c instanceof ListRow ? ((ListRow) c).list : c).getMouseListeners().length > 0) r.hold = () -> held(c);
            if (menu && r.tap == null) r.tap = r.hold;
        }

        private Row.Cell hold(Row.Cell i, Component c) {
            boolean menu = menuOf(c) != null;
            if (menu || c.getMouseListeners().length > 0) i.hold = () -> held(c);
            if (menu && i.tap == null) i.tap = i.hold;
            return i;
        }

        /** Beside what comes before it in the same container, or on the line of the container it is in; on a line of its own otherwise. */
        private Row beside(int depth, Component c) {
            if (last == null || !said && lastOf.getParent() != c.getParent() || last.cells.size() > 60) last = null;
            Row r = last != null ? last : row(depth);
            last = r;
            lastOf = c;
            return r;
        }

        private void button(int depth, Component c, String text, boolean on) {
            Row.Cell b = Row.button(text, () -> tapped(c));
            b.on = on;
            if (!c.isEnabled()) b.colour = MenuView.GREY;
            beside(depth, c).add(hold(b, c));
        }

        private boolean icon(int depth, Component c, java.awt.Image image, boolean taps) {
            Row.Cell i = picture(image);
            if (i == null) return false;
            Row.Cell own = Row.image(i.image, i.imageId, taps ? () -> tapped(c) : null);
            try {
                own.on = Boolean.TRUE.equals(c.getClass().getMethod("isSelected").invoke(c));  // MaterialTab, toggle buttons
            } catch (ReflectiveOperationException none) {
            }
            own.colour = iconBackground(c);
            beside(depth, c).add(hold(own, c));
            return true;
        }

        void walk(Component c, int depth) {
            if (c == null || !c.isVisible() || out.size() > 3000) return;
            if (c instanceof JLabel) {
                String t = clean(((JLabel) c).getText());
                java.awt.Image icon = image(((JLabel) c).getIcon());  // icon tab (Skill Calculator), item grids (Supplies Tracker)
                boolean taps = c.getMouseListeners().length > 0;
                if (t.isEmpty()) icon(depth, c, icon, taps);
                else if (!said) line(depth, c, t, icon, taps ? () -> tapped(c) : null);
                return;
            }
            if (c instanceof JCheckBox) {
                Row r = row(depth).add(Row.text(text(c), c.isEnabled() ? colour(c) : MenuView.GREY)).add(Row.check(((JCheckBox) c).isSelected(), null)).tap(() -> tapped(c));
                hold(r, c);
                return;
            }
            if (c instanceof AbstractButton) {
                AbstractButton b = (AbstractButton) c;
                javax.swing.Icon now = b.isSelected() && b.getSelectedIcon() != null ? b.getSelectedIcon() : b.getIcon();
                if (text(c).equals(">") && icon(depth, c, image(now), true)) return;
                button(depth, c, text(c), b.isSelected());
                return;
            }
            if (c instanceof javax.swing.JTextField && ((JTextComponent) c).isEditable() && c.isEnabled()) {
                JTextComponent f = (JTextComponent) c;
                row(depth).add(Row.field(clean(f.getText()), "Search...", s -> setFieldText(f, s, false), s -> setFieldText(f, s, true)));
                return;
            }
            if (c instanceof JTextComponent && ((JTextComponent) c).isEditable() && c.isEnabled()) {  // a text area (Notes), which saves as it is left
                JTextComponent f = (JTextComponent) c;
                Row.Cell cell = Row.field(f.getText(), "Tap to write", null, s -> { setFieldText(f, s, true); focusLost(f); });
                cell.lines = true;
                row(depth).add(cell);
                return;
            }
            if (c instanceof JTextComponent) {  // read-only text: one row per paragraph (JTextPane/JTextArea "\n"); a click on it may open what is under it
                String t = ((JTextComponent) c).getText();
                Runnable tap = c.getMouseListeners().length > 0 ? () -> tapped(c) : null;
                int rows = 0;
                if (t != null && t.indexOf('<') < 0) {
                    for (String line : t.split("\n")) {
                        String s = clean(line);
                        if (s.isEmpty()) continue;
                        line(depth, c, s, null, tap);
                        if (++rows >= MAX_LIST_ROWS) break;
                    }
                }
                if (rows == 0 && !clean(t).isEmpty()) line(depth, c, clean(t), null, tap);
                return;
            }
            if (c instanceof JComboBox) {
                Object sel = ((JComboBox) c).getSelectedItem();
                button(depth, c, sel != null ? comboLabel((JComboBox) c, sel, ((JComboBox) c).getSelectedIndex()) : "...", false);
                return;
            }
            if (c instanceof javax.swing.JSpinner) {  // its value between a step down and one up
                javax.swing.JSpinner n = (javax.swing.JSpinner) c;
                boolean on = n.isEnabled();
                Row r = beside(depth, c);
                if (on) r.add(step(n, "-"));
                if (on && n.getValue() instanceof Number) {
                    Row.Cell f = Row.field(String.valueOf(n.getValue()), "", null, s -> spin(n, s));
                    f.max = MenuView.NUMBER;
                    r.add(f);
                } else r.add(Row.text(clean(String.valueOf(n.getValue())), on ? colour(c) : MenuView.GREY));
                if (on) r.add(step(n, "+"));
                return;
            }
            if (c instanceof JScrollPane) {
                walk(scrollPaneView((JScrollPane) c), depth);
                return;
            }
            if (c instanceof javax.swing.JList) {
                walkList((javax.swing.JList) c, depth);
                return;
            }
            if (c instanceof javax.swing.JTable) {
                walkTable((javax.swing.JTable) c, depth);
                return;
            }
            if (c instanceof javax.swing.JTabbedPane) {
                walkTabs((javax.swing.JTabbedPane) c, depth);
                return;
            }
            if (c.getMouseListeners().length > 0) {
                String t = labelText(c, new StringBuilder(), 0).toString().trim();
                if (!t.isEmpty()) {
                    line(depth, c, t, null, () -> tapped(c));
                    boolean was = said;
                    said = true;   // its labels are in the line
                    inside(c, depth);
                    said = was;
                    return;
                }
            }
            inside(c, depth);
        }

        private Row.Cell step(javax.swing.JSpinner n, String way) {
            return Row.button(way, () -> {
                Object to = way.equals("+") ? n.getNextValue() : n.getPreviousValue();
                if (to != null) n.setValue(to);   // at its limit it has none
            });
        }

        private void inside(Component c, int depth) {
            if (c instanceof Container) {
                Container k = (Container) c;
                if (k.getLayout() instanceof java.awt.CardLayout) {
                    walk(((java.awt.CardLayout) k.getLayout()).__visibleCard(k), depth + 1);
                    return;
                }
                for (Component child : k.getComponents()) walk(child, depth + 1);
            }
        }

        /**
         * JList: one selectable line per model element, the text the list's cell renderer produces
         * (desktop paints the renderer component per row; without a renderer, the element's toString).
         */
        @SuppressWarnings({"rawtypes", "unchecked"})
        private void walkList(javax.swing.JList list, int depth) {
            javax.swing.ListModel m = list.getModel();
            javax.swing.ListCellRenderer r = list.getCellRenderer();
            int n = m == null ? 0 : m.getSize(), sel = list.getSelectedIndex();
            for (int i = 0; i < n && i < MAX_LIST_ROWS && out.size() <= 3000; i++) {
                Object v = m.getElementAt(i);
                String t = "";
                java.awt.Color fg = null;
                java.awt.Image icon = null;
                if (r != null) {
                    try {
                        Component rc = r.getListCellRendererComponent(list, v, i, i == sel, false);
                        if (rc != null) {
                            t = labelText(rc, new StringBuilder(), 0).toString().trim();
                            if (rc instanceof JLabel) {
                                fg = rc.getForeground();
                                icon = image(((JLabel) rc).getIcon());  // Bank Memory's item images
                            }
                        }
                    } catch (Throwable e) {
                        Log.w(TAG, "list cell renderer threw: " + e);
                    }
                }
                if (t.isEmpty()) t = clean(String.valueOf(v));
                ListRow row = new ListRow(list, i);
                if (fg != null) row.setForeground(fg);
                line(depth, row, t, icon, () -> tapped(row));
                if (i == sel) last.cells.get(last.cells.size() - 1).colour = MenuView.YELLOW;
            }
            if (n > MAX_LIST_ROWS) line(depth, list, "(" + (n - MAX_LIST_ROWS) + " more)", null, null);
        }

        /** JTabbedPane: one header per tab (icon, else title; tooltip as a fallback), then the selected tab's content. */
        private void walkTabs(javax.swing.JTabbedPane pane, int depth) {
            int n = pane.getTabCount(), sel = pane.getSelectedIndex();
            for (int i = 0; i < n; i++) {
                TabHead h = new TabHead(pane, i);
                javax.swing.Icon icon = (javax.swing.Icon) pane.__tabIcons.get(i);  // headless JTabbedPane's tab lists
                if (icon(depth, h, image(icon), true)) continue;
                String t = clean((String) pane.__tabTitles.get(i));
                if (t.isEmpty()) t = clean((String) pane.__tabTips.get(i));
                if (t.isEmpty()) t = "Tab " + (i + 1);
                h.setText(t);
                button(depth, h, t, i == sel);
            }
            if (sel >= 0 && sel < n) walk((Component) pane.__tabComps.get(sel), depth + 1);
        }

        /** JTable: a header line of column names, then one text line per model row: its cells as their renderers say them, in the first one's colour. */
        private void walkTable(javax.swing.JTable table, int depth) {
            javax.swing.table.TableModel m = table.getModel();
            if (m == null) return;
            int cols = m.getColumnCount(), rows = m.getRowCount();
            StringBuilder h = new StringBuilder();
            for (int j = 0; j < cols; j++) h.append(j > 0 ? "  |  " : "").append(clean(m.getColumnName(j)));
            if (h.length() > 0) line(depth, table, h.toString(), null, null);
            for (int i = 0; i < rows && i < MAX_LIST_ROWS && out.size() <= 3000; i++) {
                StringBuilder r = new StringBuilder();
                JLabel line = new JLabel();
                for (int j = 0; j < cols; j++) {
                    Object v = m.getValueAt(i, j);
                    String t = v == null ? "" : clean(String.valueOf(v));
                    try {
                        Component k = j < table.getColumnModel().getColumnCount() ? table.getCellRenderer(i, j).getTableCellRendererComponent(table, v, false, false, i, j) : null;
                        if (k instanceof JLabel) {
                            t = clean(((JLabel) k).getText());
                            if (j == 0) line.setForeground(k.getForeground());
                        }
                    } catch (Throwable e) {
                        Log.w(TAG, "table cell renderer threw: " + e);
                    }
                    r.append(j > 0 ? "  |  " : "").append(t);
                }
                line(depth, line, r.toString(), null, null);
            }
        }
    }

    private static StringBuilder labelText(Component c, StringBuilder out, int found) {
        if (out.length() > 80 || c == null || !c.isVisible()) return out;
        if (c instanceof JLabel) {
            String t = clean(((JLabel) c).getText());
            if (!t.isEmpty()) out.append(out.length() > 0 ? "  " : "").append(t);
        } else if (c instanceof Container) {
            for (Component child : ((Container) c).getComponents()) labelText(child, out, found);
        }
        return out;
    }

    private static final Map<java.awt.Image, Row.Cell> pictures = new java.util.WeakHashMap<>();
    private static int nextPicture = 10000;   // past the cache's sprites

    /** An image as a cell, with a new id whenever its pixels are others: an item's (AsyncBufferedImage) are blank until the game renders them. Null: none. */
    private static Row.Cell picture(java.awt.Image img) {
        if (!(img instanceof java.awt.image.BufferedImage)) return null;
        java.awt.image.BufferedImage b = (java.awt.image.BufferedImage) img;
        int w = b.getWidth(), h = b.getHeight();
        if (w <= 0 || h <= 0 || w > 256 || h > 256) return null;
        int[] px = b.getRGB(0, 0, w, h, null, 0, w);
        int hash = java.util.Arrays.hashCode(px);
        Row.Cell had = pictures.get(img);
        if (had != null && had.value == hash) return had;
        Row.Cell c = Row.image(android.graphics.Bitmap.createBitmap(px, w, h, android.graphics.Bitmap.Config.ARGB_8888), nextPicture++, null);
        c.value = hash;
        pictures.put(img, c);
        return c;
    }

    private static java.awt.Image image(javax.swing.Icon icon) { return icon instanceof javax.swing.ImageIcon ? ((javax.swing.ImageIcon) icon).getImage() : null; }

    /**
     * ARGB the icon button is drawn on: the background of the icon component or, if it has none
     * of its own, its parent (Inventory Setups paints a slot's panel in the highlight colour when
     * the slot differs from the setup). 0 = the overlay's default.
     */
    private static int iconBackground(Component c) {
        for (Component p : new Component[] {c, c.getParent()}) {
            if (p == null) continue;
            try {
                if (!backgroundSet(p)) continue;  // the headless getBackground() is BLACK when unset
                java.awt.Color bg = p.getBackground();
                if (bg != null && bg.getAlpha() > 0) return bg.getRGB();
            } catch (Throwable ignored) {
            }
        }
        return 0;
    }

    private static java.lang.reflect.Field bgSetField;

    /** AWT's isBackgroundSet(): the generated headless Component keeps it in __BackgroundSet. */
    private static boolean backgroundSet(Component p) {
        try {
            if (bgSetField == null) {
                bgSetField = Component.class.getDeclaredField("__BackgroundSet");
                bgSetField.setAccessible(true);
            }
            return bgSetField.getBoolean(p);
        } catch (Throwable t) {
            return false;
        }
    }

    private static String text(Component c) {
        if (c instanceof AbstractButton) {
            String t = clean(((AbstractButton) c).getText());
            if (t.isEmpty() && c instanceof javax.swing.JComponent) t = clean(((javax.swing.JComponent) c).getToolTipText());
            return t.isEmpty() ? ">" : t;
        }
        if (c instanceof JLabel) return clean(((JLabel) c).getText());
        return c.getClass().getSimpleName();
    }

    private static Component scrollPaneView(JScrollPane p) {
        try {
            if (scrollView == null) {
                scrollView = JScrollPane.class.getDeclaredField("__ViewportView");
                scrollView.setAccessible(true);
            }
            Object v = scrollView.get(p);
            if (v instanceof Component) return (Component) v;
        } catch (Throwable ignored) {
        }
        Component[] cs = p.getViewport().getComponents();
        return cs.length > 0 ? cs[0] : null;
    }

    /** Strips HTML and the separators the model format uses. */
    static String clean(String s) {
        if (s == null) return "";
        if (s.indexOf('<') >= 0) {
            s = s.replaceAll("(?i)<br\\s*/?>", " ").replaceAll("<[^>]*>", "").replace("&nbsp;", " ")
                    .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&");
        }
        return s.replace('\t', ' ').replace('\n', ' ').trim();
    }

    // --- touch routing: what begins on the menu is the menu's, and no plugin's or the game's ---

    private static boolean ours;   // the touch that is down began on the menu
    static volatile int toGame;    // touches that did not

    private static void installTouchRouter() {
        new Handler(Looper.getMainLooper()).post(() -> {
            try {
                Activity a = currentActivity();
                if (a == null) return;   // it is ending already, and the game with it
                final Window w = a.getWindow();
                final Window.Callback orig = w.getCallback();
                InvocationHandler h = (proxy, m, args) -> {
                    if (m.getName().startsWith("dispatch") && m.getName().endsWith("Event")) lastInputMillis = android.os.SystemClock.uptimeMillis();
                    if (m.getName().equals("dispatchTouchEvent") && args != null && args[0] instanceof MotionEvent) {
                        MotionEvent e = (MotionEvent) args[0];
                        MenuView v = view;
                        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) ours = v != null && v.holds(e.getX(), e.getY());
                        if (ours) return m.invoke(orig, args);   // to the menu's views, which lie over the game's
                        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) toGame++;
                        noteTouch(e.getActionMasked(), e.getX(), e.getY());
                        if (TouchMouse.onTouch(e)) return true;
                    }
                    if (m.getName().equals("dispatchGenericMotionEvent") && args != null && args[0] instanceof MotionEvent
                            && ((MotionEvent) args[0]).getActionMasked() == MotionEvent.ACTION_SCROLL) {
                        // the game reads no wheel from ACTION_SCROLL: its notches go to the game's wheel field (desktop's sign: down is positive)
                        MotionEvent se = (MotionEvent) args[0];
                        float v = se.getAxisValue(MotionEvent.AXIS_VSCROLL);
                        int[] screen = Native.screenSize();
                        java.awt.Dimension cs = OverlayRenderer.canvasSize();
                        boolean at = screen != null && screen[0] > 0 && screen[1] > 0 && cs.width > 0;
                        if (v != 0) Native.addWheel(v > 0 ? -Math.max(1, Math.round(v)) : Math.max(1, Math.round(-v)),
                            at ? Math.round(se.getX() * cs.width / screen[0]) : -1, at ? Math.round(se.getY() * cs.height / screen[1]) : -1);
                    }
                    if (m.getName().equals("dispatchKeyEvent") && args != null && args[0] instanceof android.view.KeyEvent) {
                        android.view.KeyEvent e = (android.view.KeyEvent) args[0];
                        if (view != null && view.typing() && !e.isSystem()) {   // past the game's Activity, which reads every key that comes to it
                            view.findFocus().dispatchKeyEvent(e);
                            return true;
                        }
                        if (KeyRouter.onKey(e, orig)) return true;
                    }
                    try {
                        return m.invoke(orig, args);
                    } catch (InvocationTargetException ex) {
                        throw ex.getCause();
                    }
                };
                w.setCallback((Window.Callback) Proxy.newProxyInstance(Sidebar.class.getClassLoader(), new Class<?>[] {Window.Callback.class}, h));
                Log.i(TAG, "sidebar touch router installed on " + a.getClass().getName());
                try {
                    SafeArea.watch(a);
                } catch (Throwable t) {
                    Log.e(TAG, "the screen's safe area is not read", t);
                }
                try {
                    PromptEnter.install(a);
                } catch (Throwable t) {
                    Log.e(TAG, "prompt enter hook failed", t);
                }
            } catch (Throwable t) {
                Log.e(TAG, "sidebar touch router failed", t);
            }
        });
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static Activity currentActivity() throws Exception {
        Class<?> at = Class.forName("android.app.ActivityThread");
        Object thread = at.getMethod("currentActivityThread").invoke(null);
        Field f = at.getDeclaredField("mActivities");
        f.setAccessible(true);
        Map records = (Map) f.get(thread);
        for (Object r : records.values()) {
            Field af = r.getClass().getDeclaredField("activity");
            af.setAccessible(true);
            Activity a = (Activity) af.get(r);
            if (a != null && !a.isFinishing()) return a;
        }
        return null;
    }
}
