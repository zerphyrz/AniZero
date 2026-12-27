package androidx.preference;

import android.content.Context;
import java.util.HashSet;
import java.util.Set;

public class MultiSelectListPreference extends DialogPreference {
    private CharSequence[] entries = new CharSequence[0];
    private CharSequence[] entryValues = new CharSequence[0];
    private Set<String> values = new HashSet<>();

    public MultiSelectListPreference(Context context) {
        super(context);
    }

    @Override
    @SuppressWarnings("unchecked")
    protected void onAttached() {
        Set<String> fallback = getDefaultValue() == null ? values : (Set<String>) getDefaultValue();
        values = canPersist() ? getPreferenceDataStore().getStringSet(getKey(), fallback) : fallback;
    }

    public CharSequence[] getEntries() {
        return entries;
    }

    public void setEntries(CharSequence[] entries) {
        this.entries = entries;
    }

    public CharSequence[] getEntryValues() {
        return entryValues;
    }

    public void setEntryValues(CharSequence[] values) {
        entryValues = values;
    }

    public Set<String> getValues() {
        return values;
    }

    public void setValues(Set<String> values) {
        this.values = new HashSet<>(values);
        if (canPersist()) getPreferenceDataStore().putStringSet(getKey(), this.values);
        notifyChanged();
    }

    public int findIndexOfValue(String value) {
        for (int i = entryValues.length - 1; i >= 0; i--) {
            if (entryValues[i].toString().equals(value)) return i;
        }
        return -1;
    }
}
