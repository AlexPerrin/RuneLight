package java.awt.event;

import java.awt.AWTEvent;
import java.awt.ItemSelectable;

/** Android shim of java.awt.event.ItemEvent: what was chosen, or no longer is. */
public class ItemEvent extends AWTEvent {
    public static final int ITEM_FIRST = 701, ITEM_LAST = 701, ITEM_STATE_CHANGED = 701, SELECTED = 1, DESELECTED = 2;

    private final Object item;
    private final int state;

    public ItemEvent(ItemSelectable source, int id, Object item, int state) {
        super(source, id);
        this.item = item;
        this.state = state;
    }

    public ItemSelectable getItemSelectable() { return source instanceof ItemSelectable ? (ItemSelectable) source : null; }
    public Object getItem() { return item; }
    public int getStateChange() { return state; }
}
