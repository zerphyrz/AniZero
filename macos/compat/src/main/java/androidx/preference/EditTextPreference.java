package androidx.preference;

import android.content.Context;
import android.widget.EditText;

public class EditTextPreference extends DialogPreference {
    public interface OnBindEditTextListener {
        void onBindEditText(EditText editText);
    }

    private String text;
    private OnBindEditTextListener bindListener;

    public EditTextPreference(Context context) {
        super(context);
    }

    @Override
    protected void onAttached() {
        String fallback = getDefaultValue() == null ? null : getDefaultValue().toString();
        text = canPersist() ? getPreferenceDataStore().getString(getKey(), fallback) : fallback;
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
        if (canPersist()) getPreferenceDataStore().putString(getKey(), text);
        notifyChanged();
    }

    public void setOnBindEditTextListener(OnBindEditTextListener listener) {
        bindListener = listener;
    }

    public OnBindEditTextListener getBindListener() {
        return bindListener;
    }

    public static final class SimpleSummaryProvider implements SummaryProvider<EditTextPreference> {
        private static final SimpleSummaryProvider INSTANCE = new SimpleSummaryProvider();

        public static SimpleSummaryProvider getInstance() {
            return INSTANCE;
        }

        @Override
        public CharSequence provideSummary(EditTextPreference preference) {
            return preference.getText();
        }
    }
}
