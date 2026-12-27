package android.os;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

public final class Bundle extends BaseBundle implements Cloneable, Parcelable {
    public static final Bundle EMPTY = new Bundle();

    public Bundle() {}

    public Bundle(int capacity) {}

    public Bundle(Bundle other) {
        putAll(other);
    }

    @Override
    public Bundle clone() {
        return new Bundle(this);
    }

    public void putAll(Bundle other) {
        values.putAll(other.values);
    }

    public void putFloat(String key, float value) { values.put(key, value); }
    public void putCharSequence(String key, CharSequence value) { values.put(key, value); }
    public void putBundle(String key, Bundle value) { values.put(key, value); }
    public void putParcelable(String key, Parcelable value) { values.put(key, value); }
    public void putSerializable(String key, Serializable value) { values.put(key, value); }
    public void putStringArrayList(String key, ArrayList<String> value) { values.put(key, value); }
    public void putParcelableArrayList(String key, ArrayList<? extends Parcelable> value) { values.put(key, value); }

    public float getFloat(String key) { return getFloat(key, 0f); }
    public float getFloat(String key, float fallback) { return find(key, Float.class, fallback); }
    public CharSequence getCharSequence(String key) { return find(key, CharSequence.class, null); }
    public Bundle getBundle(String key) { return find(key, Bundle.class, null); }
    public Serializable getSerializable(String key) { return find(key, Serializable.class, null); }
    public ArrayList<String> getStringArrayList(String key) { return find(key, List.class, null); }
    public <T extends Parcelable> T getParcelable(String key) { return find(key, Parcelable.class, null); }
    public <T> T getParcelable(String key, Class<T> cls) { return find(key, cls, null); }
    public <T extends Parcelable> ArrayList<T> getParcelableArrayList(String key) { return find(key, List.class, null); }
}
