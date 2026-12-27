package android.widget;

import android.content.Context;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.view.View;

/** What extensions set on the text field of a setting; the field itself is drawn by the app. */
public class EditText extends TextView {
    private final Dialog dialog;

    public EditText(Context context) {
        super(context);
        dialog = new Dialog(context);
    }

    @Override
    public Editable getText() {
        return new SpannableStringBuilder(super.getText());
    }

    public void setSelection(int index) {}

    public void setSelection(int start, int stop) {}

    public void selectAll() {}

    @Override
    public View getRootView() {
        return dialog;
    }

    /** Whether the text can be saved: extensions turn off the button when it isn't right. */
    public boolean isAccepted() {
        return dialog.confirm.isEnabled();
    }

    private static class Dialog extends View {
        /** android.R.id.button1 */
        private static final int CONFIRM = 0x01020019;
        private final Button confirm;

        Dialog(Context context) {
            super(context);
            confirm = new Button(context);
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T extends View> T findViewById(int id) {
            return id == CONFIRM ? (T) confirm : null;
        }
    }
}
