package android.widget;

import android.content.Context;
import android.text.TextWatcher;
import android.view.View;

/** What extensions set on the text field of a setting; the field itself is drawn by the app. */
public class EditText extends View {
    private int inputType = 1;
    private CharSequence error;
    private CharSequence hint;
    private CharSequence text = "";
    private TextWatcher watcher;

    public EditText(Context context) {
        super(context);
    }

    public void setInputType(int type) {
        inputType = type;
    }

    public int getInputType() {
        return inputType;
    }

    public void setHint(CharSequence hint) {
        this.hint = hint;
    }

    public CharSequence getHint() {
        return hint;
    }

    public void setError(CharSequence error) {
        this.error = error;
    }

    public CharSequence getError() {
        return error;
    }

    public void addTextChangedListener(TextWatcher watcher) {
        this.watcher = watcher;
    }

    public TextWatcher getWatcher() {
        return watcher;
    }

    public void setText(CharSequence text) {
        this.text = text;
    }

    public CharSequence getValue() {
        return text;
    }

    public void setSelection(int index) {}

    public void setMaxLines(int lines) {}

    public void setSingleLine(boolean single) {}

    public int length() {
        return text.length();
    }

    public void selectAll() {}

    public View getRootView() {
        return this;
    }
}
