package dev.bettercoppergolemsorting.debug;

import dev.bettercoppergolemsorting.SortingConfig;
import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reflection-based debug probe for inspecting internal state while testing in game.
 *
 * <p>Only usable when {@link SortingConfig#debug()} is true ({@code debug_logging = true}).
 * When the switch is off every entry point fails fast with {@link IllegalStateException} before
 * touching reflection, so the probe stays inert in a release game.
 *
 * <p>Fields and methods are looked up by walking the superclass chain with
 * {@code getDeclaredField}/{@code getDeclaredMethod}; Java has no public-only shortcut for that.
 * Resolved members are cached as {@link Field}/{@link Method} handles keyed by
 * {@code owner + name}, so the per-tick lookup cost is paid once.
 *
 * <p><b>Mapping caveat.</b> Reflection is driven by string names. In the dev client those are
 * Mojang names ({@code net.minecraft...}), but a production jar is obfuscated and the names
 * differ. Do not rely on string reflection in shipped behaviour; this class is a debugging aid
 * only and should be called from temporary test code.
 */
public final class DebugProbe {
    private static final String DISABLED_MESSAGE =
            "DebugProbe disabled: set debug_logging = true in sorting config to use it";

    private static final Map<String, Field> FIELD_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, Method> METHOD_CACHE = new ConcurrentHashMap<>();

    private DebugProbe() {}

    /**
     * Reads an instance field by name on {@code target}, walking the superclass chain. Static
     * fields are read through {@link #fieldOf(Class, String)}.
     */
    public static <T> T field(Object target, String name) {
        requireEnabled();
        if (target == null) {
            throw new IllegalArgumentException("no target instance: use fieldOf(Class, name) for static fields");
        }
        Field field = resolveField(target.getClass(), name);
        try {
            return cast(field.get(target));
        } catch (IllegalAccessException e) {
            throw failure("read field " + name, target.getClass(), e);
        }
    }

    /**
     * Reads a static field by name, walking the superclass chain of {@code type}.
     */
    public static <T> T fieldOf(Class<?> type, String name) {
        requireEnabled();
        if (type == null) {
            throw new IllegalArgumentException("fieldOf needs a non-null type");
        }
        Field field = resolveField(type, name);
        try {
            return cast(field.get(null));
        } catch (IllegalAccessException e) {
            throw failure("read static field " + name, type, e);
        }
    }

    /**
     * Sets a field by name on an instance (or on a static field when {@code target} is
     * {@code null}). Returns the previous value, mirroring {@link Field#set}.
     */
    public static Object setField(Object target, String name, Object value) {
        requireEnabled();
        Field field = resolveField(target == null ? null : target.getClass(), name);
        Object owner = Modifier.isStatic(field.getModifiers()) ? null : target;
        try {
            Object previous = field.get(owner);
            field.set(owner, value);
            return previous;
        } catch (IllegalAccessException e) {
            throw failure("write field " + name, target == null ? null : target.getClass(), e);
        }
    }

    /**
     * Invokes a method by name on an instance, walking the superclass chain.
     */
    public static Object invoke(Object target, String name, Object... args) {
        requireEnabled();
        if (target == null) {
            throw new IllegalArgumentException("instance invoke needs a non-null target");
        }
        Method method = resolveMethod(target.getClass(), name, args);
        return invokeResolved(target, method, args);
    }

    /**
     * Invokes a static method by name on the given class, walking the superclass chain.
     */
    public static Object invokeStatic(Class<?> owner, String name, Object... args) {
        requireEnabled();
        if (owner == null) {
            throw new IllegalArgumentException("static invoke needs a non-null owner class");
        }
        Method method = resolveMethod(owner, name, args);
        return invokeResolved(null, method, args);
    }

    /**
     * Walks from {@code type} up to {@link Object} and returns the first declared field with this
     * name. Throws {@link IllegalArgumentException} when no class in the chain declares it.
     */
    public static Field resolveField(Class<?> type, String name) {
        if (type == null) {
            throw new IllegalArgumentException("resolveField needs a non-null type");
        }
        Class<?> current = type;
        while (current != null && current != Object.class) {
            String key = current.getName() + "#" + name;
            Field cached = FIELD_CACHE.get(key);
            if (cached != null) {
                return cached;
            }
            try {
                Field field = current.getDeclaredField(name);
                makeAccessible(field);
                FIELD_CACHE.put(key, field);
                return field;
            } catch (NoSuchFieldException notHere) {
                current = current.getSuperclass();
            }
        }
        throw new IllegalArgumentException("field '" + name + "' not found on " + type.getName()
                + " (walked superclass chain up to Object)");
    }

    /**
     * Walks from {@code type} up to {@link Object} and returns the first declared method whose
     * name and parameter count match {@code args}, preferring an exact parameter-type match.
     * Probes pass the values they already hold, so a count match is the fallback.
     */
    public static Method resolveMethod(Class<?> type, String name, Object[] args) {
        if (type == null) {
            throw new IllegalArgumentException("resolveMethod needs a non-null type");
        }
        Object[] safeArgs = args == null ? new Object[0] : args;
        Class<?>[] argTypes = new Class<?>[safeArgs.length];
        for (int i = 0; i < safeArgs.length; i++) {
            argTypes[i] = safeArgs[i] == null ? Object.class : safeArgs[i].getClass();
        }
        Class<?> current = type;
        while (current != null && current != Object.class) {
            String key = current.getName() + "#" + name + "/" + argTypes.length;
            Method cached = METHOD_CACHE.get(key);
            if (cached != null) {
                return cached;
            }
            for (Method method : current.getDeclaredMethods()) {
                if (!method.getName().equals(name) || method.getParameterCount() != argTypes.length) {
                    continue;
                }
                if (parametersMatch(method.getParameterTypes(), argTypes)) {
                    makeAccessible(method);
                    METHOD_CACHE.put(key, method);
                    return method;
                }
            }
            current = current.getSuperclass();
        }
        throw new IllegalArgumentException("method '" + name + "' with " + argTypes.length
                + " arg(s) not found on " + type.getName() + " (walked superclass chain up to Object)");
    }

    private static Object invokeResolved(Object target, Method method, Object[] args) {
        boolean isStatic = Modifier.isStatic(method.getModifiers());
        try {
            return method.invoke(isStatic ? null : target, args == null ? new Object[0] : args);
        } catch (ReflectiveOperationException e) {
            throw failure("invoke method " + method.getName(),
                    target == null ? null : target.getClass(), e);
        }
    }

    private static boolean parametersMatch(Class<?>[] declared, Class<?>[] actual) {
        for (int i = 0; i < declared.length; i++) {
            Class<?> param = declared[i];
            Class<?> arg = actual[i];
            if (param == arg || param.isAssignableFrom(arg)) {
                continue;
            }
            if (param.isPrimitive() && !arg.isPrimitive()) {
                // Boxed argument against a primitive parameter: primitive != wrapper class, but
                // the value fits when the box is the matching wrapper -- let invoke() unbox it
                // and report a genuine type mismatch.
                continue;
            }
            return false;
        }
        return true;
    }

    private static void makeAccessible(AccessibleObject member) {
        if (!member.trySetAccessible()) {
            throw new IllegalStateException("cannot make member accessible: " + member);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T cast(Object value) {
        return (T) value;
    }

    private static void requireEnabled() {
        if (!SortingConfig.debug()) {
            throw new IllegalStateException(DISABLED_MESSAGE);
        }
    }

    private static IllegalStateException failure(String action, Class<?> type, Exception cause) {
        String where = type == null ? "<static>" : type.getName();
        return new IllegalStateException("DebugProbe failed to " + action + " on " + where
                + ": " + cause.getMessage(), cause);
    }

    /** Ordered class names from {@code type} up to {@link Object}, for diagnostics. */
    public static String superclassChain(Class<?> type) {
        Deque<String> names = new ArrayDeque<>();
        Class<?> current = type;
        while (current != null) {
            names.addLast(current.getName());
            current = current.getSuperclass();
        }
        return String.join(" -> ", names);
    }
}
