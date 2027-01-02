package net.runelite.host;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** The menu's tab of the Plugin Hub: the plugins to search, and one's own page to install, update or remove it from. All of it on the event thread. */
final class HubPage extends MenuPages.Page {
    private static final int SOME = 40;   // lines at a time: each is a view of its own

    private String query = "";
    private int shown = SOME;

    HubPage() { super("Plugin Hub", null); }

    @Override List<Row> pinned() {
        return Collections.singletonList(new Row().add(Row.field(query, "Search...", s -> { query = s; shown = SOME; }, null)));
    }

    @Override List<Row> rows() {
        Hub.openList(false);
        List<Row> out = new ArrayList<>();
        HubList list = Hub.list;
        if (Hub.listWhy != null) out.add(line(Hub.listWhy, MenuView.GREY));
        else if (list == null) out.add(line("Reading RuneLite's list...", MenuView.GREY));
        String[] words = query.toLowerCase(Locale.ROOT).trim().split("\\s+");
        boolean all = words[0].isEmpty();
        if (all) {
            for (Hub.Installed p : Hub.installed()) {
                HubList.Entry e = list == null ? null : list.byName.get(p.name);
                out.add(new Row().add(Row.text(p.title(), p.off() == null && p.why == null ? MenuView.ORANGE : MenuView.GREY))
                    .add(hint(Hub.doing(p.name) != null ? "..." : Hub.newer(p) ? "Update" : "Installed")).tap(() -> Sidebar.open(new One(p.name, p.title(), this))));
            }
            if (list != null || Hub.listWhy != null) out.add(new Row().add(Row.button("Look for updates", () -> Hub.openList(true))));
        }
        if (list == null) return out;
        int left = shown, more = 0;
        // those known to do their job here come first; of a search, those called that
        for (int pass = 0; pass < 2; pass++) for (HubList.Entry e : list.all) {
            boolean works = "works".equals(Hub.tried(e.name())), mine = Hub.installed(e.name()) != null;
            if (all ? works != (pass == 0) || mine : e.called(words) != (pass == 0) || !e.found(words)) continue;
            if (left-- <= 0) { more++; continue; }
            Row r = new Row().add(Row.text(e.title(), mine ? MenuView.ORANGE : MenuView.WHITE));
            if (Hub.doing(e.name()) != null) r.add(hint("..."));
            else if (mine) r.add(hint("Installed"));
            else if (works) r.add(hint("Works here"));
            out.add(r.tap(() -> Sidebar.open(new One(e.name(), e.title(), this))));
        }
        if (left == shown) out.add(line("No plugin is called that.", MenuView.GREY));
        if (more > 0) out.add(new Row().add(Row.button("Show more (" + more + ")", () -> shown += SOME)));
        return out;
    }

    private static Row line(String s, int colour) { return new Row().add(Row.text(s, colour)); }
    private static Row.Cell hint(String s) {
        Row.Cell c = Row.text(s, MenuView.GREY);
        c.fill = false;
        return c;
    }

    /** One plugin. */
    static final class One extends MenuPages.Page {
        private final String name;
        One(String name, String title, MenuPages.Page from) { super(title, from); this.name = name; }

        @Override MenuPages.Page now() {
            Hub.Ask ask = Hub.ask;
            return ask != null && ask.entry.name().equals(name) ? new Websites(ask, this) : this;
        }

        @Override List<Row> rows() {
            List<Row> out = new ArrayList<>();
            HubList list = Hub.list;
            HubList.Entry e = list == null ? null : list.byName.get(name);
            Hub.Installed p = Hub.installed(name);
            String doing = Hub.doing(name), said = Hub.said(name);

            if (doing != null) out.add(line(doing, MenuView.YELLOW));
            else if (said != null) out.add(line(said, MenuView.YELLOW));
            if (p == null) {
                if (said == null && doing == null) out.add(line("Not installed", MenuView.GREY));
            } else if (p.off() != null) out.add(line("Turned off: " + p.off() + ".", MenuView.YELLOW));
            else if (p.why != null) out.add(line("Installed, but it does not run: " + p.why + ".", MenuView.YELLOW));
            else out.add(line(p.on() ? "Installed and on" : "Installed and off", MenuView.ORANGE));

            if (doing == null) {
                Row buttons = new Row();
                if (p == null && e != null) buttons.add(Row.button("Install", () -> Hub.install(e)));
                if (p != null && p.off() != null) buttons.add(Row.button("Turn on", () -> Hub.turnOn(p)));
                if (p != null && e != null && Hub.newer(p)) buttons.add(Row.button("Update", () -> Hub.install(e)));
                if (p != null) buttons.add(Row.button("Remove", () -> Hub.remove(p)));
                if (!buttons.cells.isEmpty()) out.add(buttons);
            }

            String tried = Hub.tried(name);
            out.add(line("works".equals(tried) ? "Works in this app" : tried != null ? "Starts in this app; what it does was not tried" : "Not tried in this app yet",
                "works".equals(tried) ? MenuView.ORANGE : MenuView.GREY));
            if (e != null && e.about.getDescription() != null) out.add(line(e.about.getDescription(), MenuView.WHITE));
            if (e != null && e.about.getWarning() != null) out.add(line("RuneLite's warning: " + e.about.getWarning(), MenuView.YELLOW));
            if (p != null && !p.sites().isEmpty()) out.add(line("Reads " + String.join(", ", p.sites()), MenuView.GREY));
            if (e != null) out.add(line("By " + e.about.getAuthor(), MenuView.GREY));
            if (p != null) out.add(line("Version " + p.version(), MenuView.GREY));
            if (e != null && (p == null || Hub.newer(p))) out.add(line((p == null ? "Version " : "Newest version ") + e.about.getVersion(), MenuView.GREY));
            return out;
        }
    }

    /** What a plugin reads beyond RuneLite's own data, before it is installed. */
    private static final class Websites extends MenuPages.Page {
        private final Hub.Ask ask;
        Websites(Hub.Ask ask, MenuPages.Page from) { super("Websites of " + ask.entry.title(), from); this.ask = ask; }

        @Override List<Row> rows() {
            List<Row> out = new ArrayList<>();
            out.add(line("This plugin reads from:", MenuView.WHITE));
            for (String s : ask.sites) out.add(line(s, MenuView.ORANGE));
            out.add(line("These websites see your internet address and what the plugin reads. Nothing is posted to them, and a page with your character's name in its address is blocked.", MenuView.WHITE));
            out.add(new Row().add(Row.button("Accept", () -> answer(true))).add(Row.button("Cancel", () -> answer(false))));
            return out;
        }
        private void answer(boolean yes) { Hub.answer(yes); Sidebar.open(from); }
        @Override MenuPages.Page now() { return Hub.ask == ask ? this : from; }
        @Override void left() { Hub.answer(false); }
    }
}
