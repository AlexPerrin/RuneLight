package javax.swing.event;

/** Android shim of javax.swing.event.ListDataListener. */
public interface ListDataListener extends java.util.EventListener {
    void intervalAdded(ListDataEvent e);
    void intervalRemoved(ListDataEvent e);
    void contentsChanged(ListDataEvent e);
}
