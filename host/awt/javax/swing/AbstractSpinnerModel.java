package javax.swing;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.swing.event.ChangeEvent;
import javax.swing.event.ChangeListener;

/** Android shim of javax.swing.AbstractSpinnerModel. */
public abstract class AbstractSpinnerModel implements SpinnerModel, java.io.Serializable {
    private final List<ChangeListener> listeners = new CopyOnWriteArrayList<>();

    @Override public void addChangeListener(ChangeListener l) { if (l != null) listeners.add(l); }
    @Override public void removeChangeListener(ChangeListener l) { listeners.remove(l); }
    public ChangeListener[] getChangeListeners() { return listeners.toArray(new ChangeListener[0]); }
    protected void fireStateChanged() { for (ChangeListener l : listeners) l.stateChanged(new ChangeEvent(this)); }
}
