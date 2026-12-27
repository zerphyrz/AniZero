package android.content;

import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;

public class ClipboardManager {
    public void setPrimaryClip(ClipData clip) {
        CharSequence text = clip.getItemAt(0).getText();
        if (text == null) return;
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text.toString()), null);
    }
}
