package hubtest;

import java.awt.event.ActionEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import javax.inject.Inject;
import javax.swing.ButtonGroup;
import javax.swing.DefaultComboBoxModel;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPopupMenu;
import javax.swing.JRadioButton;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.IconTextField;

/** A panel whose parts say what their listener is told: of a button the command, and which was pressed; of any other what it is at then. */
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

        ButtonGroup group = new ButtonGroup();
        JRadioButton list = new JRadioButton("List"), grid = new JRadioButton("Grid");
        list.setSelected(true);
        for (JRadioButton b : new JRadioButton[] {list, grid}) {
            group.add(b);
            b.addActionListener(e -> said.setText("List " + list.isSelected() + ", Grid " + grid.isSelected()));
            panel.add(b);
        }
        JComboBox<String> box = new JComboBox<>(new String[] {"Bones", "Ashes"});
        box.addActionListener(e -> said.setText(box.getSelectedItem() + ", item " + ((DefaultComboBoxModel<String>) box.getModel()).getIndexOf(box.getSelectedItem())));
        panel.add(box);
        JSpinner tiles = new JSpinner(new SpinnerNumberModel(5, 0, 6, 1));
        tiles.addChangeListener(e -> said.setText(((JSpinner) e.getSource()).getValue() + " tiles"));
        panel.add(tiles);
        JPopupMenu menu = new JPopupMenu();
        JCheckBoxMenuItem shown = new JCheckBoxMenuItem("Shown", true);
        shown.addActionListener(e -> said.setText("Shown " + shown.isSelected()));
        menu.add(shown);
        JLabel held = new JLabel("Hold me");
        held.setIcon(new ImageIcon(IconTextField.class.getResource(IconTextField.Icon.LOADING_DARKER.getFile())));
        held.setComponentPopupMenu(menu);
        panel.add(held);
        JTextField field = new JTextField();
        field.addKeyListener(new KeyAdapter() {
            @Override public void keyReleased(KeyEvent e) { said.setText((e.getKeyCode() == KeyEvent.VK_ENTER ? "Entered " : "Typed ") + field.getText()); }
        });
        panel.add(field);
        JTable table = new JTable(new DefaultTableModel(new Object[][] {{1, "x"}}, new Object[] {"a", "b"}));
        table.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override protected void setValue(Object o) { setText("cell " + o); }
        });
        panel.add(table);
        button = NavigationButton.builder().tooltip("Test Buttons").icon(new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)).priority(100).panel(panel).build();
        toolbar.addNavigation(button);
    }

    @Override protected void shutDown() { toolbar.removeNavigation(button); }
}
