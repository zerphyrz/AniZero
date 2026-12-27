package android.os;

/** Nothing is sent to another process on a Mac, so there is nothing to write. */
public interface Parcelable {
    int PARCELABLE_WRITE_RETURN_VALUE = 1;
    int CONTENTS_FILE_DESCRIPTOR = 1;

    interface Creator<T> {
        T createFromParcel(Parcel source);

        T[] newArray(int size);
    }

    interface ClassLoaderCreator<T> extends Creator<T> {
        T createFromParcel(Parcel source, ClassLoader loader);
    }

    default int describeContents() {
        return 0;
    }

    default void writeToParcel(Parcel dest, int flags) {}
}
