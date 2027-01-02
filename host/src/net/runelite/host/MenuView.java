package net.runelite.host;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import java.util.ArrayList;
import java.util.List;

/**
 * The RL menu on the screen, main thread alone: Android views over the game's surface, drawn with the game's own sprites and fonts
 * (GameArt). A stone at the left opens it, as the game's stones open its side panels; whatever can be tapped is 48 dp each way or more.
 * What it shows is Sidebar's: pages of rows, sent as they change.
 */
final class MenuView extends FrameLayout {
    static final int ORANGE = 0xff981f, YELLOW = 0xffff00, WHITE = 0xffffff, GREY = 0x9f9f9f;

    /** All that is on show. */
    static final class Shown {
        boolean open, shift, back;
        String title = "";
        final List<Row.Cell> tabs = new ArrayList<>();
        List<Row> pinned = new ArrayList<>(), rows = new ArrayList<>();
        int page;                          // another one: shown from its top
        List<String> strip = new ArrayList<>();   // what plugins add to the game's menu, under it
        float[] stripAt;                   // the game's menu, which it stands by: x0, y0, x1, y1 as shares of the window
    }

    final int k, target;
    private final Shown[] shown = {new Shown()};
    final LinearLayout stones, panel, pinned, rows, strip;
    private final LinearLayout tabs;
    final Scroll scroll;
    final Scroll tabScroll;
    final Words title;
    private final View head, back;
    private final Stone rl, shift;
    final Activity activity;
    int keyboard;              // how much of the window's bottom it covers
    int shows;                 // how often show() ran

    MenuView(Activity a) {
        super(a);
        activity = a;
        float dp = a.getResources().getDisplayMetrics().density;
        k = Math.max(1, Math.round(dp * 1.1f));
        target = (int) Math.ceil(48 * dp);

        stones = new LinearLayout(a);
        rl = new Stone(a, Row.text("RL", 0));
        rl.setOnClickListener(v -> Sidebar.toggle());
        shift = new Stone(a, Row.text("Shift", 0));
        shift.setOnClickListener(v -> Sidebar.toggleShift());
        stones.addView(rl, target, target);
        stones.addView(shift, target, target);
        addView(stones, new LayoutParams(2 * target, target));

        panel = new LinearLayout(a);
        panel.setClickable(true);          // nothing that falls on it goes on to the game
        tabs = column(a);
        tabScroll = new Scroll(a, false);
        tabScroll.addView(tabs);
        panel.addView(tabScroll, new LinearLayout.LayoutParams(target, LayoutParams.MATCH_PARENT));
        LinearLayout body = column(a);
        body.setBackground(new GameArt.Panel(k));
        int edge = (GameArt.FRAME + 1) * k;
        body.setPadding(edge, edge, edge, edge);
        LinearLayout head = new LinearLayout(a);
        this.head = head;
        back = new Sprite(a, GameArt.BACK);
        back.setContentDescription("Back");
        back.setOnClickListener(v -> Sidebar.back());
        head.addView(back, target, target);
        title = new Words(a, GameArt.bold, k);
        title.centre = true;
        head.addView(title, new LinearLayout.LayoutParams(0, target, 1));
        View close = new Sprite(a, GameArt.CLOSE);
        close.setContentDescription("Close");
        close.setOnClickListener(v -> Sidebar.toggle());
        head.addView(close, target, target);
        body.addView(head, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, target));
        pinned = column(a);
        body.addView(pinned, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        rows = column(a);
        scroll = new Scroll(a, true);
        scroll.addView(rows);
        body.addView(scroll, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
        panel.addView(body, new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1));
        addView(panel);

        strip = column(a);
        strip.setBackground(new GameArt.Panel(k));
        strip.setPadding(edge, edge, edge, edge);
        addView(strip);
        show(new Shown());
    }

    private static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    // --- where it is ---

    @Override public WindowInsets onApplyWindowInsets(WindowInsets in) {
        keyboard = Build.VERSION.SDK_INT >= 30 ? in.getInsets(WindowInsets.Type.ime()).bottom : 0;   // before, Android itself pans the window to the field
        post(this::place);
        return in;
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { post(this::place); }

    /** Where the two stones are, as shares of the window: x0, y0, x1, y1. */
    static volatile float[] stonesAt = new float[4];

    /** All of it within the safe area, above the keyboard, and clear of the game's own buttons (GameHud). */
    void place() {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        java.awt.Rectangle safe = SafeArea.of(new java.awt.Dimension(w, h));
        int bottom = Math.min(safe.y + safe.height, h - keyboard), right = safe.x + safe.width;
        Rect r = GameHud.nearest(w, h, new Rect(safe.x, safe.y, right, safe.y + safe.height), 2 * target, target, safe.x, Math.max(safe.y, Math.min(Math.round(h * 0.29f), safe.y + safe.height - target)));
        at(stones, r.left, r.top, r.width(), r.height());
        stonesAt = new float[] {r.left / (float) w, r.top / (float) h, r.right / (float) w, r.bottom / (float) h};
        Rect room = new Rect(safe.x, safe.y, right, bottom);
        int wide = Math.min(safe.width, Math.max(7 * target, Math.min(9 * target, safe.width * 9 / 20))), narrow = Math.min(wide, 6 * target);
        r = GameHud.column(w, h, room, wide, 5 * target);
        if (r == null) r = GameHud.column(w, h, room, narrow, 5 * target);
        if (r == null) r = GameHud.column(w, h, room, narrow, 2 * target);   // over the keyboard: a field and what it finds
        if (r == null) r = new Rect(safe.x, safe.y, safe.x + wide, bottom);
        at(panel, r.left, r.top, r.width(), r.height());
        head.setVisibility(keyboard > 0 && r.height() < 5 * target ? GONE : VISIBLE);
        float[] f = shown[0].stripAt;
        if (f != null) {
            Rect s = new Rect(Math.round(f[0] * w), Math.round(f[1] * h), Math.round(f[2] * w), Math.round(f[3] * h));
            int width = Math.max(s.width(), 3 * target), height = shown[0].strip.size() * target + strip.getPaddingTop() + strip.getPaddingBottom();
            int y = s.bottom + height <= bottom ? s.bottom : s.top - height;   // under the game's menu, above it when there is no room
            at(strip, Math.max(safe.x, Math.min(s.left, safe.x + safe.width - width)), Math.max(safe.y, Math.min(y, bottom - height)), width, height);
        }
    }

    private static void at(View v, int x, int y, int w, int h) {
        LayoutParams p = (LayoutParams) v.getLayoutParams();
        if (p.leftMargin == x && p.topMargin == y && p.width == w && p.height == h) return;
        p.leftMargin = x; p.topMargin = y; p.width = w; p.height = h;
        v.setLayoutParams(p);
    }

    /** Whether a touch at that point of the window is ours. */
    boolean holds(float x, float y) {
        for (View v : new View[] {stones, panel, strip})
            if (v.getVisibility() == VISIBLE && x >= v.getLeft() && x < v.getRight() && y >= v.getTop() && y < v.getBottom()) return true;
        return false;
    }

    // --- what it shows ---

    void show(Shown s) {
        Shown was = shown[0];
        shown[0] = s;
        stones.setVisibility(s.open ? GONE : VISIBLE);
        panel.setVisibility(s.open ? VISIBLE : GONE);
        shift.chosen(s.shift);
        if (!s.open) typingEnds();
        title.set(s.title, ORANGE);
        back.setVisibility(s.back ? VISIBLE : INVISIBLE);
        boolean other = s.page != was.page;
        if (other) typingEnds();
        fillTabs(s.tabs);
        fill(pinned, s.pinned, other);
        fill(rows, s.rows, other);
        if (other) scroll.scrollTo(0, 0);
        strip.setVisibility(s.strip.isEmpty() ? GONE : VISIBLE);
        if (!s.strip.equals(was.strip)) {
            strip.removeAllViews();
            for (int i = 0; i < s.strip.size(); i++) {
                final int n = i;
                Row r = new Row().add(Row.text(s.strip.get(i), 0x00ffff)).tap(() -> Sidebar.stripTapped(n));
                strip.addView(new Line(getContext(), r), new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, target));
            }
        }
        place();
        shows++;
    }

    private void fillTabs(List<Row.Cell> now) {
        while (tabs.getChildCount() > now.size()) tabs.removeViewAt(tabs.getChildCount() - 1);
        for (int i = 0; i < now.size(); i++) {
            Stone old = (Stone) tabs.getChildAt(i);
            if (old == null) tabs.addView(old = new Stone(getContext(), now.get(i)), target, target);
            old.set(now.get(i));
        }
    }

    /** The lines that are the same stay as they are, with what is typed in them; those between the first and the last that are not are made again. */
    private void fill(LinearLayout in, List<Row> now, boolean all) {
        int n = in.getChildCount(), head = 0, tail = 0;
        if (all) { in.removeAllViews(); n = 0; }
        while (head < n && head < now.size() && ((Line) in.getChildAt(head)).row.same(now.get(head))) ((Line) in.getChildAt(head)).set(now.get(head++));
        while (tail < n - head && tail < now.size() - head && ((Line) in.getChildAt(n - 1 - tail)).row.same(now.get(now.size() - 1 - tail)))
            ((Line) in.getChildAt(n - 1 - tail)).set(now.get(now.size() - 1 - tail++));
        in.removeViews(head, n - head - tail);
        for (int i = head; i < now.size() - tail; i++)
            in.addView(new Line(getContext(), now.get(i)), i, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    /** Whether a field of ours has the keyboard: its keys are then not the game's. */
    boolean typing() { return findFocus() instanceof Field; }

    private void typingEnds() {
        View f = findFocus();
        if (!(f instanceof Field)) return;
        f.clearFocus();
        keys().hideSoftInputFromWindow(f.getWindowToken(), 0);
    }

    private InputMethodManager keys() { return (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE); }

    // --- the parts ---

    /** Text in a font of the game's, over as many lines as its width asks for. */
    static class Words extends View {
        final GameArt.Font font;
        final int k;
        String text = "";
        int rgb = WHITE;
        boolean centre;
        private List<int[]> lines = new ArrayList<>();

        Words(Context c, GameArt.Font font, int k) { super(c); this.font = font; this.k = k; }

        void set(String s, int colour) {
            if (s.equals(text) && colour == rgb) return;
            text = s; rgb = colour;
            setContentDescription(s);
            requestLayout();
            invalidate();
        }

        int line() { return (font.height + 4) * k; }

        @Override protected void onMeasure(int ws, int hs) {
            int side = getPaddingLeft() + getPaddingRight(), high = getPaddingTop() + getPaddingBottom();
            int most = MeasureSpec.getMode(ws) == MeasureSpec.UNSPECIFIED ? 1 << 20 : MeasureSpec.getSize(ws);
            lines = font.lines(text, Math.max(1, (most - side) / k - 1));
            int w = 0;
            for (int[] l : lines) w = Math.max(w, (font.width(text.substring(l[0], l[1])) + 1) * k);
            int h = lines.size() * line() + high;
            setMeasuredDimension(MeasureSpec.getMode(ws) == MeasureSpec.EXACTLY ? most : Math.min(most, Math.max(getSuggestedMinimumWidth(), w + side)),
                MeasureSpec.getMode(hs) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(hs) : Math.max(getSuggestedMinimumHeight(), h));
        }

        @Override protected void onDraw(Canvas c) {
            int y = (getHeight() - lines.size() * line()) / 2 + 2 * k;
            for (int[] l : lines) {
                String s = text.substring(l[0], l[1]);
                int x = centre ? (getWidth() - font.width(s) * k) / 2 : getPaddingLeft();
                font.draw(c, s, x, y, k, rgb);
                y += line();
            }
        }
    }

    /** A sprite of the cache in the middle of its place, at the size it has in the game or what fits. */
    class Sprite extends View {
        final int id;
        Sprite(Context c, int id) { super(c); this.id = id; }
        @Override protected void onDraw(Canvas c) { picture(c, GameArt.sprite(id), getWidth(), getHeight()); }
    }

    private final Paint pixels = new Paint();

    private void picture(Canvas c, Bitmap b, int w, int h) {
        if (b == null) return;
        int s = Math.max(1, Math.min(k, Math.min(w / b.getWidth(), h / b.getHeight())));
        int x = (w - b.getWidth() * s) / 2, y = (h - b.getHeight() * s) / 2;
        pixels.setFilterBitmap(false);
        c.drawBitmap(b, null, new Rect(x, y, x + b.getWidth() * s, y + b.getHeight() * s), pixels);
    }

    /** One of the game's stones: red while it is the one chosen. */
    final class Stone extends View {
        private Row.Cell cell;
        Stone(Context c, Row.Cell cell) {
            super(c);
            this.cell = cell;
            setContentDescription(cell.text);
            setOnClickListener(v -> Sidebar.run(this.cell.tap));
        }
        void set(Row.Cell now) {
            if (now.on != cell.on || now.imageId != cell.imageId) invalidate();
            cell = now;
            setContentDescription(now.text);
        }
        void chosen(boolean on) { if (cell.on != on) { cell.on = on; invalidate(); } }
        @Override public void setPressed(boolean p) { super.setPressed(p); invalidate(); }
        @Override protected void onDraw(Canvas c) {
            GameArt.stretch(c, cell.on || isPressed() ? GameArt.STONE_PRESSED : GameArt.STONE, 0, 0, getWidth(), getHeight());
            if (cell.image != null) { picture(c, cell.image, getWidth() - 6 * k, getHeight() - 6 * k, 3 * k); return; }
            String s = GameArt.plain.width(cell.text) * k > getWidth() - 4 * k ? cell.text.substring(0, Math.min(3, cell.text.length())) : cell.text;
            GameArt.plain.draw(c, s, (getWidth() - GameArt.plain.width(s) * k) / 2, (getHeight() - GameArt.plain.height * k) / 2, k, ORANGE);
        }
        private void picture(Canvas c, Bitmap b, int w, int h, int off) {
            c.save();
            c.translate(off, off);
            MenuView.this.picture(c, b, w, h);
            c.restore();
        }
    }

    /** A list that a drag scrolls and a fling carries on, with the game's scrollbar beside it. */
    final class Scroll extends ScrollView {
        private final int bar;
        private final Paint shade = new Paint();
        private boolean held;
        Scroll(Context c, boolean withBar) {
            super(c);
            shade.setColor(0xa0000000);
            bar = withBar ? 16 * k : 0;
            setPadding(0, 0, bar, 0);
            setVerticalScrollBarEnabled(false);
            setOverScrollMode(OVER_SCROLL_NEVER);
            setFillViewport(true);
            setSmoothScrollingEnabled(false);   // else, as it shrinks, it glides to where the field was before its rows were laid out anew
        }
        private int range() { return getChildCount() == 0 ? 0 : Math.max(0, getChildAt(0).getHeight() - getHeight()); }
        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) held = bar > 0 && e.getX() >= getWidth() - bar && range() > 0;
            return held || super.onInterceptTouchEvent(e);
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) held = bar > 0 && e.getX() >= getWidth() - bar && range() > 0;
            if (!held) return super.onTouchEvent(e);
            int arrow = 16 * k, track = getHeight() - 2 * arrow, grip = grip(track);
            scrollTo(0, Math.round(range() * Math.max(0, Math.min(1, (e.getY() - arrow - grip / 2f) / Math.max(1, track - grip)))));
            return true;
        }
        private int grip(int track) { return Math.max(16 * k, (int) ((long) track * getHeight() / Math.max(1, getChildAt(0).getHeight()))); }
        @Override protected void onScrollChanged(int l, int t, int ol, int ot) { super.onScrollChanged(l, t, ol, ot); invalidate(); }
        /** As the keyboard takes of its height, and as one types: the field stays in sight, and one that is taller than the list its caret's line. */
        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            View f = findFocus();
            if (!(f instanceof Field) || !changed && !((Field) f).typed) return;
            ((Field) f).typed = false;
            Rect at = f.getHeight() <= getHeight() ? new Rect(0, 0, f.getWidth(), f.getHeight()) : ((Field) f).caret();
            offsetDescendantRectToMyCoords(f, at);
            scrollTo(0, Math.max(at.bottom - getHeight(), Math.min(getScrollY(), at.top)));   // in this layout, so no frame shows it covered
        }
        /** Without a bar: an arrow on a shade at the end that has more beyond it. */
        private void more(Canvas c) {
            int size = 16 * k, x = (getWidth() - size) / 2, top = getScrollY(), end = top + getHeight();
            if (top > 0) { c.drawRect(0, top, getWidth(), top + size, shade); GameArt.stretch(c, GameArt.BAR_UP, x, top, x + size, top + size); }
            if (top < range()) { c.drawRect(0, end - size, getWidth(), end, shade); GameArt.stretch(c, GameArt.BAR_DOWN, x, end - size, x + size, end); }
        }
        @Override public void draw(Canvas c) {
            super.draw(c);
            if (range() == 0) return;
            if (bar == 0) { more(c); return; }
            int x = getWidth() - bar, top = getScrollY(), h = getHeight(), arrow = 16 * k, track = h - 2 * arrow, grip = grip(track);
            int y = top + arrow + (int) ((long) (track - grip) * getScrollY() / range()), cap = 5 * k;
            GameArt.stretch(c, GameArt.BAR, x, top + arrow, getWidth(), top + h - arrow);
            GameArt.stretch(c, GameArt.BAR_UP, x, top, getWidth(), top + arrow);
            GameArt.stretch(c, GameArt.BAR_DOWN, x, top + h - arrow, getWidth(), top + h);
            GameArt.stretch(c, GameArt.GRIP, x, y + cap, getWidth(), y + grip - cap);
            GameArt.stretch(c, GameArt.GRIP_TOP, x, y, getWidth(), y + cap);
            GameArt.stretch(c, GameArt.GRIP_END, x, y + grip - cap, getWidth(), y + grip);
        }
    }

    /** A row: its cells beside each other, on further lines where the width is not enough. */
    final class Line extends ViewGroup {
        Row row;
        private final int gap = 3 * k;
        private final Paint rule = new Paint();

        Line(Context c, Row r) {
            super(c);
            row = r;
            setWillNotDraw(false);
            for (int i = 0; i < r.cells.size(); i++) addView(view(c, i));
            if (r.tap != null) setOnClickListener(v -> Sidebar.run(row.tap));
            if (r.hold != null) setOnLongClickListener(v -> { Sidebar.run(row.hold); return true; });
            setMinimumHeight(r.tap != null ? target : 0);
            setPadding(gap + Math.min(4, r.depth) * 4 * k, 0, gap, 0);
        }

        /** The same row as made now: its taps are the new one's. */
        void set(Row now) {
            row = now;
            for (int i = 0; i < getChildCount(); i++) if (getChildAt(i) instanceof Field) ((Field) getChildAt(i)).set(now.cells.get(i));
                else if (getChildAt(i) instanceof Slider) ((Slider) getChildAt(i)).set(now.cells.get(i));
        }

        private View view(Context c, final int i) {
            Row.Cell cell = row.cells.get(i);
            View v;
            switch (cell.kind) {
                case BUTTON: {
                    Words w = new Words(c, GameArt.plain, k) {
                        @Override public void setPressed(boolean p) { super.setPressed(p); setBackground(new GameArt.Slab(p || cell.on ? GameArt.SLAB_PRESSED : GameArt.SLAB, k)); }
                    };
                    w.centre = true;
                    w.setBackground(new GameArt.Slab(cell.on ? GameArt.SLAB_PRESSED : GameArt.SLAB, k));
                    w.setPadding(6 * k, 3 * k, 6 * k, 3 * k);
                    w.setMinimumWidth(target);
                    w.setMinimumHeight(target);
                    w.set(cell.text, cell.colour != 0 ? cell.colour : ORANGE);
                    v = w;
                    break;
                }
                case CHECK: v = new Sprite(c, cell.on ? GameArt.ON : GameArt.OFF); break;
                case FIELD: v = new Field(c, cell); break;
                case SLIDER: v = new Slider(c, cell); break;
                case IMAGE:
                    v = new View(c) {
                        @Override protected void onDraw(Canvas cv) { picture(cv, cell.image, getWidth(), getHeight()); }
                    };
                    if (cell.on || cell.colour != 0) v.setBackground(cell.on ? new GameArt.Slab(GameArt.SLAB_PRESSED, k) : new android.graphics.drawable.ColorDrawable(cell.colour));
                    break;
                case COLOUR:
                    v = new View(c);
                    v.setBackground(new Swatch(cell.colour, cell.on, k));
                    break;
                default: {
                    Words w = new Words(c, cell.bold ? GameArt.bold : GameArt.plain, k);
                    w.setPadding(0, k, 0, k);
                    w.set(cell.text, cell.colour != 0 ? cell.colour : WHITE);
                    v = w;
                }
            }
            if (cell.tap != null) v.setOnClickListener(x -> {
                View f = MenuView.this.findFocus();
                if (f instanceof Field && ((Field) f).cell.max == NUMBER) typingEnds();   // a number typed is taken before what is tapped: "+" goes on from it
                Sidebar.run(row.cells.get(i).tap);
            });
            if (cell.hold != null) v.setOnLongClickListener(x -> { Sidebar.run(row.cells.get(i).hold); return true; });
            return v;
        }

        private boolean square(Row.Cell c) { return c.kind == Row.Kind.CHECK || c.kind == Row.Kind.COLOUR || c.kind == Row.Kind.IMAGE; }

        private int[] x, y;

        @Override protected void onMeasure(int ws, int hs) {
            int wide = MeasureSpec.getSize(ws), room = wide - getPaddingLeft() - getPaddingRight(), n = getChildCount();
            int[] need = new int[n];
            x = new int[n]; y = new int[n];
            for (int i = 0; i < n; i++) {
                Row.Cell c = row.cells.get(i);
                if (square(c)) {
                    int side = c.kind == Row.Kind.IMAGE && c.tap == null && c.image != null ? Math.min(target, Math.max(c.image.getWidth(), c.image.getHeight()) * k) : target;
                    getChildAt(i).measure(MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY));
                } else getChildAt(i).measure(MeasureSpec.makeMeasureSpec(room, MeasureSpec.AT_MOST), MeasureSpec.UNSPECIFIED);
                need[i] = getChildAt(i).getMeasuredWidth();
                if (c.fill && n > 1) need[i] = Math.min(need[i], room * 9 / 20);
            }
            int top = 0;
            for (int from = 0; from < n; ) {
                int to = from, used = 0, fills = 0;
                while (to < n && (to == from || used + gap + need[to] <= room)) {
                    used += need[to] + (to > from ? gap : 0);
                    if (row.cells.get(to).fill) fills++;
                    to++;
                }
                int high = 0;
                for (int i = from; i < to; i++) {
                    View v = getChildAt(i);
                    if (row.cells.get(i).fill) v.measure(MeasureSpec.makeMeasureSpec(need[i] + Math.max(0, room - used) / fills, MeasureSpec.EXACTLY), MeasureSpec.UNSPECIFIED);
                    high = Math.max(high, v.getMeasuredHeight());
                }
                if (from == 0 && to == n) high = Math.max(high, getSuggestedMinimumHeight());
                int at = getPaddingLeft();
                for (int i = from; i < to; i++) {
                    x[i] = at; y[i] = top + (high - getChildAt(i).getMeasuredHeight()) / 2;
                    at += getChildAt(i).getMeasuredWidth() + gap;
                }
                top += high + (to < n ? gap : 0);
                from = to;
            }
            setMeasuredDimension(wide, Math.max(top, getSuggestedMinimumHeight()) + 2 * k);
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                v.layout(x[i], y[i] + k, x[i] + v.getMeasuredWidth(), y[i] + k + v.getMeasuredHeight());
            }
        }

        @Override public void setPressed(boolean p) { super.setPressed(p); invalidate(); }
        @Override public void dispatchSetPressed(boolean p) {}   // the row's tap is not its button's

        @Override protected void onDraw(Canvas c) {
            if (row.tap == null) return;
            rule.setColor(isPressed() ? 0x30ffffff : 0x30000000);
            c.drawRect(0, isPressed() ? 0 : getHeight() - k, getWidth(), getHeight(), rule);
        }
    }

    /** A colour as the game shows one, over light and dark so that its opacity is seen. */
    static final class Swatch extends GameArt.Art {
        private final int argb, k;
        private final boolean on;
        private final Paint p = new Paint();
        Swatch(int argb, boolean on, int k) { this.argb = argb; this.on = on; this.k = k; }
        @Override public void draw(Canvas c) {
            Rect r = new Rect(getBounds());
            r.inset(3 * k, 3 * k);
            p.setColor(on ? 0xffffffff : 0xff000000);
            c.drawRect(r, p);
            r.inset(k, k);
            p.setColor(0xffffffff);
            c.drawRect(r, p);
            p.setColor(0xff000000);
            c.drawRect(r.left, r.top, r.centerX(), r.bottom, p);
            p.setColor(argb);
            c.drawRect(r, p);
        }
    }

    /** A value slid along the track of the game's scrollbar. */
    final class Slider extends View {
        private Row.Cell cell;
        private int value;
        private boolean held;
        Slider(Context c, Row.Cell cell) { super(c); this.cell = cell; value = cell.value; }
        void set(Row.Cell now) { cell = now; if (!held && value != now.value) { value = now.value; invalidate(); } }
        @Override protected void onMeasure(int ws, int hs) { setMeasuredDimension(MeasureSpec.getSize(ws), target); }
        @Override public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            held = a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE;
            getParent().requestDisallowInterceptTouchEvent(held);
            if (a == MotionEvent.ACTION_CANCEL) return true;
            int knob = 16 * k, now = Math.round(cell.max * Math.max(0, Math.min(1, (e.getX() - knob / 2f) / Math.max(1, getWidth() - knob))));
            if (now != value) {
                value = now;
                invalidate();
                final java.util.function.Consumer<Integer> to = cell.slid;
                Sidebar.run(() -> to.accept(now));
            }
            return true;
        }
        @Override protected void onDraw(Canvas c) {
            int knob = 16 * k, mid = getHeight() / 2, x = (getWidth() - knob) * value / Math.max(1, cell.max);
            pixels.setColor(0xff000000);
            c.drawRect(0, mid - 4 * k, getWidth(), mid + 4 * k, pixels);
            pixels.setColor(0xff2e2b23);
            c.drawRect(k, mid - 3 * k, getWidth() - k, mid + 3 * k, pixels);
            Drawable d = new GameArt.Slab(held ? GameArt.SLAB_PRESSED : GameArt.SLAB, k);
            d.setBounds(x, mid - 10 * k, x + knob, mid + 10 * k);
            d.draw(c);
        }
    }

    /** What is typed, in the game's font: Android's own editing and keyboard, drawn by us. */
    final class Field extends EditText {
        private Row.Cell cell;
        private List<int[]> lines = new ArrayList<>();
        private boolean setting;
        boolean typed;                     // since it was last laid out

        Field(Context c, Row.Cell cell) {
            super(c);
            this.cell = cell;
            setBackground(null);
            setPadding(5 * k, 4 * k, 5 * k, 4 * k);
            setInputType(cell.max == NUMBER ? InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED | InputType.TYPE_NUMBER_FLAG_DECIMAL
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | (cell.lines ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
            setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN | (cell.lines ? EditorInfo.IME_ACTION_NONE : EditorInfo.IME_ACTION_DONE));
            setContentDescription(cell.hint);
            setText(cell.text);
            addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int st, int n, int a) {}
                @Override public void onTextChanged(CharSequence s, int st, int b, int n) {}
                @Override public void afterTextChanged(Editable s) {
                    typed = true;
                    requestLayout();
                    final java.util.function.Consumer<String> to = Field.this.cell.typed;
                    final String now = s.toString();
                    if (!setting && to != null) Sidebar.run(() -> to.accept(now));
                }
            });
            setOnEditorActionListener((v, action, e) -> {
                if (Field.this.cell.lines) return false;
                typingEnds();
                return true;
            });
            setOnFocusChangeListener((v, on) -> {
                if (Build.VERSION.SDK_INT >= 30) activity.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED   // the menu makes room itself: the game stays where it is
                    | (on ? WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING : WindowManager.LayoutParams.SOFT_INPUT_ADJUST_UNSPECIFIED));
                if (on) return;
                final java.util.function.Consumer<String> to = Field.this.cell.entered;
                final String now = getText().toString();
                if (to != null) Sidebar.run(() -> to.accept(now));
            });
        }

        void set(Row.Cell now) {
            cell = now;
            if (isFocused() || now.text.contentEquals(getText())) return;
            setting = true;
            setText(now.text);
            setting = false;
        }

        private GameArt.Font font() { return GameArt.plain; }
        private int line() { return (font().height + 4) * k; }
        private int inner() { return getWidth() - getPaddingLeft() - getPaddingRight(); }

        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws);
            lines = font().lines(getText(), cell.lines ? Math.max(1, (w - getPaddingLeft() - getPaddingRight()) / k - 4) : Integer.MAX_VALUE);
            setMeasuredDimension(w, Math.max(target, (cell.lines ? Math.max(3, lines.size()) : 1) * line() + getPaddingTop() + getPaddingBottom()));
        }

        /** The line its caret is on. */
        Rect caret() {
            int n = 0;
            while (n < lines.size() - 1 && getSelectionEnd() > lines.get(n)[1]) n++;
            return new Rect(0, first() + n * line() - 2 * k, getWidth(), first() + (n + 1) * line());
        }

        /** Android's own lines are not those drawn here: the list keeps the caret in sight. */
        @Override public boolean bringPointIntoView(int offset) { return false; }

        /** How far the one line is moved left for its caret to be seen. */
        private int off() {
            if (cell.lines || !isFocused()) return 0;
            return Math.max(0, font().width(getText().subSequence(0, Math.max(0, getSelectionEnd()))) * k + 4 * k - inner());
        }

        private int first() { return cell.lines ? getPaddingTop() + 2 * k : (getHeight() - font().height * k) / 2; }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                int n = Math.max(0, Math.min(lines.size() - 1, (int) ((e.getY() - first()) / line()))), at = lines.get(n)[0];
                while (at < lines.get(n)[1] && font().width(getText().subSequence(lines.get(n)[0], at + 1)) * k - off() < e.getX() - getPaddingLeft()) at++;
                requestFocus();
                setSelection(Math.min(at, getText().length()));
                keys().showSoftInput(this, 0);
            }
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            pixels.setColor(isFocused() ? 0xffff981f : 0xff000000);
            c.drawRect(0, 0, getWidth(), getHeight(), pixels);
            pixels.setColor(0xff2e2b23);
            c.drawRect(k, k, getWidth() - k, getHeight() - k, pixels);
            c.save();
            c.clipRect(getPaddingLeft() - k, 0, getWidth() - getPaddingRight() + 2 * k, getHeight());
            int y = first(), caret = getSelectionEnd();
            if (getText().length() == 0 && !isFocused()) font().draw(c, cell.hint, getPaddingLeft(), y, k, GREY);
            for (int[] l : lines) {
                font().draw(c, getText().subSequence(l[0], Math.min(l[1], getText().length())), getPaddingLeft() - off(), y, k, WHITE);
                if (isFocused() && caret >= l[0] && caret <= l[1]) {
                    int x = getPaddingLeft() - off() + font().width(getText().subSequence(l[0], caret)) * k;
                    pixels.setColor(0xffffff00);
                    c.drawRect(x, y - k, x + k, y + (font().height + 1) * k, pixels);
                    caret = -1;
                }
                y += line();
            }
            c.restore();
        }
    }

    /** A FIELD's `max`: it takes numbers. */
    static final int NUMBER = 1;
}
