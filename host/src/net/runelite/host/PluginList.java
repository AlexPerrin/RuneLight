package net.runelite.host;

import android.util.Log;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JCheckBox;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.PluginPanel;

/** The RL menu's first tab: every plugin of the app, and whether it is on. */
final class PluginList extends PluginPanel {
    private final PluginManager plugins;
    private final List<Plugin> rows;
    private final List<JCheckBox> boxes = new ArrayList<>();

    private PluginList(PluginManager plugins) {
        this.plugins = plugins;
        rows = new ArrayList<>(plugins.getPlugins());
        rows.sort(java.util.Comparator.comparing(Plugin::getName, String.CASE_INSENSITIVE_ORDER));
        for (Plugin p : rows) {
            JCheckBox box = new JCheckBox(p.getName());
            box.addActionListener(e -> turn(p, box.isSelected()));
            boxes.add(box);
            add(box);
        }
        refresh();
    }

    static void add(ClientToolbar toolbar, PluginManager plugins) {
        toolbar.addNavigation(NavigationButton.builder().tooltip("Plugins").icon(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB))
                .panel(new PluginList(plugins)).build());
    }

    private void turn(Plugin p, boolean on) {
        try {
            plugins.setPluginEnabled(p, on);
            if (on) plugins.startPlugin(p);
            else plugins.stopPlugin(p);
        } catch (Exception e) {
            Log.e(Host.TAG, "plugin " + p.getName() + " was not turned " + (on ? "on" : "off"), e);
        }
        refresh();
    }

    /** All of them: one that is turned on turns off those it conflicts with. */
    private void refresh() {
        for (int i = 0; i < rows.size(); i++) boxes.get(i).setSelected(plugins.isPluginEnabled(rows.get(i)));
    }

    @Override public void onActivate() { refresh(); }
}
