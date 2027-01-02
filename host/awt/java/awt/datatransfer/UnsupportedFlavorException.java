package java.awt.datatransfer;

/** Android shim of java.awt.datatransfer.UnsupportedFlavorException. */
public class UnsupportedFlavorException extends Exception {
    public UnsupportedFlavorException(DataFlavor flavor) { super(flavor == null ? null : flavor.getHumanPresentableName()); }
}
