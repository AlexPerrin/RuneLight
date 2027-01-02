package javax.swing.event;

import javax.swing.text.Document;
import javax.swing.text.Element;

/** Android shim of javax.swing.event.DocumentEvent. */
public interface DocumentEvent {
    int getOffset();
    int getLength();
    Document getDocument();
    EventType getType();
    ElementChange getChange(Element of);

    final class EventType {
        public static final EventType INSERT = new EventType("INSERT"), REMOVE = new EventType("REMOVE"), CHANGE = new EventType("CHANGE");
        private final String name;
        private EventType(String name) { this.name = name; }
        @Override public String toString() { return name; }
    }

    interface ElementChange {
        Element getElement();
        int getIndex();
        Element[] getChildrenRemoved();
        Element[] getChildrenAdded();
    }
}
