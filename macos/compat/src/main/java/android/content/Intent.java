package android.content;

import android.net.Uri;
import android.os.Bundle;
import android.os.Parcelable;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

public class Intent implements Parcelable, Cloneable {
    public static final String ACTION_MAIN = "android.intent.action.MAIN";
    public static final String ACTION_VIEW = "android.intent.action.VIEW";
    public static final String ACTION_SEND = "android.intent.action.SEND";
    public static final String ACTION_SENDTO = "android.intent.action.SENDTO";
    public static final String ACTION_SEARCH = "android.intent.action.SEARCH";
    public static final String ACTION_CHOOSER = "android.intent.action.CHOOSER";
    public static final String ACTION_GET_CONTENT = "android.intent.action.GET_CONTENT";
    public static final String ACTION_OPEN_DOCUMENT = "android.intent.action.OPEN_DOCUMENT";
    public static final String ACTION_DELETE = "android.intent.action.DELETE";
    public static final String ACTION_PROCESS_TEXT = "android.intent.action.PROCESS_TEXT";
    public static final String EXTRA_INTENT = "android.intent.extra.INTENT";
    public static final String EXTRA_TEXT = "android.intent.extra.TEXT";
    public static final String EXTRA_TITLE = "android.intent.extra.TITLE";
    public static final String EXTRA_SUBJECT = "android.intent.extra.SUBJECT";
    public static final String EXTRA_STREAM = "android.intent.extra.STREAM";
    public static final String EXTRA_MIME_TYPES = "android.intent.extra.MIME_TYPES";
    public static final String EXTRA_PROCESS_TEXT = "android.intent.extra.PROCESS_TEXT";
    public static final String ACTION_PACKAGE_ADDED = "android.intent.action.PACKAGE_ADDED";
    public static final String ACTION_PACKAGE_REPLACED = "android.intent.action.PACKAGE_REPLACED";
    public static final String ACTION_PACKAGE_REMOVED = "android.intent.action.PACKAGE_REMOVED";
    public static final String EXTRA_REPLACING = "android.intent.extra.REPLACING";
    public static final String CATEGORY_DEFAULT = "android.intent.category.DEFAULT";
    public static final String CATEGORY_OPENABLE = "android.intent.category.OPENABLE";
    public static final String CATEGORY_BROWSABLE = "android.intent.category.BROWSABLE";
    public static final String CATEGORY_LAUNCHER = "android.intent.category.LAUNCHER";
    public static final int FLAG_GRANT_READ_URI_PERMISSION = 1;
    public static final int FLAG_GRANT_WRITE_URI_PERMISSION = 2;
    public static final int FLAG_GRANT_PERSISTABLE_URI_PERMISSION = 0x40;
    public static final int FLAG_ACTIVITY_NO_ANIMATION = 0x00010000;
    public static final int FLAG_ACTIVITY_CLEAR_TASK = 0x00008000;
    public static final int FLAG_ACTIVITY_CLEAR_TOP = 0x04000000;
    public static final int FLAG_ACTIVITY_NEW_DOCUMENT = 0x00080000;
    public static final int FLAG_ACTIVITY_NEW_TASK = 0x10000000;
    public static final int FLAG_ACTIVITY_SINGLE_TOP = 0x20000000;
    public static final int FLAG_ACTIVITY_NO_HISTORY = 0x40000000;
    public static final int FLAG_ACTIVITY_REORDER_TO_FRONT = 0x00020000;

    private String action;
    private Uri data;
    private String type;
    private String pkg;
    private ComponentName component;
    private int flags;
    private ClipData clipData;
    private final Set<String> categories = new HashSet<>();
    private Bundle extras = new Bundle();

    public Intent() {}

    public Intent(String action) {
        this.action = action;
    }

    public Intent(String action, Uri data) {
        this.action = action;
        this.data = data;
    }

    public Intent(Context context, Class<?> cls) {
        component = new ComponentName(context, cls);
    }

    public Intent(String action, Uri data, Context context, Class<?> cls) {
        this(context, cls);
        this.action = action;
        this.data = data;
    }

    public Intent(Intent other) {
        action = other.action;
        data = other.data;
        type = other.type;
        pkg = other.pkg;
        component = other.component;
        flags = other.flags;
        clipData = other.clipData;
        categories.addAll(other.categories);
        extras.putAll(other.extras);
    }

    @Override
    public Intent clone() {
        return new Intent(this);
    }

    public static Intent createChooser(Intent target, CharSequence title) {
        return new Intent(ACTION_CHOOSER).putExtra(EXTRA_INTENT, target);
    }

    public String getAction() {
        return action;
    }

    public Intent setAction(String action) {
        this.action = action;
        return this;
    }

    public Uri getData() {
        return data;
    }

    public String getDataString() {
        return data == null ? null : data.toString();
    }

    public Intent setData(Uri data) {
        this.data = data;
        return this;
    }

    public String getType() {
        return type;
    }

    public Intent setType(String type) {
        this.type = type;
        return this;
    }

    public Intent setDataAndTypeAndNormalize(Uri data, String type) {
        return setDataAndType(data, type);
    }

    public Intent setDataAndType(Uri data, String type) {
        this.data = data;
        this.type = type;
        return this;
    }

    public Intent setDataAndNormalize(Uri data) {
        return setData(data);
    }

    public String getScheme() {
        return data == null ? null : data.getScheme();
    }

    public String getPackage() {
        return pkg;
    }

    public Intent setPackage(String pkg) {
        this.pkg = pkg;
        return this;
    }

    public ComponentName getComponent() {
        return component;
    }

    public Intent setComponent(ComponentName component) {
        this.component = component;
        return this;
    }

    public Intent setClass(Context context, Class<?> cls) {
        return setComponent(new ComponentName(context, cls));
    }

    public Intent setClassName(String pkg, String cls) {
        return setComponent(new ComponentName(pkg, cls));
    }

    public Intent setClassName(Context context, String cls) {
        return setClassName(context.getPackageName(), cls);
    }

    public ComponentName resolveActivity(android.content.pm.PackageManager manager) {
        return component;
    }

    public int getFlags() {
        return flags;
    }

    public Intent setFlags(int flags) {
        this.flags = flags;
        return this;
    }

    public Intent addFlags(int flags) {
        this.flags |= flags;
        return this;
    }

    public ClipData getClipData() {
        return clipData;
    }

    public void setClipData(ClipData clip) {
        clipData = clip;
    }

    public Intent addCategory(String category) {
        categories.add(category);
        return this;
    }

    public Set<String> getCategories() {
        return categories;
    }

    public Bundle getExtras() {
        return extras.isEmpty() ? null : extras;
    }

    public boolean hasExtra(String name) {
        return extras.containsKey(name);
    }

    public Intent putExtras(Bundle bundle) {
        extras.putAll(bundle);
        return this;
    }

    public Intent putExtras(Intent other) {
        extras.putAll(other.extras);
        return this;
    }

    public void removeExtra(String name) {
        extras.remove(name);
    }

    private Intent put(String name, Object value) {
        extras.putObject(name, value);
        return this;
    }

    public Intent putExtra(String name, String value) { return put(name, value); }
    public Intent putExtra(String name, CharSequence value) { return put(name, value); }
    public Intent putExtra(String name, boolean value) { return put(name, value); }
    public Intent putExtra(String name, int value) { return put(name, value); }
    public Intent putExtra(String name, long value) { return put(name, value); }
    public Intent putExtra(String name, float value) { return put(name, value); }
    public Intent putExtra(String name, double value) { return put(name, value); }
    public Intent putExtra(String name, Bundle value) { return put(name, value); }
    public Intent putExtra(String name, Parcelable value) { return put(name, value); }
    public Intent putExtra(String name, Parcelable[] value) { return put(name, value); }
    public Intent putExtra(String name, Serializable value) { return put(name, value); }
    public Intent putExtra(String name, String[] value) { return put(name, value); }
    public Intent putExtra(String name, long[] value) { return put(name, value); }
    public Intent putExtra(String name, int[] value) { return put(name, value); }
    public Intent putExtra(String name, boolean[] value) { return put(name, value); }

    public String getStringExtra(String name) { return extras.getString(name); }
    public CharSequence getCharSequenceExtra(String name) { return extras.getCharSequence(name); }
    public boolean getBooleanExtra(String name, boolean fallback) { return extras.getBoolean(name, fallback); }
    public int getIntExtra(String name, int fallback) { return extras.getInt(name, fallback); }
    public long getLongExtra(String name, long fallback) { return extras.getLong(name, fallback); }
    public float getFloatExtra(String name, float fallback) { return extras.getFloat(name, fallback); }
    public double getDoubleExtra(String name, double fallback) { return extras.getDouble(name, fallback); }
    public String[] getStringArrayExtra(String name) { return extras.getStringArray(name); }
    public long[] getLongArrayExtra(String name) { return extras.getLongArray(name); }
    public Bundle getBundleExtra(String name) { return extras.getBundle(name); }
    public Serializable getSerializableExtra(String name) { return extras.getSerializable(name); }
    public <T extends Serializable> T getSerializableExtra(String name, Class<T> cls) {
        return cls.cast(extras.getSerializable(name));
    }
    public <T extends Parcelable> T getParcelableExtra(String name) { return extras.getParcelable(name); }
    public <T> T getParcelableExtra(String name, Class<T> cls) { return extras.getParcelable(name, cls); }
    public <T extends Parcelable> ArrayList<T> getParcelableArrayListExtra(String name) {
        return extras.getParcelableArrayList(name);
    }
}
