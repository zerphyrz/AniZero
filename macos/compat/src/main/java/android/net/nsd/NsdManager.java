package android.net.nsd;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds other devices in the network, with the tool of macOS for its own Bonjour service. It only
 * waits for messages, so it costs nothing while nothing happens.
 */
public class NsdManager {
    public static final int PROTOCOL_DNS_SD = 1;
    private static final String TOOL = "/usr/bin/dns-sd";
    private static final int FAILURE_INTERNAL_ERROR = 0;

    // A line of its list: name, type of the entry, and the entry
    private static final Pattern PORT = Pattern.compile("^(\\S+)\\s+SRV\\s+\\d+\\s+\\d+\\s+(\\d+)\\s.*");
    private static final Pattern TEXT = Pattern.compile("^(\\S+)\\s+TXT\\s+(.*)");
    private static final Pattern ATTRIBUTE = Pattern.compile("\"(\\w+)=([^\"]*)\"");

    public interface DiscoveryListener {
        void onStartDiscoveryFailed(String type, int error);
        void onStopDiscoveryFailed(String type, int error);
        void onDiscoveryStarted(String type);
        void onDiscoveryStopped(String type);
        void onServiceFound(NsdServiceInfo service);
        void onServiceLost(NsdServiceInfo service);
    }

    public interface RegistrationListener {
        void onRegistrationFailed(NsdServiceInfo service, int error);
        void onUnregistrationFailed(NsdServiceInfo service, int error);
        void onServiceRegistered(NsdServiceInfo service);
        void onServiceUnregistered(NsdServiceInfo service);
    }

    public interface ResolveListener {
        void onResolveFailed(NsdServiceInfo service, int error);
        void onServiceResolved(NsdServiceInfo service);
    }

    private final Map<Object, Process> processes = new ConcurrentHashMap<>();

    public NsdManager() {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> processes.values().forEach(Process::destroy)));
    }

    private Process start(Object listener, List<String> command) throws IOException {
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        processes.put(listener, process);
        return process;
    }

    private void stop(Object listener) {
        Process process = processes.remove(listener);
        if (process != null) process.destroy();
    }

    public void registerService(NsdServiceInfo service, int protocol, RegistrationListener listener) {
        List<String> command = new ArrayList<>(
            List.of(TOOL, "-R", service.getServiceName(), service.getServiceType(), "local", "" + service.getPort())
        );
        service.getAttributes().forEach((key, value) -> command.add(key + "=" + new String(value, StandardCharsets.UTF_8)));
        try {
            Process process = start(listener, command);
            // Nobody reads what it writes
            read(process, line -> {});
            listener.onServiceRegistered(service);
        } catch (IOException e) {
            listener.onRegistrationFailed(service, FAILURE_INTERNAL_ERROR);
        }
    }

    public void unregisterService(RegistrationListener listener) {
        stop(listener);
    }

    /** What it finds has everything already. */
    public void discoverServices(String type, int protocol, DiscoveryListener listener) {
        Map<String, Integer> ports = new ConcurrentHashMap<>();
        try {
            Process process = start(listener, List.of(TOOL, "-Z", type, "local"));
            read(process, line -> {
                Matcher port = PORT.matcher(line);
                if (port.matches()) ports.put(port.group(1), Integer.parseInt(port.group(2)));
                Matcher text = TEXT.matcher(line);
                if (!text.matches() || !ports.containsKey(text.group(1))) return;
                NsdServiceInfo service = new NsdServiceInfo();
                service.setServiceName(text.group(1));
                service.setServiceType(type);
                service.setPort(ports.get(text.group(1)));
                Matcher attribute = ATTRIBUTE.matcher(text.group(2));
                while (attribute.find()) service.setAttribute(attribute.group(1), attribute.group(2).replace("\\", ""));
                listener.onServiceFound(service);
            });
            listener.onDiscoveryStarted(type);
        } catch (IOException e) {
            listener.onStartDiscoveryFailed(type, FAILURE_INTERNAL_ERROR);
        }
    }

    public void stopServiceDiscovery(DiscoveryListener listener) {
        stop(listener);
    }

    public void resolveService(NsdServiceInfo service, ResolveListener listener) {
        listener.onServiceResolved(service);
    }

    private static void read(Process process, java.util.function.Consumer<String> onLine) {
        Thread thread = new Thread(() -> {
            try (var reader = process.inputReader(StandardCharsets.UTF_8)) {
                reader.lines().forEach(onLine);
            } catch (java.io.UncheckedIOException | IOException e) {
                // It was stopped
            }
        }, "bonjour");
        thread.setDaemon(true);
        thread.start();
    }
}
