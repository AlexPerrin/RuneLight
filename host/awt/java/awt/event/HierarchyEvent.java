package java.awt.event;

import java.awt.AWTEvent;
import java.awt.Component;
import java.awt.Container;

/** Android shim of java.awt.event.HierarchyEvent: the host sends one as the menu shows a panel or leaves it. */
public class HierarchyEvent extends AWTEvent {
    public static final int HIERARCHY_FIRST = 1400, HIERARCHY_CHANGED = 1400, ANCESTOR_MOVED = 1401, ANCESTOR_RESIZED = 1402, HIERARCHY_LAST = 1402;
    public static final int PARENT_CHANGED = 1, DISPLAYABILITY_CHANGED = 2, SHOWING_CHANGED = 4;

    private final Component changed;
    private final Container parent;
    private final long flags;

    public HierarchyEvent(Component source, int id, Component changed, Container changedParent) { this(source, id, changed, changedParent, 0); }
    public HierarchyEvent(Component source, int id, Component changed, Container changedParent, long changeFlags) {
        super(source, id);
        this.changed = changed;
        parent = changedParent;
        flags = changeFlags;
    }
    public Component getComponent() { return source instanceof Component ? (Component) source : null; }
    public Component getChanged() { return changed; }
    public Container getChangedParent() { return parent; }
    public long getChangeFlags() { return flags; }
}
