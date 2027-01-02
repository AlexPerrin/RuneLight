package java.awt.datatransfer;

import java.util.function.Consumer;
import java.util.function.Supplier;

/** Android shim of java.awt.datatransfer.Clipboard: the phone's own, of text alone. Another kind is refused as desktop refuses when its clipboard cannot be had. */
public class Clipboard {
    /** Host: the phone's clipboard (HostClipboard). */
    public static volatile Consumer<String> __set;
    public static volatile Supplier<String> __get;
    public static final Clipboard __system = new Clipboard("System");

    private final String name;

    public Clipboard(String name) { this.name = name; }
    public String getName() { return name; }

    public void setContents(Transferable contents, ClipboardOwner owner) {
        if (__set == null || contents == null || !contents.isDataFlavorSupported(DataFlavor.stringFlavor)) throw new IllegalStateException("the phone's clipboard takes text alone");
        try {
            __set.accept((String) contents.getTransferData(DataFlavor.stringFlavor));
        } catch (UnsupportedFlavorException | java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }
    /** null when it holds no text. */
    public Transferable getContents(Object requestor) {
        String text = __get == null ? null : __get.get();
        return text == null ? null : new StringSelection(text);
    }
    public Object getData(DataFlavor flavor) throws UnsupportedFlavorException, java.io.IOException {
        Transferable t = getContents(null);
        if (t == null) throw new UnsupportedFlavorException(flavor);
        return t.getTransferData(flavor);
    }
    public DataFlavor[] getAvailableDataFlavors() {
        Transferable t = getContents(null);
        return t == null ? new DataFlavor[0] : t.getTransferDataFlavors();
    }
    public boolean isDataFlavorAvailable(DataFlavor flavor) { return DataFlavor.stringFlavor.equals(flavor) && getContents(null) != null; }
}
