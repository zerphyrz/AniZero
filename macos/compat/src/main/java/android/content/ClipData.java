package android.content;

import android.net.Uri;

public class ClipData {
    public static ClipData newUri(ContentResolver resolver, CharSequence label, Uri uri) {
        return new ClipData(new Item(uri));
    }

    public static class Item {
        private final CharSequence text;
        private final Uri uri;

        public Item(CharSequence text) {
            this(text, null);
        }

        public Item(Uri uri) {
            this(null, uri);
        }

        private Item(CharSequence text, Uri uri) {
            this.text = text;
            this.uri = uri;
        }

        public CharSequence getText() {
            return text;
        }

        public Uri getUri() {
            return uri;
        }
    }

    private final java.util.ArrayList<Item> items = new java.util.ArrayList<>();

    private ClipData(Item item) {
        items.add(item);
    }

    public static ClipData newPlainText(CharSequence label, CharSequence text) {
        return new ClipData(new Item(text));
    }

    public static ClipData newRawUri(CharSequence label, Uri uri) {
        return new ClipData(new Item(uri));
    }

    public void addItem(Item item) {
        items.add(item);
    }

    public int getItemCount() {
        return items.size();
    }

    public Item getItemAt(int index) {
        return items.get(index);
    }
}
