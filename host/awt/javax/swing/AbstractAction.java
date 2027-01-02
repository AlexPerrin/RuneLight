package javax.swing;

import java.beans.PropertyChangeEvent;
import java.beans.PropertyChangeListener;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** Android shim of javax.swing.AbstractAction. */
public abstract class AbstractAction implements Action, Cloneable, java.io.Serializable {
    protected boolean enabled = true;
    private final Map<String, Object> values = new ConcurrentHashMap<>();
    private final List<PropertyChangeListener> listeners = new CopyOnWriteArrayList<>();

    public AbstractAction() {}
    public AbstractAction(String name) { putValue("Name", name); }
    public AbstractAction(String name, Icon icon) { this(name); putValue("SmallIcon", icon); }

    @Override public Object getValue(String key) { return key.equals("enabled") ? (Object) enabled : values.get(key); }
    @Override public void putValue(String key, Object value) {
        if (key.equals("enabled")) {
            setEnabled(!(value instanceof Boolean) || (Boolean) value);
            return;
        }
        Object before = value == null ? values.remove(key) : values.put(key, value);
        firePropertyChange(key, before, value);
    }
    @Override public boolean isEnabled() { return enabled; }
    @Override public void setEnabled(boolean on) {
        boolean before = enabled;
        enabled = on;
        firePropertyChange("enabled", before, on);
    }
    @Override public void addPropertyChangeListener(PropertyChangeListener l) { if (l != null) listeners.add(l); }
    @Override public void removePropertyChangeListener(PropertyChangeListener l) { listeners.remove(l); }
    protected void firePropertyChange(String key, Object before, Object after) {
        if (before != null && before.equals(after)) return;
        for (PropertyChangeListener l : listeners) l.propertyChange(new PropertyChangeEvent(this, key, before, after));
    }
}
