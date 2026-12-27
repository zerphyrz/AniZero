package app.cash.quickjs;

public final class QuickJsException extends RuntimeException {
    public QuickJsException(String message) {
        super(message);
    }

    public QuickJsException(String message, String jsStackTrace) {
        super(message + "\n" + jsStackTrace);
    }
}
