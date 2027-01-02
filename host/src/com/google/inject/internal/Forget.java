package com.google.inject.internal;

import com.google.common.cache.Cache;
import com.google.inject.Injector;
import com.google.inject.Key;
import com.google.inject.TypeLiteral;
import com.google.inject.spi.InjectionPoint;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Map;
import java.util.Set;

/**
 * The plugin host's, not Guice's (in its package for what it reads). Guice makes a class that no module binds in the topmost injector that
 * can make it, and keeps what it made there, and the names its children bind, as long as that injector lives. A plugin's injector is a child
 * of the host's: taken away, it would leave its classes there and, by their statics and its class loader, all that it ever held.
 */
public final class Forget {
    private Forget() {}

    /** Nothing of that jar stays in the host's injector; its plugins are stopped. */
    public static void jar(ClassLoader jar, Injector host) throws ReflectiveOperationException {
        InjectorImpl in = (InjectorImpl) host;
        synchronized (in.state.lock()) {
            in.jitBindings.keySet().removeIf(k -> of(k, jar));
            // These two keep what failed as well: a class that needs what only its plugin binds is tried here first.
            for (Object k : made(in.constructors)) if (of(((InjectionPoint) k).getDeclaringType().getType(), jar)) in.constructors.remove((InjectionPoint) k);
            for (Object k : made(in.membersInjectorStore)) if (of(((TypeLiteral<?>) k).getType(), jar)) in.membersInjectorStore.remove((TypeLiteral<?>) k);
            // Not its own remove(binding): that looks for the binding in a map of KeyBinding, and finds none.
            Set<?> heard = ((Cache<?, ?>) field(in.provisionListenerStore, "cache")).asMap().keySet();
            for (Object k : new ArrayList<>(heard)) if (of((Key<?>) field(k, "key"), jar)) heard.remove(k);
            in.failedJitBindings.removeIf(k -> of(k, jar));
            // What a plugin's injector bound, and those the plugin made of it (Quest Helper's, one for each quest): WeakKeySet drops that once
            // their state is collected, which it may hold itself.
            Object names = field(in.state, "blacklistedKeys");
            Method drop = names.getClass().getDeclaredMethod("cleanUpForCollectedState", Set.class);
            drop.setAccessible(true);
            for (Object of : new ArrayList<>(((Cache<?, ?>) field(names, "evictionCache")).asMap().values())) {
                boolean its = false;
                for (Object bound : (Set<?>) of) its |= of((Key<?>) field(bound, "key"), jar);
                if (!its) continue;
                drop.invoke(names, of);
                ((Set<?>) of).clear();
            }
        }
    }

    /** Nor in a Gson that the host shares with its plugins, which keeps how each type it met is read. */
    public static void jar(ClassLoader jar, com.google.gson.Gson shared) throws ReflectiveOperationException {
        ((Map<?, ?>) field(shared, "typeTokenCache")).keySet().removeIf(t -> of(((com.google.gson.reflect.TypeToken<?>) t).getType(), jar));
    }

    /** The keys of one of Guice's stores, those that failed among them. */
    private static Collection<?> made(Object store) throws ReflectiveOperationException {
        Cache<?, ?> all = (Cache<?, ?>) field(FailableCache.class, field(store, "cache"), "delegate");
        return new ArrayList<>(all.asMap().keySet());
    }

    private static Object field(Object of, String name) throws ReflectiveOperationException { return field(of.getClass(), of, name); }

    private static Object field(Class<?> in, Object of, String name) throws ReflectiveOperationException {
        Field f = in.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(of);
    }

    private static boolean of(Key<?> k, ClassLoader jar) { return of(k.getTypeLiteral().getType(), jar); }

    /** Whether the type names a class of that jar. */
    private static boolean of(Type t, ClassLoader jar) {
        if (t instanceof ParameterizedType) {
            for (Type a : ((ParameterizedType) t).getActualTypeArguments()) if (of(a, jar)) return true;
            return of(((ParameterizedType) t).getRawType(), jar);
        }
        if (!(t instanceof Class)) return false;
        Class<?> c = (Class<?>) t;
        while (c.isArray()) c = c.getComponentType();
        return c.getClassLoader() == jar;
    }
}
