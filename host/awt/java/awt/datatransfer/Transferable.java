package java.awt.datatransfer;

/** Android shim of java.awt.datatransfer.Transferable. */
public interface Transferable {
    DataFlavor[] getTransferDataFlavors();
    boolean isDataFlavorSupported(DataFlavor flavor);
    Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException, java.io.IOException;
}
