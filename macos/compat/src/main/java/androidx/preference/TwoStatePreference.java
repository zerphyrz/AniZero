package androidx.preference;

import android.content.Context;

public abstract class TwoStatePreference extends Preference {
    private boolean checked;
    private CharSequence summaryOn;
    private CharSequence summaryOff;

    public TwoStatePreference(Context context) {
        super(context);
    }

    @Override
    protected void onAttached() {
        boolean fallback = getDefaultValue() == null ? checked : (Boolean) getDefaultValue();
        checked = canPersist() ? getPreferenceDataStore().getBoolean(getKey(), fallback) : fallback;
    }

    public boolean isChecked() {
        return checked;
    }

    public void setChecked(boolean checked) {
        this.checked = checked;
        if (canPersist()) getPreferenceDataStore().putBoolean(getKey(), checked);
        notifyChanged();
    }

    public CharSequence getSummaryOn() {
        return summaryOn;
    }

    public void setSummaryOn(CharSequence summary) {
        summaryOn = summary;
    }

    public CharSequence getSummaryOff() {
        return summaryOff;
    }

    public void setSummaryOff(CharSequence summary) {
        summaryOff = summary;
    }

    @Override
    public CharSequence getSummary() {
        CharSequence summary = checked ? summaryOn : summaryOff;
        return summary != null ? summary : super.getSummary();
    }
}
