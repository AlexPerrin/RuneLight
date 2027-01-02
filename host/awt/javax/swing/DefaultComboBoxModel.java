package javax.swing;

import java.util.Arrays;
import java.util.Collection;
import java.util.Objects;
import java.util.Vector;

/** Android shim of javax.swing.DefaultComboBoxModel. */
public class DefaultComboBoxModel<E> extends AbstractListModel<E> implements MutableComboBoxModel<E>, java.io.Serializable {
    private final Vector<E> all;
    private Object selected;

    public DefaultComboBoxModel() { all = new Vector<>(); }
    public DefaultComboBoxModel(E[] items) { this(new Vector<>(Arrays.asList(items))); }
    public DefaultComboBoxModel(Vector<E> items) {
        all = items;
        if (!all.isEmpty()) selected = all.get(0);
    }

    @Override public int getSize() { return all.size(); }
    @Override public E getElementAt(int i) { return i >= 0 && i < all.size() ? all.get(i) : null; }
    public int getIndexOf(Object o) { return all.indexOf(o); }

    @Override public Object getSelectedItem() { return selected; }
    @Override public void setSelectedItem(Object o) {
        if (Objects.equals(selected, o)) return;
        selected = o;
        fireContentsChanged(this, -1, -1);
    }

    @Override public void addElement(E o) {
        all.add(o);
        fireIntervalAdded(this, all.size() - 1, all.size() - 1);
        if (all.size() == 1 && selected == null && o != null) setSelectedItem(o);
    }
    public void addAll(Collection<? extends E> c) {
        int from = all.size();
        if (all.addAll(c)) fireIntervalAdded(this, from, all.size() - 1);
    }
    @Override public void insertElementAt(E o, int i) {
        all.add(i, o);
        fireIntervalAdded(this, i, i);
    }
    @Override public void removeElementAt(int i) {
        if (getElementAt(i) == selected) setSelectedItem(i > 0 ? getElementAt(i - 1) : getElementAt(1));
        all.remove(i);
        fireIntervalRemoved(this, i, i);
    }
    @Override public void removeElement(Object o) {
        int i = all.indexOf(o);
        if (i >= 0) removeElementAt(i);
    }
    public void removeAllElements() {
        int n = all.size();
        all.clear();
        selected = null;
        if (n > 0) fireIntervalRemoved(this, 0, n - 1);
    }
}
