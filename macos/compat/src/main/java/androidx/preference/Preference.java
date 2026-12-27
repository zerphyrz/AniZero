package androidx.preference;

import android.content.Context;
import android.content.SharedPreferences;

/** One setting of an extension. Only the values are here, the app draws it. */
public class Preference {
    public interface OnPreferenceChangeListener {
        boolean onPreferenceChange(Preference preference, Object newValue);
    }

    public interface OnPreferenceClickListener {
        boolean onPreferenceClick(Preference preference);
    }

    public interface SummaryProvider<T extends Preference> {
        CharSequence provideSummary(T preference);
    }

    private final Context context;
    PreferenceManager manager;
    private String key;
    private CharSequence title;
    private CharSequence summary;
    private Object defaultValue;
    private boolean visible = true;
    private boolean enabled = true;
    private boolean persistent = true;
    private OnPreferenceChangeListener changeListener;
    private OnPreferenceClickListener clickListener;
    @SuppressWarnings("rawtypes")
    private SummaryProvider summaryProvider;

    /** Called when an extension changes something that is shown. */
    public Runnable onChanged;

    public Preference(Context context) {
        this.context = context;
    }

    protected void notifyChanged() {
        if (onChanged != null) onChanged.run();
    }

    public Context getContext() {
        return context;
    }

    public PreferenceManager getPreferenceManager() {
        return manager;
    }

    public SharedPreferences getSharedPreferences() {
        return manager != null && manager.getPreferenceDataStore() != null
            ? null
            : PreferenceManager.getDefaultSharedPreferences(context);
    }

    public PreferenceDataStore getPreferenceDataStore() {
        return manager == null ? null : manager.getPreferenceDataStore();
    }

    /** Called once the setting is part of a screen, to read its value. */
    protected void onAttached() {}

    public String getKey() {
        return key;
    }

    public void setKey(String key) {
        this.key = key;
    }

    public CharSequence getTitle() {
        return title;
    }

    public void setTitle(CharSequence title) {
        this.title = title;
        notifyChanged();
    }

    @SuppressWarnings("unchecked")
    public CharSequence getSummary() {
        return summaryProvider != null ? summaryProvider.provideSummary(this) : summary;
    }

    public void setSummary(CharSequence summary) {
        this.summary = summary;
        notifyChanged();
    }

    @SuppressWarnings("rawtypes")
    public final void setSummaryProvider(SummaryProvider provider) {
        summaryProvider = provider;
    }

    public Object getDefaultValue() {
        return defaultValue;
    }

    public void setDefaultValue(Object value) {
        defaultValue = value;
    }

    public final boolean isVisible() {
        return visible;
    }

    public final void setVisible(boolean visible) {
        this.visible = visible;
        notifyChanged();
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        notifyChanged();
    }

    public boolean isPersistent() {
        return persistent;
    }

    public void setPersistent(boolean persistent) {
        this.persistent = persistent;
    }

    public void setIconSpaceReserved(boolean reserved) {}

    public void setSingleLineTitle(boolean single) {}

    public void setSelectable(boolean selectable) {}

    public void setOrder(int order) {}

    public void setDependency(String key) {}

    public void setOnPreferenceChangeListener(OnPreferenceChangeListener listener) {
        changeListener = listener;
    }

    public OnPreferenceChangeListener getOnPreferenceChangeListener() {
        return changeListener;
    }

    public void setOnPreferenceClickListener(OnPreferenceClickListener listener) {
        clickListener = listener;
    }

    public OnPreferenceClickListener getOnPreferenceClickListener() {
        return clickListener;
    }

    public boolean callChangeListener(Object value) {
        return changeListener == null || changeListener.onPreferenceChange(this, value);
    }

    protected boolean canPersist() {
        return persistent && key != null && getPreferenceDataStore() != null;
    }
}
