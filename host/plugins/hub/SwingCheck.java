import java.awt.Component;
import java.awt.event.ItemEvent;
import java.awt.event.ItemListener;
import java.util.Arrays;
import java.util.Vector;
import javax.swing.ButtonGroup;
import javax.swing.DefaultComboBoxModel;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JRadioButton;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.event.ChangeListener;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

/** What Hub plugins do with Swing's parts, and what is said of it. hub-check.sh runs it on the JDK's own and on the app's: both say the same. */
public class SwingCheck {
    static void say(Object... what) { System.out.println(Arrays.deepToString(what)); }
    static ItemListener items(String of) { return e -> say(of, e.getStateChange() == ItemEvent.SELECTED ? "on" : "off", e.getItem() instanceof Component ? "itself" : e.getItem(), e.getSource() == e.getItemSelectable()); }

    public static void main(String[] args) {
        JRadioButton a = new JRadioButton(), b = new JRadioButton(), c = new JRadioButton();
        ButtonGroup group = new ButtonGroup();
        a.setSelected(true);
        b.setSelected(true);
        for (JRadioButton r : new JRadioButton[] {a, b, c}) group.add(r);
        say("group", a.isSelected(), b.isSelected(), c.isSelected());
        a.addItemListener(items("a"));
        b.addItemListener(items("b"));
        b.setSelected(true);
        say("group", a.isSelected(), b.isSelected(), c.isSelected());
        b.setSelected(false);
        say("stays", b.isSelected());
        group.clearSelection();
        say("cleared", b.isSelected(), group.getButtonCount());

        JButton button = new JButton("x");
        ChangeListener changed = e -> say("changed", e.getSource() == button, button.isSelected());
        button.addItemListener(items("button"));
        button.addChangeListener(changed);
        button.setSelected(true);
        button.setSelected(true);
        say(new JCheckBox("x", true).isSelected(), new JCheckBoxMenuItem("x", true).isSelected(), button.getModel().isEnabled());
        say("property", button.getClientProperty("one"));
        button.putClientProperty("one", 1);
        say("property", button.getClientProperty("one"), button.getClientProperty("two"));

        JComboBox<String> box = new JComboBox<>();
        box.addItemListener(items("box"));
        box.addActionListener(e -> say("box does", e.getActionCommand(), box.getSelectedItem(), box.getSelectedIndex()));
        say("empty", box.getSelectedItem(), box.getSelectedIndex(), box.getItemCount(), box.getModel().getSize());
        for (String s : new String[] {"one", "two", "three"}) box.addItem(s);
        box.setSelectedIndex(1);
        box.setSelectedItem("three");
        box.setSelectedItem("three");
        box.setSelectedItem("none of them");
        DefaultComboBoxModel<String> model = (DefaultComboBoxModel<String>) box.getModel();
        say("model", model.getIndexOf("two"), model.getIndexOf("four"), model.getSize(), model.getElementAt(0), model.getElementAt(9));
        model.setSelectedItem("one");
        box.removeItem("one");
        box.insertItemAt("zero", 0);
        say("box", box.getSelectedItem(), box.getSelectedIndex(), box.getItemAt(0), box.getItemCount());
        box.removeAllItems();
        say("box", box.getSelectedItem(), box.getItemCount());
        box.addItem("again");
        box.setModel(new DefaultComboBoxModel<>(new Vector<>(Arrays.asList("p", "q"))));
        say("box", box.getSelectedItem(), new JComboBox<>(new String[] {"r", "s"}).getSelectedItem());
        try {
            box.setSelectedIndex(7);
        } catch (IllegalArgumentException e) {
            say("no such item");
        }
        say("box renders", ((JLabel) box.getRenderer().getListCellRendererComponent(new JList<String>(), "p", 0, false, false)).getText());

        JSpinner spinner = new JSpinner(new SpinnerNumberModel(5, 0, 6, 1));
        spinner.addChangeListener(e -> say("spinner", e.getSource() == spinner, spinner.getValue()));
        spinner.setValue(6);
        spinner.setValue(6);
        say("steps", spinner.getPreviousValue(), spinner.getNextValue(), ((JSpinner.DefaultEditor) spinner.getEditor()).getTextField().getText());
        spinner.getModel().setValue(2);
        try {
            spinner.setValue("2");
        } catch (IllegalArgumentException e) {
            say("no number");
        }
        say("spinner", new JSpinner().getValue(), new SpinnerNumberModel(1.5, 0.0, 2.0, 0.25).getNextValue(), new SpinnerNumberModel(Integer.valueOf(3), 0, null, 1).getNextValue());

        JTextField field = new JTextField();
        field.getDocument().addDocumentListener(new DocumentListener() {
            void told(String how, DocumentEvent e) { say(how, e.getType(), e.getOffset(), e.getLength(), e.getDocument().getLength(), e.getDocument() == field.getDocument()); }
            @Override public void insertUpdate(DocumentEvent e) { told("insert", e); }
            @Override public void removeUpdate(DocumentEvent e) { told("remove", e); }
            @Override public void changedUpdate(DocumentEvent e) { told("change", e); }
        });
        field.setText("words");
        field.setText("others");
        field.setText("");
        say("field", field.getText());

        JList<String> list = new JList<>(new String[] {"one", "two"});
        list.addListSelectionListener(e -> say("list", e.getSource() == list, list.getSelectedValue()));
        list.setSelectedIndex(1);
        DefaultListCellRenderer cell = new DefaultListCellRenderer();
        Component drawn = cell.getListCellRendererComponent(list, 12, 0, false, false);
        say("cell", drawn == cell, ((JLabel) drawn).getText(), list.getCellRenderer() != null);

        JTable table = new JTable(new DefaultTableModel(new Object[][] {{1, "x"}}, new Object[] {"a", "b"}));
        DefaultTableCellRenderer own = new DefaultTableCellRenderer() {
            @Override protected void setValue(Object o) { setText("<" + o + ">"); }
        };
        say("table", table.getDefaultRenderer(Object.class) != null);
        table.setDefaultRenderer(Object.class, own);
        drawn = table.getCellRenderer(0, 1).getTableCellRendererComponent(table, "x", false, false, 0, 1);
        say("table", drawn == own, ((JLabel) drawn).getText(), table.getDefaultRenderer(String.class) == own);
        say("cursor", button.getCursor() != null);
    }
}
