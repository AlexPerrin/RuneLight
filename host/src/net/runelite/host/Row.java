package net.runelite.host;

import android.graphics.Bitmap;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** One line of the menu, as the page that holds it says it: made on the event thread, drawn by MenuView, its taps run back there. */
final class Row {
    enum Kind { TEXT, BUTTON, CHECK, FIELD, IMAGE, SLIDER, COLOUR }

    static final class Cell {
        final Kind kind;
        final String text;
        int colour;            // rgb of its text, 0 the kind's own; a COLOUR's own argb
        boolean on;            // a CHECK's state, a tab or choice that is the one chosen
        boolean bold;
        boolean lines;         // a FIELD of several lines
        boolean fill;          // takes what width the others leave
        int value, max;        // a SLIDER's
        String hint = "";      // what an empty FIELD asks for
        Bitmap image;
        int imageId;           // changes with the image's pixels
        Runnable tap, hold;    // hold: null for nothing but the tap's
        Consumer<String> typed, entered;   // a FIELD's text at each change, and when it is done
        Consumer<Integer> slid;

        Cell(Kind kind, String text) { this.kind = kind; this.text = text == null ? "" : text; }

        private boolean same(Cell o) {
            return kind == o.kind && (kind == Kind.FIELD || kind == Kind.SLIDER || text.equals(o.text)) && colour == o.colour && on == o.on && bold == o.bold
                && lines == o.lines && fill == o.fill && max == o.max && imageId == o.imageId && (tap == null) == (o.tap == null) && (hold == null) == (o.hold == null);
        }
    }

    final List<Cell> cells = new ArrayList<>();
    Runnable tap, hold;        // of the whole line
    int depth;

    Row add(Cell c) { cells.add(c); return this; }
    Row tap(Runnable r) { tap = r; return this; }

    static Cell text(String s, int colour) { Cell c = new Cell(Kind.TEXT, s); c.colour = colour & 0xffffff; c.fill = true; return c; }
    static Cell button(String s, Runnable tap) { Cell c = new Cell(Kind.BUTTON, s); c.tap = tap; return c; }
    static Cell check(boolean on, Runnable tap) { Cell c = new Cell(Kind.CHECK, ""); c.on = on; c.tap = tap; return c; }
    static Cell image(Bitmap b, int id, Runnable tap) { Cell c = new Cell(Kind.IMAGE, ""); c.image = b; c.imageId = id; c.tap = tap; return c; }
    static Cell field(String s, String hint, Consumer<String> typed, Consumer<String> entered) {
        Cell c = new Cell(Kind.FIELD, s);
        c.fill = true; c.hint = hint; c.typed = typed; c.entered = entered;
        return c;
    }

    /** Whether the view of one shows the other as it is: what is being typed or slid is the view's own. */
    boolean same(Row o) {
        if (cells.size() != o.cells.size() || depth != o.depth || (tap == null) != (o.tap == null) || (hold == null) != (o.hold == null)) return false;
        for (int i = 0; i < cells.size(); i++) if (!cells.get(i).same(o.cells.get(i))) return false;
        return true;
    }
}
