package javax.swing;

import java.util.ArrayList;
import java.util.List;
import javax.swing.event.ListDataEvent;
import javax.swing.event.ListDataListener;

/** Android shim of javax.swing.AbstractListModel. */
public abstract class AbstractListModel<E> implements ListModel<E>, java.io.Serializable {
    private final List<ListDataListener> listeners = new ArrayList<>();

    @Override public void addListDataListener(ListDataListener l) { if (l != null) listeners.add(l); }
    @Override public void removeListDataListener(ListDataListener l) { listeners.remove(l); }
    public ListDataListener[] getListDataListeners() { return listeners.toArray(new ListDataListener[0]); }

    protected void fireContentsChanged(Object source, int from, int to) { for (ListDataListener l : getListDataListeners()) l.contentsChanged(new ListDataEvent(source, ListDataEvent.CONTENTS_CHANGED, from, to)); }
    protected void fireIntervalAdded(Object source, int from, int to) { for (ListDataListener l : getListDataListeners()) l.intervalAdded(new ListDataEvent(source, ListDataEvent.INTERVAL_ADDED, from, to)); }
    protected void fireIntervalRemoved(Object source, int from, int to) { for (ListDataListener l : getListDataListeners()) l.intervalRemoved(new ListDataEvent(source, ListDataEvent.INTERVAL_REMOVED, from, to)); }
}
