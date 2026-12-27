package android.webkit;

import java.io.InputStream;
import java.util.Map;

public class WebResourceResponse {
    private String mimeType;
    private String encoding;
    private int statusCode = 200;
    private String reason = "OK";
    private Map<String, String> headers;
    private InputStream data;

    public WebResourceResponse(String mimeType, String encoding, InputStream data) {
        this.mimeType = mimeType;
        this.encoding = encoding;
        this.data = data;
    }

    public WebResourceResponse(
        String mimeType, String encoding, int code, String reason, Map<String, String> headers, InputStream data) {
        this(mimeType, encoding, data);
        this.statusCode = code;
        this.reason = reason;
        this.headers = headers;
    }

    public String getMimeType() {
        return mimeType;
    }

    public String getEncoding() {
        return encoding;
    }

    public int getStatusCode() {
        return statusCode;
    }

    public String getReasonPhrase() {
        return reason;
    }

    public Map<String, String> getResponseHeaders() {
        return headers;
    }

    public InputStream getData() {
        return data;
    }
}
