package android.media;

import java.util.function.IntConsumer;

/** The volume of the app itself, as the volume of the Mac has its own keys. */
public class AudioManager {
    public static final int STREAM_MUSIC = 3;
    private static final int MAX = 15;
    private static volatile int volume = MAX;

    /** Set by the player. */
    public static volatile IntConsumer onVolume = percent -> {};

    public int getStreamVolume(int stream) { return volume; }

    public int getStreamMaxVolume(int stream) { return MAX; }

    public void setStreamVolume(int stream, int index, int flags) {
        volume = Math.max(0, Math.min(MAX, index));
        onVolume.accept(getPercent());
    }

    public int getPercent() { return volume * 100 / MAX; }
}
