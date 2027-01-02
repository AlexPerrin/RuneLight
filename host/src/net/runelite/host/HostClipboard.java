package net.runelite.host;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.util.Log;
import java.awt.datatransfer.Clipboard;

/** The phone's clipboard for java.awt's: text a plugin copies, or reads when the player pastes. */
final class HostClipboard {
    private HostClipboard() {}

    static void install() {
        Clipboard.__set = text -> manager().setPrimaryClip(ClipData.newPlainText("RuneLite", text));
        Clipboard.__get = () -> {
            ClipData d = manager().getPrimaryClip();
            CharSequence s = d == null || d.getItemCount() == 0 ? null : d.getItemAt(0).getText();
            return s == null ? null : s.toString();
        };
    }

    private static ClipboardManager manager() {
        try {
            return (ClipboardManager) Sidebar.currentActivity().getSystemService(Context.CLIPBOARD_SERVICE);
        } catch (Exception e) {
            Log.w(Host.TAG, "no clipboard", e);
            throw new IllegalStateException("no clipboard", e);
        }
    }
}
