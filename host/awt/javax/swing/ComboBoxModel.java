package javax.swing;

/** Android shim of javax.swing.ComboBoxModel. */
public interface ComboBoxModel<E> extends ListModel<E> {
    void setSelectedItem(Object o);
    Object getSelectedItem();
}
