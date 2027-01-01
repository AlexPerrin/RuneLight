package net.runelite.client.plugins;

import android.util.Log;
import com.google.inject.Injector;
import com.google.inject.Key;
import com.google.inject.Module;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import net.runelite.client.RuneLite;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.RuneLiteConfig;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.events.PluginChanged;
import net.runelite.client.task.Schedule;
import net.runelite.client.task.ScheduledMethod;
import net.runelite.client.task.Scheduler;
import net.runelite.client.util.GameEventManager;
import net.runelite.host.Host;

/**
 * Replaces RuneLite's PluginManager (same name and the same way of switching a plugin): every plugin the app has, which are on
 * (the setting `runelite.<its name>`, else its default), and starting and stopping them. A switch is, as in RuneLite's own plugin
 * list and on the EDT, setPluginEnabled and then startPlugin or stopPlugin. A plugin's injector is made when it is first needed,
 * not when the plugin is loaded as on desktop: the app does not pay at its start for the plugins that are off.
 */
public class PluginManager {
    private final ConfigManager configManager;
    private final EventBus eventBus;
    private final List<Plugin> plugins = new CopyOnWriteArrayList<>();
    private final List<Plugin> active = new CopyOnWriteArrayList<>();
    /** On by themselves, whatever their descriptor says: someone put their jar there. */
    private final Set<Plugin> added = Collections.newSetFromMap(new ConcurrentHashMap<>());
    /** Off by themselves, whatever their descriptor says (host/plugins/core.txt gives the reason of each). */
    private final Set<Plugin> held = Collections.newSetFromMap(new ConcurrentHashMap<>());
    /** Loaded only because another plugin is built on its services, where a jar took its place: in no list, never started. */
    private final List<Plugin> servicesOnly = new ArrayList<>();

    public PluginManager(ConfigManager configManager, EventBus eventBus) {
        this.configManager = configManager;
        this.eventBus = eventBus;
    }

    /** Host: a plugin of a jar, in the plugins folder or of the Hub; null when one of that class name is there already. */
    public Plugin addFromJar(Class<? extends Plugin> type) throws PluginInstantiationException {
        Plugin p = load(type);
        if (p != null) added.add(p);
        return p;
    }

    /** Host: a plugin of a jar that is taken away, stopped before. */
    public void remove(Plugin plugin) {
        plugins.remove(plugin);
        added.remove(plugin);
    }

    /** Host: one that comes with the app, unless a jar brought a plugin of that class. offByDefault: although RuneLite has it on. */
    public void addBuiltIn(Class<? extends Plugin> type, boolean offByDefault) throws PluginInstantiationException {
        Plugin p = load(type);
        if (p != null && offByDefault) held.add(p);
    }

    /** The plugin, or null when one of that class name is there already. */
    private Plugin load(Class<? extends Plugin> type) throws PluginInstantiationException {
        for (Plugin p : plugins) if (p.getClass().getName().equals(type.getName())) return null;
        Plugin p = create(type);
        plugins.add(p);
        return p;
    }

    private static Plugin create(Class<? extends Plugin> type) throws PluginInstantiationException {
        try {
            return type.getDeclaredConstructor().newInstance();
        } catch (Throwable t) {
            throw new PluginInstantiationException(t);
        }
    }

    /** The plugin's own injector, a child of the host's: the plugin is its own module, beside the services of those it depends on. */
    private synchronized Injector injector(Plugin plugin) throws PluginInstantiationException {
        if (plugin.injector != null) return plugin.injector;
        Class<? extends Plugin> type = plugin.getClass();
        List<Module> modules = new ArrayList<>();
        for (PluginDependency d : dependencies(type)) {
            Plugin on = dependency(d.value());
            injector(on);  // its services are of its own injector's objects
            Module services = on.getPublicModule();
            if (services == null) throw new PluginInstantiationException(d.value().getName() + " exposes no services");
            modules.add(services);
        }
        modules.add(plugin);
        @SuppressWarnings("unchecked")
        Class<Plugin> bound = (Class<Plugin>) type;
        modules.add(binder -> binder.bind(bound).toInstance(plugin));
        try {
            plugin.injector = RuneLite.getInjector().createChildInjector(modules);
        } catch (Throwable t) {
            throw new PluginInstantiationException(t);
        }
        for (Config c : configs(plugin.injector)) configManager.setDefaultConfiguration(c, false);
        return plugin.injector;
    }

    /** By the class itself, not its name: a jar's class of the same name is another type to who was compiled with this one. */
    private Plugin dependency(Class<? extends Plugin> type) throws PluginInstantiationException {
        for (Plugin p : plugins) if (p.getClass() == type) return p;
        for (Plugin p : servicesOnly) if (p.getClass() == type) return p;
        Plugin p = create(type);
        servicesOnly.add(p);
        return p;
    }

    private static List<PluginDependency> dependencies(Class<? extends Plugin> type) {
        List<PluginDependency> out = new ArrayList<>();
        // getAnnotationsByType answers nothing on ART for a single @PluginDependency (Fishing's)
        PluginDependency one = type.getAnnotation(PluginDependency.class);
        if (one != null) out.add(one);
        PluginDependencies many = type.getAnnotation(PluginDependencies.class);
        if (many != null) Collections.addAll(out, many.value());
        return out;
    }

    private static List<Config> configs(Injector injector) {
        List<Config> out = new ArrayList<>();
        for (Key<?> key : injector.getBindings().keySet())
            if (Config.class.isAssignableFrom(key.getTypeLiteral().getRawType())) out.add((Config) injector.getInstance(key));
        return out;
    }

    /** Host, at its start: starts every plugin that is on. One that fails is logged and leaves the others alone. */
    public void startPlugins() {
        for (Plugin p : plugins) {
            try {
                Host.runAsEdtAtStartup(() -> { startPlugin(p); return null; });
            } catch (Throwable t) {
                Log.e(Host.TAG, "plugin " + p.getClass().getName() + " failed to start", t);
            }
        }
    }

    public boolean startPlugin(Plugin plugin) throws PluginInstantiationException {
        if (active.contains(plugin) || !isPluginEnabled(plugin)) return false;
        for (Plugin other : conflictsForPlugin(plugin)) {
            if (isPluginEnabled(other)) setPluginEnabled(other, false);
            stopPlugin(other);
        }
        Injector injector = injector(plugin);
        active.add(plugin);
        try {
            plugin.startUp();
            injector.getInstance(GameEventManager.class).simulateGameEvents(plugin);  // what is in the scene already, when it starts in the game
            eventBus.register(plugin);
            for (Method m : plugin.getClass().getMethods()) {
                Schedule s = m.getAnnotation(Schedule.class);
                if (s != null) scheduler().addScheduledMethod(new ScheduledMethod(s, m, plugin, null));
            }
            Log.i(Host.TAG, "started plugin " + plugin.getName());
            eventBus.post(new PluginChanged(plugin, true));
            return true;
        } catch (Throwable t) {
            try {
                stopPlugin(plugin);
            } catch (Throwable t2) {
                Log.e(Host.TAG, "could not stop plugin " + plugin.getName(), t2);
            }
            throw new PluginInstantiationException(t);
        }
    }

    public boolean stopPlugin(Plugin plugin) throws PluginInstantiationException {
        if (!active.remove(plugin)) return false;
        for (ScheduledMethod m : new ArrayList<>(scheduler().getScheduledMethods()))
            if (m.getObject() == plugin) scheduler().removeScheduledMethod(m);
        eventBus.unregister(plugin);
        try {
            plugin.shutDown();
        } catch (Exception e) {
            throw new PluginInstantiationException(e);
        }
        Log.i(Host.TAG, "stopped plugin " + plugin.getName());
        eventBus.post(new PluginChanged(plugin, false));
        return true;
    }

    private static Scheduler scheduler() { return RuneLite.getInjector().getInstance(Scheduler.class); }

    /** Keeps whether it is on; starting or stopping it is the caller's, as on desktop. */
    public void setPluginEnabled(Plugin plugin, boolean enabled) {
        configManager.setConfiguration(RuneLiteConfig.GROUP_NAME, key(plugin), String.valueOf(enabled));
        if (!enabled) return;
        for (Plugin other : conflictsForPlugin(plugin)) if (isPluginEnabled(other)) setPluginEnabled(other, false);
    }

    public boolean isPluginEnabled(Plugin plugin) {
        String kept = configManager.getConfiguration(RuneLiteConfig.GROUP_NAME, key(plugin));
        if (kept != null) return Boolean.parseBoolean(kept);
        return added.contains(plugin) || !held.contains(plugin) && descriptor(plugin).enabledByDefault();
    }

    private static PluginDescriptor descriptor(Plugin plugin) { return plugin.getClass().getAnnotation(PluginDescriptor.class); }

    private static String key(Plugin plugin) {
        String name = descriptor(plugin).configName();
        return (name.isEmpty() ? plugin.getClass().getSimpleName() : name).toLowerCase(java.util.Locale.ROOT);
    }

    public boolean isPluginActive(Plugin plugin) { return active.contains(plugin); }

    /** Every plugin the app has, on or off. */
    public Collection<Plugin> getPlugins() { return Collections.unmodifiableList(plugins); }

    /** Host: those that run. */
    public List<Plugin> getActive() { return Collections.unmodifiableList(active); }

    /** As on desktop: those of the same name, and those with a conflict in common. */
    public List<Plugin> conflictsForPlugin(Plugin plugin) {
        Set<String> names = names(plugin);
        List<Plugin> out = new ArrayList<>();
        for (Plugin p : plugins) if (p != plugin && !Collections.disjoint(names, names(p))) out.add(p);
        return out;
    }

    private static Set<String> names(Plugin plugin) {
        Set<String> out = new HashSet<>(Arrays.asList(descriptor(plugin).conflicts()));
        out.add(plugin.getName());
        return out;
    }

    public Config getPluginConfigProxy(Plugin plugin) {
        List<Config> all = getPluginConfigProxies(Collections.singletonList(plugin));
        return all.isEmpty() ? null : all.get(0);
    }

    public List<Config> getPluginConfigProxies(Collection<Plugin> of) {
        List<Config> out = new ArrayList<>();
        if (of == null) out.addAll(configs(RuneLite.getInjector()));
        for (Plugin p : of == null ? plugins : of) {
            try {
                out.addAll(configs(injector(p)));
            } catch (PluginInstantiationException e) {
                Log.e(Host.TAG, "no settings of " + p.getClass().getName(), e);
            }
        }
        return out;
    }
}
