package android.media;

/** Everything is decoded by the player, which knows best what this Mac can do. */
public final class MediaCodecList {
    public static final int REGULAR_CODECS = 0;
    public static final int ALL_CODECS = 1;

    public MediaCodecList(int kind) {}

    public final MediaCodecInfo[] getCodecInfos() {
        return new MediaCodecInfo[0];
    }

    public static int getCodecCount() {
        return 0;
    }
}
