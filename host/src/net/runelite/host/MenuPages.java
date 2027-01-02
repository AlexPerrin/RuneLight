package net.runelite.host;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigDescriptor;
import net.runelite.client.config.ConfigItemDescriptor;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.ConfigSectionDescriptor;
import net.runelite.client.config.Keybind;
import net.runelite.client.config.Notification;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginManager;

/** The menu's own pages: the plugins, one's settings, a choice, a colour. All of it on the event thread. */
final class MenuPages {
    private MenuPages() {}

    /** What the menu shows below its title. */
    abstract static class Page {
        final String title;
        final Page from;                   // where its back arrow goes; null: a tab's first
        Page(String title, Page from) { this.title = title; this.from = from; }
        List<Row> pinned() { return Collections.emptyList(); }   // stays above the list
        abstract List<Row> rows();
        Page now() { return this; }        // another in its place, when what it was for has changed
        void left() {}                     // by its back arrow
    }

    /** Every plugin, by name; its switch beside it, its settings behind its name. */
    static final class Plugins extends Page {
        private String query = "";
        Plugins() { super("Plugins", null); }

        @Override List<Row> pinned() {
            return Collections.singletonList(new Row().add(Row.field(query, "Search...", s -> query = s, null)));
        }

        @Override List<Row> rows() {
            PluginManager m = manager();
            List<Plugin> all = new ArrayList<>(m.getPlugins());
            all.removeIf(p -> about(p) == null || about(p).hidden() || !found(about(p)));
            all.sort(Comparator.comparing(p -> about(p).name().toLowerCase(Locale.ROOT)));
            List<Row> out = new ArrayList<>();
            for (Plugin p : all) {
                boolean on = m.isPluginEnabled(p);
                Row r = new Row().add(Row.text(about(p).name(), on ? MenuView.ORANGE : MenuView.GREY));
                Runnable settings = () -> Sidebar.open(new Settings(p, this));
                r.add(Row.image(GameArt.sprite(GameArt.WRENCH), GameArt.WRENCH, settings)).tap(settings);
                out.add(r.add(Row.check(on, () -> turn(p, !on))));
            }
            if (out.isEmpty()) out.add(new Row().add(Row.text("No plugin is called that.", MenuView.GREY)));
            return out;
        }

        private boolean found(PluginDescriptor d) {
            String in = (d.name() + " " + d.description() + " " + String.join(" ", d.tags())).toLowerCase(Locale.ROOT);
            for (String word : query.toLowerCase(Locale.ROOT).trim().split("\\s+")) if (!in.contains(word)) return false;
            return true;
        }
    }

    private static PluginDescriptor about(Plugin p) { return p.getClass().getAnnotation(PluginDescriptor.class); }
    private static PluginManager manager() { return net.runelite.client.RuneLite.getInjector().getInstance(PluginManager.class); }
    private static ConfigManager configs() { return net.runelite.client.RuneLite.getInjector().getInstance(ConfigManager.class); }

    private static void turn(Plugin p, boolean on) {
        PluginManager m = manager();
        m.setPluginEnabled(p, on);
        try {
            if (on) m.startPlugin(p);
            else m.stopPlugin(p);
        } catch (Exception e) {
            android.util.Log.e(Host.TAG, about(p).name() + " was not turned " + (on ? "on" : "off"), e);
        }
    }

    /** A plugin's settings, in its sections, each as what it is. */
    static final class Settings extends Page {
        private final Plugin plugin;
        private final Config config;   // null: it has none
        private final Set<String> closed = new java.util.HashSet<>();

        Settings(Plugin p, Page from) {
            super(about(p).name(), from);
            plugin = p; config = manager().getPluginConfigProxy(p);
            if (config != null) for (ConfigSectionDescriptor s : configs().getConfigDescriptor(config).getSections()) if (s.getSection().closedByDefault()) closed.add(s.getKey());
        }

        @Override List<Row> rows() {
            List<Row> out = new ArrayList<>();
            if (!about(plugin).description().isEmpty()) out.add(new Row().add(Row.text(about(plugin).description(), MenuView.GREY)));
            boolean on = manager().isPluginEnabled(plugin);
            out.add(line("Enabled", 0).add(Row.check(on, null)).tap(() -> turn(plugin, !on)));
            if (config == null) return out;
            ConfigDescriptor d = configs().getConfigDescriptor(config);
            String group = d.getGroup().value();
            Map<String, ConfigSectionDescriptor> sections = new LinkedHashMap<>();
            for (ConfigSectionDescriptor s : d.getSections()) sections.put(s.getKey(), s);
            for (ConfigItemDescriptor i : d.getItems()) if (!sections.containsKey(i.getItem().section())) item(out, group, i, 0);
            for (ConfigSectionDescriptor s : sections.values()) {
                boolean shut = closed.contains(s.getKey());
                Row.Cell name = Row.text(s.name(), MenuView.ORANGE);
                name.bold = true;
                out.add(new Row().add(name).add(Row.image(GameArt.sprite(shut ? GameArt.BAR_DOWN : GameArt.BAR_UP), shut ? GameArt.BAR_DOWN : GameArt.BAR_UP, null))
                    .tap(() -> { if (!closed.remove(s.getKey())) closed.add(s.getKey()); }));
                if (!shut) for (ConfigItemDescriptor i : d.getItems()) if (s.getKey().equals(i.getItem().section())) item(out, group, i, 1);
            }
            out.add(new Row().add(Row.button("Reset these settings", () -> {
                for (ConfigItemDescriptor i : d.getItems()) configs().unsetConfiguration(group, i.key());
            })));
            return out;
        }

        private static Row line(String name, int depth) {
            Row r = new Row().add(Row.text(name, MenuView.WHITE));
            r.depth = depth;
            return r;
        }

        @SuppressWarnings({"unchecked", "rawtypes"})
        private void item(List<Row> out, String group, ConfigItemDescriptor i, int depth) {
            if (i.getItem().hidden() || i.name().isEmpty()) return;
            ConfigManager m = configs();
            String key = i.key(), unit = i.getUnits() == null ? "" : i.getUnits().value().trim();
            java.lang.reflect.Type type = i.getType();
            Object now = value(i);
            Row r = line(i.name() + (unit.isEmpty() ? "" : " (" + unit + ")"), depth);
            out.add(r);
            if (type == boolean.class || type == Boolean.class) {
                boolean on = Boolean.TRUE.equals(now);
                r.add(Row.check(on, null)).tap(() -> m.setConfiguration(group, key, !on));
            } else if (type == Notification.class) {
                boolean on = now != null && ((Notification) now).isEnabled();
                r.add(Row.check(on, null)).tap(() -> m.setConfiguration(group, key, on ? Notification.OFF : Notification.ON));
            } else if (type == int.class || type == Integer.class) {
                int v = now == null ? 0 : (Integer) now, min = i.getRange() == null ? 0 : i.getRange().min(), max = i.getRange() == null ? Integer.MAX_VALUE : i.getRange().max();
                IntConsumer to = n -> m.setConfiguration(group, key, Math.max(min, Math.min(max, n)));
                IntConsumer step = by -> { Integer at = (Integer) value(i); to.accept((int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, (at == null ? 0L : at) + by))); };   // from what was typed just before it too
                r.add(Row.button("-", () -> step.accept(-1)));
                number(r, String.valueOf(v), s -> to.accept(Integer.parseInt(s)));
                r.add(Row.button("+", () -> step.accept(1)));
            } else if (type == double.class || type == Double.class) {
                number(r, String.valueOf(now), s -> m.setConfiguration(group, key, Double.parseDouble(s)));
            } else if (type == Color.class) {
                Color c = (Color) now;
                Runnable pick = () -> Sidebar.open(new Colour(i.name(), c, i.getAlpha() != null, n -> m.setConfiguration(group, key, n), this));
                r.add(swatch(c == null ? 0 : c.getRGB(), false, null)).tap(pick);
            } else if (type instanceof Class && ((Class<?>) type).isEnum()) {
                Object[] all = ((Class<?>) type).getEnumConstants();
                List<String> names = new ArrayList<>();
                int at = -1;
                for (int n = 0; n < all.length; n++) { names.add(said(all[n])); if (all[n] == now) at = n; }
                int chosen = at;
                Runnable pick = () -> Sidebar.open(new Choice(i.name(), names, chosen, n -> m.setConfiguration(group, key, all[n]), this));
                r.add(Row.button(now == null ? "..." : said(now), pick)).tap(pick);
            } else if (type instanceof java.lang.reflect.ParameterizedType && now instanceof Set) {   // several of an enum's
                Class e = (Class) ((java.lang.reflect.ParameterizedType) type).getActualTypeArguments()[0];
                for (Object o : e.getEnumConstants()) {
                    boolean on = ((Set) now).contains(o);
                    out.add(line(said(o), depth + 1).add(Row.check(on, null)).tap(() -> {
                        Set s = EnumSet.noneOf(e);
                        s.addAll((Set) now);
                        if (!s.remove(o)) s.add(o);
                        m.setConfiguration(group, key, s);
                    }));
                }
            } else if (now instanceof Keybind) {
                r.add(Row.text(now.toString(), MenuView.GREY));   // a key of a keyboard: there is none to press
            } else if (now instanceof java.awt.Dimension) {
                java.awt.Dimension d = (java.awt.Dimension) now;
                number(r, String.valueOf(d.width), s -> m.setConfiguration(group, key, Integer.parseInt(s) + "x" + d.height));
                number(r, String.valueOf(d.height), s -> m.setConfiguration(group, key, d.width + "x" + Integer.parseInt(s)));
            } else {
                String s = now == null ? "" : String.valueOf(now);
                Row.Cell f = Row.field(s, i.getItem().secret() ? "..." : "", null, t -> { if (!t.equals(s)) m.setConfiguration(group, key, t); });
                f.lines = !i.getItem().secret();
                out.add(new Row().add(f));
                out.get(out.size() - 1).depth = depth;
            }
        }

        private static void number(Row r, String now, Consumer<String> to) {
            Row.Cell f = Row.field(now, "", null, s -> {
                try { if (!s.trim().equals(now)) to.accept(s.trim()); } catch (NumberFormatException notOne) { }   // the field shows what it was again
            });
            f.max = MenuView.NUMBER;
            r.add(f);
        }

        /** What the plugin itself reads. */
        private Object value(ConfigItemDescriptor i) {
            for (Class<?> c : config.getClass().getInterfaces()) for (java.lang.reflect.Method m : c.getMethods()) {
                net.runelite.client.config.ConfigItem a = m.getAnnotation(net.runelite.client.config.ConfigItem.class);
                if (a == null || m.getParameterTypes().length != 0 || !a.keyName().equals(i.key())) continue;
                try {
                    return m.invoke(config);
                } catch (ReflectiveOperationException e) {
                    android.util.Log.w(Host.TAG, "setting " + i.key() + " is not read: " + e);
                }
            }
            return null;
        }
    }

    private static String said(Object o) {
        String s = String.valueOf(o);
        return o instanceof Enum && s.equals(((Enum<?>) o).name()) ? net.runelite.client.util.Text.titleCase((Enum<?>) o) : s;
    }

    /** One of several. */
    static final class Choice extends Page {
        private final List<String> names;
        private final int chosen;
        private final IntConsumer pick;
        Choice(String title, List<String> names, int chosen, IntConsumer pick, Page from) { super(title, from); this.names = names; this.chosen = chosen; this.pick = pick; }
        @Override List<Row> rows() {
            List<Row> out = new ArrayList<>();
            for (int i = 0; i < names.size(); i++) {
                final int n = i;
                out.add(new Row().add(Row.text(names.get(i), i == chosen ? MenuView.YELLOW : MenuView.ORANGE)).tap(() -> { Sidebar.open(from); pick.accept(n); }));
            }
            return out;
        }
    }

    private static Row.Cell swatch(int argb, boolean on, Runnable tap) {
        Row.Cell c = new Row.Cell(Row.Kind.COLOUR, "");
        c.colour = argb; c.on = on; c.tap = tap;
        return c;
    }

    /** A colour by its hue, saturation, brightness and opacity, by its digits, or one of the usual. */
    static final class Colour extends Page {
        private static final int[] USUAL = {0xffffff, 0xc0c0c0, 0x808080, 0x000000, 0xff0000, 0xff8000, 0xffff00, 0x00ff00, 0x00ffff, 0x0080ff, 0x0000ff, 0x8000ff, 0xff00ff, 0x804000};
        private final boolean opacity;
        private final Consumer<Color> to;
        private final float[] hsv = new float[3];
        private int argb;

        Colour(String title, Color now, boolean opacity, Consumer<Color> to, Page from) {
            super(title, from);
            this.opacity = opacity; this.to = to;
            set(now == null ? 0xffffffff : now.getRGB());
        }

        private void set(int c) { argb = opacity ? c : c | 0xff000000; android.graphics.Color.colorToHSV(argb, hsv); }
        private void pick(int c) { set(c); to.accept(new Color(argb, true)); }
        private void slide() { argb = android.graphics.Color.HSVToColor(argb >>> 24, hsv); to.accept(new Color(argb, true)); }

        @Override List<Row> rows() {
            List<Row> out = new ArrayList<>();
            String hex = String.format(opacity ? "%08x" : "%06x", opacity ? argb : argb & 0xffffff);
            out.add(new Row().add(swatch(argb, true, null)).add(Row.field(hex, "", null, s -> {
                try { if (!s.equals(hex)) pick((int) Long.parseLong(s.replace("#", "").trim(), 16) | (s.trim().length() <= 6 ? 0xff000000 : 0)); } catch (NumberFormatException notOne) { }
            })));
            out.add(slider("Hue", Math.round(hsv[0]), 359, v -> { hsv[0] = v; slide(); }));
            out.add(slider("Saturation", Math.round(hsv[1] * 100), 100, v -> { hsv[1] = v / 100f; slide(); }));
            out.add(slider("Brightness", Math.round(hsv[2] * 100), 100, v -> { hsv[2] = v / 100f; slide(); }));
            if (opacity) out.add(slider("Opacity", argb >>> 24, 255, v -> { argb = argb & 0xffffff | v << 24; slide(); }));
            Row usual = new Row();
            for (int c : USUAL) usual.add(swatch(c | 0xff000000, (argb & 0xffffff) == c, () -> pick(argb & 0xff000000 | c)));
            out.add(usual);
            return out;
        }

        private static Row slider(String name, int value, int max, Consumer<Integer> to) {
            Row.Cell c = new Row.Cell(Row.Kind.SLIDER, name);
            c.value = value; c.max = max; c.slid = to; c.fill = true;
            return new Row().add(Row.text(name, MenuView.WHITE)).add(c);
        }
    }
}
