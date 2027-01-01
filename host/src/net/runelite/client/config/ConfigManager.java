package net.runelite.client.config;

import android.util.Log;
import java.awt.Color;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Proxy;
import java.lang.reflect.Type;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.function.Consumer;
import net.runelite.client.events.ConfigChanged;

/**
 * Replaces RuneLite's ConfigManager (same name and the plugin-facing API): config interfaces
 * are proxies over a properties file ("group.key=value"), defaulting to the interface's
 * default methods. No profiles or cloud sync on Android.
 */
public class ConfigManager {
    public static final String RSPROFILE_GROUP = "rsprofile";
    public static final String RSPROFILE_DISPLAY_NAME = "displayName";
    public static final String RSPROFILE_TYPE = "type";
    private static final String TAG = "osrsrl-host";
    private static final String RS_PROFILE = "default";

    private final Properties properties = new Properties();
    private final File file;
    private final Consumer<Object> eventSink;

    public ConfigManager(File file, Consumer<Object> eventSink) {
        this.file = file;
        this.eventSink = eventSink;
        load();
    }

    public void load() {
        if (file == null || !file.exists()) return;
        try (InputStream in = new FileInputStream(file)) {
            properties.load(in);
        } catch (IOException e) {
            Log.e(TAG, "config load failed", e);
        }
    }

    private synchronized void save() {
        if (file == null) return;
        try {
            File parent = file.getParentFile();
            if (parent != null) parent.mkdirs();
            File next = new File(file.getPath() + ".new");  // whole, then in place: an app that is killed here keeps its settings
            try (FileOutputStream out = new FileOutputStream(next)) {
                properties.store(out, "RuneLite plugin settings (group.key=value)");
                out.getFD().sync();
            }
            if (!next.renameTo(file)) throw new IOException("could not replace " + file);
        } catch (IOException e) {
            Log.e(TAG, "config save failed", e);
        }
    }

    public static String getWholeKey(String group, String profile, String key) {
        return profile == null ? group + "." + key : group + "." + profile + "." + key;
    }

    // --- raw string access ---

    public String getConfiguration(String group, String key) { return getConfiguration(group, null, key); }
    public String getConfiguration(String group, String profile, String key) {
        String whole = getWholeKey(group, profile, key);
        String v = properties.getProperty(whole);
        return v != null ? v : defaults.get(whole);
    }

    /** Config interface defaults (setDefaultConfiguration), kept in memory, not saved. */
    private final java.util.Map<String, String> defaults = new java.util.concurrent.ConcurrentHashMap<>();
    public String getRSProfileConfiguration(String group, String key) { return getConfiguration(group, rsKey(), key); }

    public <T> T getConfiguration(String group, String key, Type type) { return getConfiguration(group, null, key, type); }
    @SuppressWarnings("unchecked")
    public <T> T getConfiguration(String group, String profile, String key, Type type) {
        String v = getConfiguration(group, profile, key);
        if (v == null) return null;
        try {
            return (T) stringToObject(v, type);
        } catch (RuntimeException e) {  // as RuneLite: a value that is none of that type is as one not set
            Log.w(TAG, "bad config value " + getWholeKey(group, profile, key) + "=" + v);
            return null;
        }
    }
    public <T> T getRSProfileConfiguration(String group, String key, Type type) { return getConfiguration(group, rsKey(), key, type); }

    public void setConfiguration(String group, String key, String value) { setConfiguration(group, null, key, value); }
    public void setConfiguration(String group, String profile, String key, String value) {
        String whole = getWholeKey(group, profile, key);
        Object old = value == null ? properties.remove(whole) : properties.setProperty(whole, value);
        if (old == null ? value == null : old.equals(value)) return;
        save();
        ConfigChanged e = new ConfigChanged();
        e.setGroup(group);
        e.setProfile(profile);
        e.setKey(key);
        e.setOldValue((String) old);
        e.setNewValue(value);
        if (eventSink != null) eventSink.accept(e);
    }
    public <T> void setConfiguration(String group, String key, T value) { setConfiguration(group, null, key, objectToString(value)); }
    public <T> void setConfiguration(String group, String profile, String key, T value) {
        setConfiguration(group, profile, key, objectToString(value));
    }
    public <T> void setRSProfileConfiguration(String group, String key, T value) { setConfiguration(group, rsKey(), key, value); }

    public void unsetConfiguration(String group, String key) { setConfiguration(group, null, key, (String) null); }
    public void unsetConfiguration(String group, String profile, String key) { setConfiguration(group, profile, key, (String) null); }
    public void unsetRSProfileConfiguration(String group, String key) { unsetConfiguration(group, rsKey(), key); }

    public List<String> getConfigurationKeys(String prefix) {
        List<String> out = new ArrayList<>();
        for (String k : properties.stringPropertyNames()) if (k.startsWith(prefix)) out.add(k);
        Collections.sort(out);
        return out;
    }
    public List<String> getRSProfileConfigurationKeys(String group, String profile, String prefix) {
        if (profile == null) return Collections.emptyList();
        int start = getWholeKey(group, profile, "").length();  // as RuneLite: the keys alone, without group and profile
        List<String> out = getConfigurationKeys(getWholeKey(group, profile, prefix));
        out.replaceAll(k -> k.substring(start));
        return out;
    }

    public String getRSProfileKey() { return rsKey(); }

    private static final String RSPROFILE_ACCOUNT_HASH = "accountHash";

    /**
     * The RuneScape profiles with saved data, as desktop: one per "rsprofile.rsprofile.<id>.*" key set, with
     * its display name, type and account hash (Time Tracking's farming completion check walks them). The host
     * has one, "rsprofile.default", recorded by updateRSProfile at each login.
     */
    public List<RuneScapeProfile> getRSProfiles() {
        java.util.TreeSet<String> keys = new java.util.TreeSet<>();
        String prefix = RSPROFILE_GROUP + "." + RSPROFILE_GROUP + ".";
        for (String k : properties.stringPropertyNames()) {
            if (!k.startsWith(prefix)) continue;
            int dot = k.indexOf('.', prefix.length());
            if (dot > prefix.length()) keys.add(k.substring(RSPROFILE_GROUP.length() + 1, dot));
        }
        List<RuneScapeProfile> out = new ArrayList<>();
        for (String key : keys) {
            Long hash = getConfiguration(RSPROFILE_GROUP, key, RSPROFILE_ACCOUNT_HASH, long.class);
            RuneScapeProfileType type = getConfiguration(RSPROFILE_GROUP, key, RSPROFILE_TYPE, RuneScapeProfileType.class);
            out.add(new RuneScapeProfile(getConfiguration(RSPROFILE_GROUP, key, RSPROFILE_DISPLAY_NAME), type,
                    hash == null ? RuneScapeProfile.ACCOUNT_HASH_INVALID : hash, key));
        }
        return out;
    }

    /** Host, at login: records the logged-in account's name, world type and hash on the one RS profile (desktop's profile keys). */
    public void updateRSProfile(String displayName, RuneScapeProfileType type, long accountHash) {
        setConfiguration(RSPROFILE_GROUP, rsKey(), RSPROFILE_ACCOUNT_HASH, accountHash);
        setConfiguration(RSPROFILE_GROUP, rsKey(), RSPROFILE_TYPE, type);
        if (displayName != null) setConfiguration(RSPROFILE_GROUP, rsKey(), RSPROFILE_DISPLAY_NAME, displayName);
    }
    private static String rsKey() { return RSPROFILE_GROUP + "." + RS_PROFILE; }

    /**
     * As RuneLite (run for each plugin's @Provides config before startUp): the interface's default
     * values become what getConfiguration returns for unset keys (plugins read their own config
     * through the raw API, e.g. Idle Notifier's migration).
     */
    public <T extends Config> void setDefaultConfiguration(T config, boolean override) {
        for (Class<?> iface : config.getClass().getInterfaces()) {
            ConfigGroup group = iface.getAnnotation(ConfigGroup.class);
            if (group == null) continue;
            for (Method m : iface.getMethods()) {
                ConfigItem item = m.getAnnotation(ConfigItem.class);
                if (item == null || m.getParameterCount() != 0 || !m.isDefault()) continue;
                try {
                    Object v = invokeDefault(config, m, null);
                    if (v != null) defaults.put(getWholeKey(group.value(), null, item.keyName()), objectToString(v));
                } catch (Throwable t) {
                    Log.w(TAG, "default for " + group.value() + "." + item.keyName() + " failed: " + t);
                }
            }
        }
    }
    public void sendConfig() {}

    // --- config interfaces ---

    @SuppressWarnings("unchecked")
    public <T extends Config> T getConfig(Class<T> type) {
        ConfigGroup group = type.getAnnotation(ConfigGroup.class);
        if (group == null) throw new IllegalArgumentException("Not a config group: " + type);
        // Overlays ask their config every frame: each item's key, and its value as long as what is stored for it stays (desktop keeps it too).
        Map<Method, String> keys = new java.util.HashMap<>();
        for (Method m : type.getMethods()) {
            ConfigItem item = m.getAnnotation(ConfigItem.class);
            if (item != null) keys.put(m, item.keyName());
        }
        Map<Method, Value> values = new java.util.concurrent.ConcurrentHashMap<>();
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
                switch (method.getName()) {
                    case "toString": return "Config[" + group.value() + "]";
                    case "hashCode": return System.identityHashCode(proxy);
                    case "equals": return proxy == args[0];
                }
            }
            String key = keys.get(method);
            if (key == null) return invokeDefault(proxy, method, args);
            if (args != null && args.length == 1) {  // setter: void key(value)
                setConfiguration(group.value(), key, args[0]);
                return null;
            }
            String stored = getConfiguration(group.value(), key);
            Value v = values.get(method);
            if (v == null || !java.util.Objects.equals(v.stored, stored)) values.put(method, v = new Value(stored, read(proxy, method, key, stored)));
            return v.value;
        });
    }

    private static final class Value {
        final String stored;
        final Object value;
        Value(String stored, Object value) { this.stored = stored; this.value = value; }
    }

    private static Object read(Object proxy, Method method, String key, String stored) throws Throwable {
        if (stored != null) {
            try {
                return stringToObject(stored, method.getGenericReturnType());
            } catch (RuntimeException e) {
                Log.w(TAG, "bad config value " + key + "=" + stored);
            }
        }
        return invokeDefault(proxy, method, null);
    }

    // Calls an interface default method on the proxy. Android has no privateLookupIn;
    // a full-privilege Lookup comes from its private constructor.
    private static Object invokeDefault(Object proxy, Method method, Object[] args) throws Throwable {
        if (!method.isDefault()) return primitiveDefault(method.getReturnType());
        Class<?> declaring = method.getDeclaringClass();
        Constructor<MethodHandles.Lookup> c = MethodHandles.Lookup.class.getDeclaredConstructor(Class.class, int.class);
        c.setAccessible(true);
        MethodHandles.Lookup lookup = c.newInstance(declaring, -1);
        return lookup.unreflectSpecial(method, declaring).bindTo(proxy).invokeWithArguments(args == null ? new Object[0] : args);
    }

    private static Object primitiveDefault(Class<?> t) {
        if (t == boolean.class) return false;
        if (t == int.class) return 0;
        if (t == long.class) return 0L;
        if (t == double.class) return 0d;
        if (t == float.class) return 0f;
        if (t == short.class) return (short) 0;
        if (t == byte.class) return (byte) 0;
        if (t == char.class) return (char) 0;
        return null;
    }

    // --- value conversion (RuneLite's) ---

    private static com.google.gson.Gson gson() { return net.runelite.http.api.RuneLiteAPI.GSON; }

    @SuppressWarnings("unchecked")
    private static Serializer<Object> serializer(Class<?> c) {
        ConfigSerializer s = c.getAnnotation(ConfigSerializer.class);
        return s == null ? null : (Serializer<Object>) net.runelite.client.RuneLite.getInjector().getInstance(s.value());
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static Object stringToObject(String s, Type type) {
        if (type instanceof ParameterizedType) {
            ParameterizedType pt = (ParameterizedType) type;
            if (pt.getRawType() == Set.class && s.startsWith("[")) return gson().fromJson(s, pt);
            if (pt.getRawType() == Set.class && pt.getActualTypeArguments()[0] instanceof Class
                    && ((Class<?>) pt.getActualTypeArguments()[0]).isEnum()) {
                Class<? extends Enum> e = (Class<? extends Enum>) pt.getActualTypeArguments()[0];
                EnumSet set = EnumSet.noneOf(e);
                for (String part : s.split(",")) if (!part.isEmpty()) set.add(Enum.valueOf(e, part.trim()));
                return set;
            }
            return s;
        }
        Class<?> c = (Class<?>) type;
        if (c == String.class) return s;
        if (c == int.class || c == Integer.class) return Integer.parseInt(s);
        if (c == long.class || c == Long.class) return Long.parseLong(s);
        if (c == double.class || c == Double.class) return Double.parseDouble(s);
        if (c == float.class || c == Float.class) return Float.parseFloat(s);
        if (c == boolean.class || c == Boolean.class) return Boolean.parseBoolean(s);
        if (c == Notification.class) {
            boolean on = s.equals("true") || s.equals("ON") || s.replace(" ", "").contains("\"enabled\":true");
            return on ? Notification.ON : Notification.OFF;
        }
        if (c == Color.class) return parseColor(s);
        if (c == Duration.class) return Duration.ofMillis(Long.parseLong(s));
        if (c == Instant.class) return Instant.parse(s);
        if (c == byte[].class) return java.util.Base64.getUrlDecoder().decode(s);
        if (c == java.awt.Dimension.class) {
            int[] n = ints(s, "x");
            return new java.awt.Dimension(n[0], n[1]);
        }
        if (c == java.awt.Point.class) {
            int[] n = ints(s, ":");
            return new java.awt.Point(n[0], n[1]);
        }
        if (c == java.awt.Rectangle.class) {
            int[] n = ints(s, ":");
            return new java.awt.Rectangle(n[0], n[1], n[2], n[3]);
        }
        if (c == net.runelite.api.coords.WorldPoint.class) {
            int[] n = ints(s, ":");
            return new net.runelite.api.coords.WorldPoint(n[0], n[1], n[2]);
        }
        if (c.isEnum()) return Enum.valueOf((Class<? extends Enum>) c, s);
        // RuneLite's keybind form "keyCode:modifiers" (Key Remapping, hotkey configs).
        if (c == net.runelite.client.config.ModifierlessKeybind.class || c == net.runelite.client.config.Keybind.class) {
            String[] p = s.split(":");
            int code = Integer.parseInt(p[0]), mods = p.length > 1 ? Integer.parseInt(p[1]) : 0;
            return c == net.runelite.client.config.ModifierlessKeybind.class
                ? new net.runelite.client.config.ModifierlessKeybind(code, mods) : new net.runelite.client.config.Keybind(code, mods);
        }
        Object constant = namedConstant(c, s);  // enum-like classes (FontType: REGULAR, BOLD, SMALL)
        if (constant != null) return constant;
        Serializer<Object> own = serializer(c);
        return own != null ? own.deserialize(s) : s;
    }

    private static int[] ints(String s, String by) {
        String[] p = s.split(by);
        int[] n = new int[p.length];
        for (int i = 0; i < n.length; i++) n[i] = Integer.parseInt(p[i]);
        return n;
    }

    /**
     * Desktop stores colours as decimal ARGB (String.valueOf(getRGB())) and reads them with
     * ColorUtil.fromString (Integer.decode: decimal, "#rrggbb", "0x..."). Hosts before gen 36 wrote
     * 8 bare hex digits ("66eaff67"); those still read as hex (an 8-digit decimal would be an ARGB
     * with alpha <= 5, which nothing writes).
     */
    static Color parseColor(String s) {
        s = s.trim();
        if (s.length() == 8 && s.matches("[0-9a-fA-F]{8}")) return new Color((int) Long.parseLong(s, 16), true);
        try {
            return new Color(Integer.decode(s), true);
        } catch (NumberFormatException e) {
            return new Color((int) Long.parseLong(s.startsWith("#") ? s.substring(1) : s, 16), true);
        }
    }

    static String objectToString(Object o) {
        if (o == null) return null;
        if (o instanceof Color) return String.valueOf(((Color) o).getRGB());  // desktop's form (decimal ARGB)
        // Only on/off is kept (desktop stores the whole object as JSON; sounds/tray don't apply here).
        if (o instanceof Notification) return ((Notification) o).isEnabled() ? "true" : "false";
        if (o instanceof Enum) return ((Enum<?>) o).name();
        if (o instanceof net.runelite.client.config.Keybind) {
            net.runelite.client.config.Keybind k = (net.runelite.client.config.Keybind) o;
            return k.getKeyCode() + ":" + k.getModifiers();
        }
        String constant = constantName(o);
        if (constant != null) return constant;
        if (o instanceof Duration) return Long.toString(((Duration) o).toMillis());
        if (o instanceof Set) return gson().toJson(o, Set.class);
        if (o instanceof byte[]) return java.util.Base64.getUrlEncoder().encodeToString((byte[]) o);
        if (o instanceof java.awt.Dimension) return ((java.awt.Dimension) o).width + "x" + ((java.awt.Dimension) o).height;
        if (o instanceof java.awt.Point) return ((java.awt.Point) o).x + ":" + ((java.awt.Point) o).y;
        if (o instanceof java.awt.Rectangle) {
            java.awt.Rectangle r = (java.awt.Rectangle) o;
            return r.x + ":" + r.y + ":" + r.width + ":" + r.height;
        }
        if (o instanceof net.runelite.api.coords.WorldPoint) {
            net.runelite.api.coords.WorldPoint p = (net.runelite.api.coords.WorldPoint) o;
            return p.getX() + ":" + p.getY() + ":" + p.getPlane();
        }
        Serializer<Object> own = serializer(o.getClass());
        return own != null ? own.serialize(o) : o.toString();
    }

    // One local profile; profiles aren't synced or switchable on the device.
    private final ConfigProfile profile = newProfile();

    private static ConfigProfile newProfile() {
        ConfigProfile p = new ConfigProfile(0);
        p.setName("default");
        p.setActive(true);
        return p;
    }

    public ConfigProfile getProfile() { return profile; }

    /** As on desktop: the group, @ConfigSection fields and @ConfigItem methods of a config's interface. */
    public ConfigDescriptor getConfigDescriptor(Config config) {
        Class<?> type = null;
        for (Class<?> iface : config.getClass().getInterfaces()) {
            if (iface.getAnnotation(ConfigGroup.class) != null) { type = iface; break; }
        }
        if (type == null) throw new IllegalArgumentException("Not a config group");
        java.util.List<ConfigSectionDescriptor> sections = new java.util.ArrayList<>();
        for (java.lang.reflect.Field f : type.getDeclaredFields()) {
            ConfigSection cs = f.getAnnotation(ConfigSection.class);
            if (cs == null || f.getType() != String.class) continue;
            try {
                sections.add(new ConfigSectionDescriptor(String.valueOf(f.get(null)), cs));
            } catch (IllegalAccessException ignored) { }
        }
        sections.sort(java.util.Comparator.comparingInt(ConfigSectionDescriptor::position).thenComparing(ConfigSectionDescriptor::name));
        java.util.List<ConfigItemDescriptor> items = new java.util.ArrayList<>();
        for (java.lang.reflect.Method m : type.getMethods()) {
            ConfigItem ci = m.getAnnotation(ConfigItem.class);
            if (ci == null || m.getParameterTypes().length != 0) continue;
            items.add(new ConfigItemDescriptor(ci, m.getGenericReturnType(), m.getAnnotation(Range.class),
                m.getAnnotation(Alpha.class), m.getAnnotation(Units.class)));
        }
        items.sort(java.util.Comparator.comparingInt(ConfigItemDescriptor::position).thenComparing(ConfigItemDescriptor::name));
        return new ConfigDescriptor(type.getAnnotation(ConfigGroup.class), sections, items);
    }

    /** A public static final field of class c, of type c, named `name` (enum-like constant classes). */
    private static Object namedConstant(Class<?> c, String name) {
        try {
            java.lang.reflect.Field f = c.getField(name);
            int m = f.getModifiers();
            if (java.lang.reflect.Modifier.isStatic(m) && f.getType() == c) return f.get(null);
        } catch (ReflectiveOperationException | RuntimeException ignored) { }
        return null;
    }

    private static String constantName(Object o) {
        Class<?> c = o.getClass();
        if (c.getName().startsWith("java.")) return null;
        for (java.lang.reflect.Field f : c.getFields()) {
            int m = f.getModifiers();
            if (!java.lang.reflect.Modifier.isStatic(m) || f.getType() != c) continue;
            try {
                if (f.get(null) == o) return f.getName();
            } catch (IllegalAccessException ignored) { }
        }
        return null;
    }
}
