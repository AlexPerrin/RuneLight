package javax.swing;

import java.awt.ItemSelectable;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.ItemEvent;
import java.awt.event.ItemListener;
import java.util.List;
import java.util.Vector;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.swing.event.ListDataEvent;
import javax.swing.event.ListDataListener;
import javax.swing.plaf.ComboBoxUI;

/** Android shim of javax.swing.JComboBox: its model, and who is told of the choice. The RL menu opens its items as a list (Sidebar). */
@SuppressWarnings({"unchecked", "rawtypes"})
public class JComboBox<E> extends JComponent implements ItemSelectable, ListDataListener, ActionListener {
    protected ComboBoxModel dataModel;
    protected ListCellRenderer renderer = new DefaultListCellRenderer();
    protected int maximumRowCount = 8;
    protected Object selectedItemReminder;   // the choice its listeners know of
    private final List<ActionListener> actions = new CopyOnWriteArrayList<>();
    private final List<ItemListener> items = new CopyOnWriteArrayList<>();
    private boolean choosing, popup;
    private E prototype;
    private ComboBoxUI ui;

    public JComboBox() { this(new DefaultComboBoxModel()); }
    public JComboBox(E[] items) { this(new DefaultComboBoxModel(items.clone())); }
    public JComboBox(Vector<E> items) { this(new DefaultComboBoxModel(items)); }
    public JComboBox(ComboBoxModel model) { setModel(model); }

    public ComboBoxModel getModel() { return dataModel; }
    public void setModel(ComboBoxModel model) {
        if (dataModel != null) dataModel.removeListDataListener(this);
        dataModel = model;
        model.addListDataListener(this);
        selectedItemReminder = model.getSelectedItem();
    }

    public int getItemCount() { return dataModel.getSize(); }
    public E getItemAt(int i) { return (E) dataModel.getElementAt(i); }
    public void addItem(E o) { changing().addElement(o); }
    public void insertItemAt(E o, int i) { changing().insertElementAt(o, i); }
    public void removeItem(Object o) { changing().removeElement(o); }
    public void removeItemAt(int i) { changing().removeElementAt(i); }
    public void removeAllItems() {
        MutableComboBoxModel m = changing();
        if (m instanceof DefaultComboBoxModel) ((DefaultComboBoxModel) m).removeAllElements();
        else for (int n = m.getSize(); n > 0; n--) m.removeElementAt(0);
        selectedItemReminder = null;
    }
    private MutableComboBoxModel changing() {
        if (!(dataModel instanceof MutableComboBoxModel)) throw new RuntimeException("Cannot use this method with a non-Mutable data model.");
        return (MutableComboBoxModel) dataModel;
    }

    public Object getSelectedItem() { return dataModel.getSelectedItem(); }
    public Object[] getSelectedObjects() { return getSelectedItem() == null ? new Object[0] : new Object[] {getSelectedItem()}; }
    public int getSelectedIndex() {
        Object chosen = dataModel.getSelectedItem();
        for (int i = 0; i < dataModel.getSize(); i++) {
            Object o = dataModel.getElementAt(i);
            if (o != null && o.equals(chosen)) return i;
        }
        return -1;
    }
    public void setSelectedIndex(int i) {
        if (i < -1 || i >= dataModel.getSize()) throw new IllegalArgumentException("setSelectedIndex: " + i + " out of bounds");
        setSelectedItem(i == -1 ? null : dataModel.getElementAt(i));
    }
    /** As desktop's: what is not among the items is not chosen, and the action's listeners are told even of the same choice again. */
    public void setSelectedItem(Object o) {
        if (selectedItemReminder == null || !selectedItemReminder.equals(o)) {
            Object of = o;
            if (o != null) {
                int i = 0;
                while (i < dataModel.getSize() && !o.equals(dataModel.getElementAt(i))) i++;
                if (i == dataModel.getSize()) return;
                of = dataModel.getElementAt(i);
            }
            choosing = true;
            dataModel.setSelectedItem(of);
            choosing = false;
            if (selectedItemReminder != dataModel.getSelectedItem()) selectedItemChanged();
        }
        fireActionEvent();
    }

    protected void selectedItemChanged() {
        if (selectedItemReminder != null) fireItemStateChanged(new ItemEvent(this, ItemEvent.ITEM_STATE_CHANGED, selectedItemReminder, ItemEvent.DESELECTED));
        selectedItemReminder = dataModel.getSelectedItem();
        if (selectedItemReminder != null) fireItemStateChanged(new ItemEvent(this, ItemEvent.ITEM_STATE_CHANGED, selectedItemReminder, ItemEvent.SELECTED));
    }
    protected void fireItemStateChanged(ItemEvent e) { for (ItemListener l : items) l.itemStateChanged(e); }
    protected void fireActionEvent() {
        ActionEvent e = new ActionEvent(this, ActionEvent.ACTION_PERFORMED, "comboBoxChanged", System.currentTimeMillis(), 0);
        for (ActionListener l : actions) l.actionPerformed(e);
    }

    @Override public void contentsChanged(ListDataEvent e) {
        if (selectedItemReminder != null && selectedItemReminder.equals(dataModel.getSelectedItem())) return;
        selectedItemChanged();
        if (!choosing) fireActionEvent();
    }
    @Override public void intervalAdded(ListDataEvent e) { if (selectedItemReminder != dataModel.getSelectedItem()) selectedItemChanged(); }
    @Override public void intervalRemoved(ListDataEvent e) { contentsChanged(e); }
    @Override public void actionPerformed(ActionEvent e) {}

    public void addActionListener(ActionListener l) { if (l != null) actions.add(l); }
    public void removeActionListener(ActionListener l) { actions.remove(l); }
    public ActionListener[] getActionListeners() { return actions.toArray(new ActionListener[0]); }
    @Override public void addItemListener(ItemListener l) { if (l != null) items.add(l); }
    @Override public void removeItemListener(ItemListener l) { items.remove(l); }
    public ItemListener[] getItemListeners() { return items.toArray(new ItemListener[0]); }

    public ListCellRenderer getRenderer() { return renderer; }
    public void setRenderer(ListCellRenderer r) { renderer = r; }
    public int getMaximumRowCount() { return maximumRowCount; }
    public void setMaximumRowCount(int n) { maximumRowCount = n; }
    public E getPrototypeDisplayValue() { return prototype; }
    public void setPrototypeDisplayValue(E o) { prototype = o; }
    public boolean isPopupVisible() { return popup; }
    public void setPopupVisible(boolean on) { popup = on; }
    public ComboBoxUI getUI() { return ui; }
    public void setUI(ComboBoxUI ui) { this.ui = ui; }
}
