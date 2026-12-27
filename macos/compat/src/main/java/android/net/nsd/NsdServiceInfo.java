package android.net.nsd;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

public class NsdServiceInfo {
    private final Map<String, byte[]> attributes = new LinkedHashMap<>();
    private String name = "";
    private String type = "";
    private int port;

    public String getServiceName() { return name; }
    public void setServiceName(String name) { this.name = name; }
    public String getServiceType() { return type; }
    public void setServiceType(String type) { this.type = type; }
    public int getPort() { return port; }
    public void setPort(int port) { this.port = port; }

    /** The devices tell their address in an attribute. */
    public InetAddress getHost() { return null; }

    public Map<String, byte[]> getAttributes() { return attributes; }
    public void setAttribute(String key, String value) {
        attributes.put(key, value.getBytes(StandardCharsets.UTF_8));
    }
}
