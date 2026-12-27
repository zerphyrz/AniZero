package androidx.preference;

import android.content.Context;

public class ListPreference extends DialogPreference {
    private CharSequence[] entries = new CharSequence[0];
    private CharSequence[] entryValues = new CharSequence[0];
    private String value;

    public ListPreference(Context context) {
        super(context);
    }

    @Override
    protected void onAttached() {
        String fallback = getDefaultValue() == null ? value : getDefaultValue().toString();
        value = canPersist() ? getPreferenceDataStore().getString(getKey(), fallback) : fallback;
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

    public String getValue() {
        return value;
    }

    public void setValue(String value) {
        this.value = value;
        if (canPersist()) getPreferenceDataStore().putString(getKey(), value);
        notifyChanged();
    }

    public void setValueIndex(int index) {
        setValue(entryValues[index].toString());
    }

    public int findIndexOfValue(String value) {
        for (int i = entryValues.length - 1; i >= 0; i--) {
            if (entryValues[i].toString().equals(value)) return i;
        }
        return -1;
    }

    public CharSequence getEntry() {
        int index = findIndexOfValue(value);
        return index >= 0 && index < entries.length ? entries[index] : null;
    }

    /** "%s" stands for the chosen entry. */
    @Override
    public CharSequence getSummary() {
        CharSequence summary = super.getSummary();
        if (summary == null || !summary.toString().contains("%s")) return summary;
        CharSequence entry = getEntry();
        return summary.toString().replace("%s", entry == null ? "" : entry);
    }
}
