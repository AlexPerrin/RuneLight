package hubtest;

import java.awt.event.ActionEvent;
import java.awt.image.BufferedImage;
import javax.inject.Inject;
import javax.swing.JButton;
import javax.swing.JLabel;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.PluginPanel;

/** A panel whose buttons say what their listener is told: the command, and which was pressed. */
@PluginDescriptor(name = "Hub Test Buttons", description = "A panel of two buttons")
public class HubTestButtons extends Plugin {
    @Inject private ClientToolbar toolbar;
    private NavigationButton button;

    @Override protected void startUp() {
        PluginPanel panel = new PluginPanel() {};
        JLabel said = new JLabel("nothing yet");
        JButton plain = new JButton("Plain"), named = new JButton("Named");
        named.setActionCommand("spoken");
        for (JButton b : new JButton[] {plain, named}) {
            b.addActionListener((ActionEvent e) -> said.setText(e.getActionCommand() + " from " + ((JButton) e.getSource()).getText()));
            panel.add(b);
        }
        panel.add(said);
        button = NavigationButton.builder().tooltip("Test Buttons").icon(new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)).priority(100).panel(panel).build();
        toolbar.addNavigation(button);
    }

    @Override protected void shutDown() { toolbar.removeNavigation(button); }
}
