package javax.swing;

import java.util.Collections;
import java.util.Enumeration;
import java.util.Vector;

/** Android shim of javax.swing.ButtonGroup: of its buttons one is chosen, and stays so until another is. */
public class ButtonGroup implements java.io.Serializable {
    protected Vector<AbstractButton> buttons = new Vector<>();
    private AbstractButton chosen;

    public void add(AbstractButton b) {
        if (b == null) return;
        buttons.add(b);
        if (b.isSelected()) {
            if (chosen == null) chosen = b; else b.setSelected(false);
        }
        b.__group = this;
    }
    public void remove(AbstractButton b) {
        if (b == null) return;
        buttons.remove(b);
        if (b == chosen) chosen = null;
        b.__group = null;
    }
    public void clearSelection() {
        AbstractButton was = chosen;
        chosen = null;
        if (was != null) was.setSelected(false);
    }
    public Enumeration<AbstractButton> getElements() { return Collections.enumeration(buttons); }
    public int getButtonCount() { return buttons.size(); }

    /** One of them is set so (AbstractButton.setSelected): whether it then is. */
    boolean __choose(AbstractButton b, boolean on) {
        if (!on || b == chosen) return b == chosen;
        AbstractButton was = chosen;
        chosen = b;
        if (was != null) was.setSelected(false);
        return true;
    }
}
