package androidx.preference;

import android.content.Context;
import java.util.ArrayList;
import java.util.List;

public abstract class PreferenceGroup extends Preference {
    private final List<Preference> preferences = new ArrayList<>();

    public PreferenceGroup(Context context) {
        super(context);
    }

    public boolean addPreference(Preference preference) {
        preference.manager = manager;
        preferences.add(preference);
        preference.onAttached();
        notifyChanged();
        return true;
    }

    public boolean removePreference(Preference preference) {
        boolean removed = preferences.remove(preference);
        notifyChanged();
        return removed;
    }

    public void removeAll() {
        preferences.clear();
        notifyChanged();
    }

    public int getPreferenceCount() {
        return preferences.size();
    }

    public Preference getPreference(int index) {
        return preferences.get(index);
    }

    @SuppressWarnings("unchecked")
    public <T extends Preference> T findPreference(CharSequence key) {
        for (Preference preference : preferences) {
            if (key.equals(preference.getKey())) return (T) preference;
            if (preference instanceof PreferenceGroup) {
                Preference found = ((PreferenceGroup) preference).findPreference(key);
                if (found != null) return (T) found;
            }
        }
        return null;
    }
}
