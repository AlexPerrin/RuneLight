package javax.swing;

import java.util.Collection;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Vector;

/** Android shim of javax.swing.DefaultListModel. */
public class DefaultListModel<E> extends AbstractListModel<E> {
    private final Vector<E> all = new Vector<>();

    @Override public int getSize() { return all.size(); }
    @Override public E getElementAt(int i) { return all.elementAt(i); }
    public int size() { return all.size(); }
    public boolean isEmpty() { return all.isEmpty(); }
    public E get(int i) { return all.get(i); }
    public E elementAt(int i) { return all.elementAt(i); }
    public E firstElement() { return all.firstElement(); }
    public E lastElement() { return all.lastElement(); }
    public Enumeration<E> elements() { return all.elements(); }
    public boolean contains(Object o) { return all.contains(o); }
    public int indexOf(Object o) { return all.indexOf(o); }
    public Object[] toArray() { return all.toArray(); }

    public void addElement(E e) { add(all.size(), e); }
    public void insertElementAt(E e, int i) { add(i, e); }
    public void add(int i, E e) {
        all.add(i, e);
        fireIntervalAdded(this, i, i);
    }
    public void addAll(Collection<? extends E> c) { addAll(all.size(), c); }
    public void addAll(int i, Collection<? extends E> c) {
        if (all.addAll(i, c)) fireIntervalAdded(this, i, i + c.size() - 1);
    }
    public E set(int i, E e) {
        E before = all.set(i, e);
        fireContentsChanged(this, i, i);
        return before;
    }
    public void setElementAt(E e, int i) { set(i, e); }
    public E remove(int i) {
        E e = all.remove(i);
        fireIntervalRemoved(this, i, i);
        return e;
    }
    public void removeElementAt(int i) { remove(i); }
    public boolean removeElement(Object o) {
        int i = all.indexOf(o);
        if (i >= 0) remove(i);
        return i >= 0;
    }
    public void removeRange(int from, int to) {
        all.subList(from, to + 1).clear();
        fireIntervalRemoved(this, from, to);
    }
    public void clear() { if (!all.isEmpty()) removeRange(0, all.size() - 1); }
    public void removeAllElements() { clear(); }
    @Override public String toString() { return all.toString(); }
}
