package androidx.preference;

import java.util.Set;

public abstract class PreferenceDataStore {
    public void putString(String key, String value) {}

    public void putStringSet(String key, Set<String> values) {}

    public void putInt(String key, int value) {}

    public void putLong(String key, long value) {}

    public void putFloat(String key, float value) {}

    public void putBoolean(String key, boolean value) {}

    public String getString(String key, String fallback) {
        return fallback;
    }

    public Set<String> getStringSet(String key, Set<String> fallback) {
        return fallback;
    }

    public int getInt(String key, int fallback) {
        return fallback;
    }

    public long getLong(String key, long fallback) {
        return fallback;
    }

    public float getFloat(String key, float fallback) {
        return fallback;
    }

    public boolean getBoolean(String key, boolean fallback) {
        return fallback;
    }
}
