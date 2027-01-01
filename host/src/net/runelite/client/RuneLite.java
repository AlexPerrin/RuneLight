package net.runelite.client;

import com.google.inject.Injector;
import java.io.File;
import java.nio.file.Path;

/**
 * Replaces RuneLite's main class (same name), of which plugins use the directories and the injector. Its own starts the
 * desktop client, and signs in at Jagex for a character it is given (net.runelite.client.rs.auth, which the app does not hold).
 */
public class RuneLite {
    public static final File RUNELITE_DIR = new File(System.getProperty("user.home"), ".runelite");
    public static final File CACHE_DIR = new File(RUNELITE_DIR, "cache");
    public static final File PLUGINS_DIR = new File(RUNELITE_DIR, "plugins");
    public static final File SCREENSHOT_DIR = new File(RUNELITE_DIR, "screenshots");
    public static final File LOGS_DIR = new File(RUNELITE_DIR, "logs");
    public static final File DEFAULT_SESSION_FILE = new File(RUNELITE_DIR, "session");
    public static final File NOTIFICATIONS_DIR = new File(RUNELITE_DIR, "notifications");
    public static final File FONTS_DIR = new File(RUNELITE_DIR, "fonts");
    public static final Path PLUGIN_DATA = new File(RUNELITE_DIR, "plugin-data").toPath();
    public static String USER_AGENT = "RuneLite/" + RuneLiteProperties.getVersion() + "-" + RuneLiteProperties.getCommit()
            + (RuneLiteProperties.isDirty() ? "+" : "");

    private static Injector injector;

    public static Injector getInjector() { return injector; }
    public static void setInjector(Injector i) { injector = i; }
}
