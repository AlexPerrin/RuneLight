package java.awt.event;

import java.awt.AWTEvent;

/** Android shim of java.awt.event.ActionEvent: what was pressed and its command. */
public class ActionEvent extends AWTEvent {
    public static final int SHIFT_MASK = 1, CTRL_MASK = 2, META_MASK = 4, ALT_MASK = 8;
    public static final int ACTION_FIRST = 1001, ACTION_LAST = 1001, ACTION_PERFORMED = 1001;

    private final String command;
    private final long when;
    private final int modifiers;

    public ActionEvent(Object source, int id, String command) { this(source, id, command, 0); }
    public ActionEvent(Object source, int id, String command, int modifiers) { this(source, id, command, 0, modifiers); }
    public ActionEvent(Object source, int id, String command, long when, int modifiers) {
        super(source, id);
        this.command = command;
        this.when = when;
        this.modifiers = modifiers;
    }

    public String getActionCommand() { return command; }
    public long getWhen() { return when; }
    public int getModifiers() { return modifiers; }
}
