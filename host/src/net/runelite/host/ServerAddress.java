package net.runelite.host;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.Log;
import android.widget.EditText;

/**
 * Asks for the server's address when the game reached none at its start (native/src/relay.h says what an address does).
 * Only what is typed here sets it.
 */
final class ServerAddress {
    /** The game's state on its start page "Error connecting to server". */
    static final int NO_SERVER = 1000;

    private ServerAddress() {}

    static void ask() {
        final String now = Native.serverAddress();
        if (now == null) return;  // a release, or built for one address
        new Handler(Looper.getMainLooper()).post(() -> {
            try {
                Activity a = Sidebar.currentActivity();
                if (a == null) return;
                EditText edit = new EditText(a);
                edit.setSingleLine(true);
                edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
                edit.setHint("192.168.1.20:8084");
                edit.setText(now);
                edit.setSelection(now.length());
                AlertDialog d = new AlertDialog.Builder(a)
                    .setTitle("Server address")
                    .setMessage(now.isEmpty() ? "No server answers. Type the address and port of yours, on your home network or over Tailscale."
                        : "The server does not answer. Is Tailscale on, and is this its address?")
                    .setView(edit)
                    .setPositiveButton("Connect", null)
                    .setNegativeButton("Cancel", null)
                    .create();
                d.show();
                d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {  // the dialog stays while the address is refused
                    String why = Native.setServerAddress(edit.getText().toString().trim());
                    if (why != null) d.setMessage(why);
                    else restart(a);
                });
            } catch (Throwable t) {
                Log.e(Host.TAG, "the server's address could not be asked for", t);
            }
        });
    }

    /** The address is read, and its ports opened, before the game's first request: by a new process. */
    private static void restart(Activity a) {
        a.startActivity(Intent.makeRestartActivityTask(a.getComponentName()));
        Runtime.getRuntime().exit(0);
    }
}
