package android.app;

import android.content.Context;
import android.content.DialogInterface;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;

/** Extensions use one to keep a web page running that nobody has to see, so it isn't shown. */
public class Dialog implements DialogInterface {
    private final Context context;
    private final Window window = new Window();
    private OnDismissListener dismissListener;
    private OnCancelListener cancelListener;
    private boolean isShowing;

    public Dialog(Context context) {
        this.context = context;
    }

    public Dialog(Context context, int theme) {
        this(context);
    }

    protected Dialog(Context context, boolean cancelable, OnCancelListener listener) {
        this(context);
        cancelListener = listener;
    }

    public final Context getContext() {
        return context;
    }

    public Window getWindow() {
        return window;
    }

    public final boolean requestWindowFeature(int feature) {
        return false;
    }

    protected void onCreate(android.os.Bundle state) {}

    public void setContentView(View view) {}

    public void setContentView(View view, ViewGroup.LayoutParams params) {}

    public void setTitle(CharSequence title) {}

    public void setCancelable(boolean value) {}

    public void setCanceledOnTouchOutside(boolean value) {}

    public void setOnDismissListener(OnDismissListener listener) {
        dismissListener = listener;
    }

    public void setOnCancelListener(OnCancelListener listener) {
        cancelListener = listener;
    }

    public void show() {
        isShowing = true;
    }

    public void hide() {}

    public boolean isShowing() {
        return isShowing;
    }

    @Override
    public void cancel() {
        if (isShowing && cancelListener != null) cancelListener.onCancel(this);
        dismiss();
    }

    @Override
    public void dismiss() {
        if (!isShowing) return;
        isShowing = false;
        if (dismissListener != null) dismissListener.onDismiss(this);
    }
}
