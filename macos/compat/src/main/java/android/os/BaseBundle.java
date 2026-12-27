package android.os;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public class BaseBundle {
    final Map<String, Object> values = new LinkedHashMap<>();

    @SuppressWarnings("unchecked")
    <T> T find(String key, Class<?> cls, T fallback) {
        Object value = values.get(key);
        return cls.isInstance(value) ? (T) value : fallback;
    }

    /** For Intent, whose extras can be of any type. */
    public void putObject(String key, Object value) {
        values.put(key, value);
    }

    public int size() { return values.size(); }
    public boolean isEmpty() { return values.isEmpty(); }
    public void clear() { values.clear(); }
    public boolean containsKey(String key) { return values.containsKey(key); }
    public Object get(String key) { return values.get(key); }
    public void remove(String key) { values.remove(key); }
    public Set<String> keySet() { return values.keySet(); }

    public void putString(String key, String value) { values.put(key, value); }
    public void putInt(String key, int value) { values.put(key, value); }
    public void putLong(String key, long value) { values.put(key, value); }
    public void putDouble(String key, double value) { values.put(key, value); }
    public void putBoolean(String key, boolean value) { values.put(key, value); }
    public void putStringArray(String key, String[] value) { values.put(key, value); }
    public void putLongArray(String key, long[] value) { values.put(key, value); }
    public void putIntArray(String key, int[] value) { values.put(key, value); }

    public String getString(String key) { return find(key, String.class, null); }
    public String getString(String key, String fallback) { return find(key, String.class, fallback); }
    public int getInt(String key) { return getInt(key, 0); }
    public int getInt(String key, int fallback) { return find(key, Integer.class, fallback); }
    public long getLong(String key) { return getLong(key, 0); }
    public long getLong(String key, long fallback) { return find(key, Long.class, fallback); }
    public double getDouble(String key) { return getDouble(key, 0); }
    public double getDouble(String key, double fallback) { return find(key, Double.class, fallback); }
    public boolean getBoolean(String key) { return getBoolean(key, false); }
    public boolean getBoolean(String key, boolean fallback) { return find(key, Boolean.class, fallback); }
    public String[] getStringArray(String key) { return find(key, String[].class, null); }
    public long[] getLongArray(String key) { return find(key, long[].class, null); }
    public void putBooleanArray(String key, boolean[] value) { values.put(key, value); }
    public boolean[] getBooleanArray(String key) { return find(key, boolean[].class, null); }
    public int[] getIntArray(String key) { return find(key, int[].class, null); }

    @Override
    public String toString() {
        return "Bundle" + values;
    }
}
