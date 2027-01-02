package javax.swing;

/** Android shim of javax.swing.MutableComboBoxModel. */
public interface MutableComboBoxModel<E> extends ComboBoxModel<E> {
    void addElement(E o);
    void removeElement(Object o);
    void insertElementAt(E o, int i);
    void removeElementAt(int i);
}
