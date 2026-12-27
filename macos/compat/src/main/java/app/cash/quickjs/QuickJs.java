package app.cash.quickjs;

import java.io.Closeable;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import org.mozilla.javascript.BaseFunction;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.ContextFactory;
import org.mozilla.javascript.Function;
import org.mozilla.javascript.NativeArray;
import org.mozilla.javascript.RhinoException;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;
import org.mozilla.javascript.Undefined;

/**
 * Runs the scripts of extensions. The library with this class has no version for Macs with Apple silicon,
 * so this has the same functions with an engine made in Java.
 */
public final class QuickJs implements Closeable {
    private static final ContextFactory FACTORY = new ContextFactory() {
        @Override
        protected Context makeContext() {
            Context context = super.makeContext();
            // Scripts are only used once, translating them to Java first would take longer
            context.setInterpretedMode(true);
            context.setLanguageVersion(Context.VERSION_ES6);
            // They come from websites and must not use anything of Java
            context.setClassShutter(name -> false);
            return context;
        }
    };

    private interface Action<T> {
        T run(Context context) throws RhinoException;
    }

    private final Scriptable scope;
    private boolean isClosed;

    private QuickJs() {
        scope = in(Context::initSafeStandardObjects);
    }

    public static QuickJs create() {
        return new QuickJs();
    }

    private static <T> T in(Action<T> action) {
        Context context = FACTORY.enterContext();
        try {
            return action.run(context);
        } catch (RhinoException e) {
            throw new QuickJsException(e.details(), e.getScriptStackTrace());
        } finally {
            Context.exit();
        }
    }

    private void check() {
        if (isClosed) throw new IllegalStateException("QuickJs instance was closed");
    }

    public synchronized Object evaluate(String script, String fileName) {
        check();
        return in(context -> {
            Object result = context.evaluateString(scope, script, fileName, 1, null);
            context.processMicrotasks();
            return toJava(result);
        });
    }

    public Object evaluate(String script) {
        return evaluate(script, "?");
    }

    /** Lets scripts use the functions that {@code type} has. */
    public synchronized <T> void set(String name, Class<T> type, T object) {
        check();
        if (!type.isInterface()) throw new UnsupportedOperationException("Only interfaces can be bound. Received: " + type);
        if (!type.isInstance(object)) throw new IllegalArgumentException(object + " is not a " + type);
        Map<String, Method> methods = new LinkedHashMap<>();
        for (Method method : type.getMethods()) {
            if (methods.put(method.getName(), method) != null) {
                throw new UnsupportedOperationException(method.getName() + " is overloaded in " + type);
            }
        }
        in(context -> {
            Scriptable target = context.newObject(scope);
            methods.forEach((key, method) -> ScriptableObject.putProperty(target, key, new BaseFunction(scope, ScriptableObject.getFunctionPrototype(scope)) {
                @Override
                public Object call(Context context, Scriptable scope, Scriptable self, Object[] values) {
                    Class<?>[] types = method.getParameterTypes();
                    Object[] arguments = new Object[types.length];
                    for (int i = 0; i < types.length; i++) {
                        arguments[i] = convert(i < values.length ? toJava(values[i]) : null, types[i]);
                    }
                    try {
                        method.setAccessible(true);
                        return toScript(context, method.invoke(object, arguments));
                    } catch (InvocationTargetException e) {
                        throw Context.throwAsScriptRuntimeEx(e.getCause());
                    } catch (IllegalAccessException e) {
                        throw Context.throwAsScriptRuntimeEx(e);
                    }
                }
            }));
            ScriptableObject.putProperty(scope, name, target);
            return null;
        });
    }

    /** The object {@code name} of the scripts, whose functions are called with those of {@code type}. */
    public synchronized <T> T get(String name, Class<T> type) {
        check();
        if (!type.isInterface()) throw new UnsupportedOperationException("Only interfaces can be proxied. Received: " + type);
        Object found = ScriptableObject.getProperty(scope, name);
        if (!(found instanceof Scriptable)) {
            throw new QuickJsException("A global JavaScript object called " + name + " was not found");
        }
        Scriptable target = (Scriptable) found;
        for (Method method : type.getMethods()) {
            if (!(ScriptableObject.getProperty(target, method.getName()) instanceof Function)) {
                throw new QuickJsException("JavaScript global " + name + " has no method called " + method.getName());
            }
        }
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, values) -> {
            if (method.getDeclaringClass() == Object.class) {
                switch (method.getName()) {
                    case "equals": return proxy == values[0];
                    case "hashCode": return System.identityHashCode(proxy);
                    default: return "QuickJsProxy{" + name + "}";
                }
            }
            synchronized (this) {
                check();
                return in(context -> {
                    Object[] arguments = values == null ? new Object[0] : new Object[values.length];
                    for (int i = 0; i < arguments.length; i++) arguments[i] = toScript(context, values[i]);
                    Function function = (Function) ScriptableObject.getProperty(target, method.getName());
                    return convert(toJava(function.call(context, scope, target, arguments)), method.getReturnType());
                });
            }
        }));
    }

    /** The original makes bytecode, whoever uses it only gives it to {@link #execute}. */
    public synchronized byte[] compile(String script, String fileName) {
        check();
        in(context -> context.compileString(script, fileName, 1, null));
        return script.getBytes(StandardCharsets.UTF_8);
    }

    public Object execute(byte[] bytecode) {
        return evaluate(new String(bytecode, StandardCharsets.UTF_8));
    }

    @Override
    public synchronized void close() {
        isClosed = true;
    }

    /** Text, numbers, booleans and arrays of them. Everything else is null, like in the original. */
    private static Object toJava(Object value) {
        if (value == null || Undefined.isUndefined(value) || value == Scriptable.NOT_FOUND) return null;
        if (value instanceof CharSequence) return value.toString();
        if (value instanceof Boolean) return value;
        if (value instanceof Number) {
            double number = ((Number) value).doubleValue();
            boolean isNegativeZero = number == 0 && 1 / number < 0;
            return number == (int) number && !isNegativeZero ? (Object) (int) number : (Object) number;
        }
        if (value instanceof NativeArray) {
            NativeArray array = (NativeArray) value;
            Object[] result = new Object[(int) array.getLength()];
            for (int i = 0; i < result.length; i++) result[i] = toJava(ScriptableObject.getProperty(array, i));
            return result;
        }
        return null;
    }

    private Object toScript(Context context, Object value) {
        if (value instanceof Object[]) {
            Object[] values = (Object[]) value;
            Object[] result = new Object[values.length];
            for (int i = 0; i < result.length; i++) result[i] = toScript(context, values[i]);
            return context.newArray(scope, result);
        }
        return value;
    }

    private static Object convert(Object value, Class<?> type) {
        if (type == String.class || type == Object.class || value == null || !(value instanceof Number)) return value;
        Number number = (Number) value;
        if (type == double.class || type == Double.class) return number.doubleValue();
        if (type == int.class || type == Integer.class) return number.intValue();
        if (type == long.class || type == Long.class) return number.longValue();
        if (type == float.class || type == Float.class) return number.floatValue();
        return value;
    }
}
