package javax.swing;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.swing.event.ChangeEvent;
import javax.swing.event.ChangeListener;

/** Android shim of javax.swing.JSpinner: its model, and who is told of its value. The RL menu shows the value as a field between two buttons (Sidebar). */
public class JSpinner extends JComponent {
    private final List<ChangeListener> listeners = new CopyOnWriteArrayList<>();
    private final ChangeListener changed = e -> {
        for (ChangeListener l : listeners) l.stateChanged(new ChangeEvent(this));
    };
    private SpinnerModel model;
    private JComponent editor;

    public JSpinner() { this(new SpinnerNumberModel()); }
    public JSpinner(SpinnerModel model) {
        if (model == null) throw new NullPointerException("model cannot be null");
        this.model = model;
        model.addChangeListener(changed);
        editor = new DefaultEditor(this);
    }

    public SpinnerModel getModel() { return model; }
    public void setModel(SpinnerModel m) {
        if (m == null) throw new IllegalArgumentException("null model");
        model.removeChangeListener(changed);
        model = m;
        m.addChangeListener(changed);
        if (editor instanceof DefaultEditor) ((DefaultEditor) editor).stateChanged(null);
    }
    public Object getValue() { return model.getValue(); }
    public void setValue(Object o) { model.setValue(o); }
    public Object getNextValue() { return model.getNextValue(); }
    public Object getPreviousValue() { return model.getPreviousValue(); }

    public void addChangeListener(ChangeListener l) { if (l != null) listeners.add(l); }
    public void removeChangeListener(ChangeListener l) { listeners.remove(l); }
    public ChangeListener[] getChangeListeners() { return listeners.toArray(new ChangeListener[0]); }

    public JComponent getEditor() { return editor; }
    public void setEditor(JComponent e) { editor = e; }
    /** Nothing waits to be taken: what the player types is set as it is done. */
    public void commitEdit() throws java.text.ParseException {}

    /** Its text field holds the value; the player types in the menu's own. */
    public static class DefaultEditor extends JPanel implements ChangeListener {
        private final JSpinner of;
        private final JFormattedTextField field = new JFormattedTextField();

        public DefaultEditor(JSpinner of) {
            this.of = of;
            of.addChangeListener(this);
            stateChanged(null);
        }
        public JSpinner getSpinner() { return of; }
        public JFormattedTextField getTextField() { return field; }
        @Override public void stateChanged(ChangeEvent e) { field.setText(String.valueOf(of.getValue())); }
    }
}
