package android.widget;

import android.content.Context;
import android.text.TextWatcher;
import android.text.method.TransformationMethod;
import android.view.View;

public class TextView extends View {
    private CharSequence text = "";
    private CharSequence hint;
    private CharSequence error;
    private int inputType = 1;
    private int textColor = 0xff000000;
    private TextWatcher watcher;
    private TransformationMethod transformation;

    public TextView(Context context) {
        super(context);
    }

    public CharSequence getText() {
        return text;
    }

    public final void setText(CharSequence text) {
        this.text = text == null ? "" : text;
    }

    public int length() {
        return text.length();
    }

    public CharSequence getHint() {
        return hint;
    }

    public final void setHint(CharSequence hint) {
        this.hint = hint;
    }

    public CharSequence getError() {
        return error;
    }

    public void setError(CharSequence error) {
        this.error = error;
    }

    public int getInputType() {
        return inputType;
    }

    public void setInputType(int type) {
        inputType = type;
    }

    public void setRawInputType(int type) {
        inputType = type;
    }

    public void addTextChangedListener(TextWatcher watcher) {
        this.watcher = watcher;
    }

    public void removeTextChangedListener(TextWatcher watcher) {
        if (this.watcher == watcher) this.watcher = null;
    }

    public TextWatcher getWatcher() {
        return watcher;
    }

    public final TransformationMethod getTransformationMethod() {
        return transformation;
    }

    public final void setTransformationMethod(TransformationMethod method) {
        transformation = method;
    }

    public void setTextColor(int color) {
        textColor = color;
    }

    public final int getCurrentTextColor() {
        return textColor;
    }

    public int getSelectionStart() {
        return text.length();
    }

    public int getSelectionEnd() {
        return text.length();
    }

    public void setTextSize(float size) {}

    public void setGravity(int gravity) {}

    public void setMaxLines(int lines) {}

    public void setMinLines(int lines) {}

    public void setLines(int lines) {}

    public void setSingleLine() {}

    public void setSingleLine(boolean single) {}

    public void setHorizontallyScrolling(boolean value) {}

    public void setImeOptions(int options) {}
}
