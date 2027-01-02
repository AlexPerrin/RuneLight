package java.awt.datatransfer;

/** Android shim of java.awt.datatransfer.DataFlavor: the kinds java.awt itself names, of which the phone's clipboard takes the text. */
public class DataFlavor implements Cloneable {
    public static final DataFlavor stringFlavor = new DataFlavor(String.class, "Unicode String");
    public static final DataFlavor imageFlavor = new DataFlavor(java.awt.Image.class, "Image");
    public static final DataFlavor javaFileListFlavor = new DataFlavor(java.util.List.class, null);

    private final Class<?> type;
    private final String name;

    public DataFlavor(Class<?> type, String name) { this.type = type; this.name = name; }
    public Class<?> getRepresentationClass() { return type; }
    public String getHumanPresentableName() { return name; }
    public String getMimeType() { return "application/x-java-serialized-object; class=" + type.getName(); }
    public boolean equals(DataFlavor other) { return other != null && other.type == type; }
    @Override public boolean equals(Object other) { return other instanceof DataFlavor && equals((DataFlavor) other); }
    @Override public int hashCode() { return type.hashCode(); }
    @Override public String toString() { return getClass().getName() + "[" + getMimeType() + "]"; }
}
