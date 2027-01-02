package java.awt.datatransfer;

/** Android shim of java.awt.datatransfer.ClipboardOwner. */
public interface ClipboardOwner {
    void lostOwnership(Clipboard clipboard, Transferable contents);
}
