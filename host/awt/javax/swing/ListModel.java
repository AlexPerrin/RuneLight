package javax.swing;

import javax.swing.event.ListDataListener;

/** Android shim of javax.swing.ListModel. */
public interface ListModel<E> {
    int getSize();
    E getElementAt(int index);
    void addListDataListener(ListDataListener l);
    void removeListDataListener(ListDataListener l);
}
