package android.webkit;

public class ConsoleMessage {
    public enum MessageLevel { TIP, LOG, WARNING, ERROR, DEBUG }

    private final String message;
    private final String source;
    private final int line;
    private final MessageLevel level;

    public ConsoleMessage(String message, String source, int line, MessageLevel level) {
        this.message = message;
        this.source = source;
        this.line = line;
        this.level = level;
    }

    public String message() {
        return message;
    }

    public String sourceId() {
        return source;
    }

    public int lineNumber() {
        return line;
    }

    public MessageLevel messageLevel() {
        return level;
    }
}
