package android.content;

import java.util.ArrayList;
import java.util.List;

public class IntentFilter {
    private final List<String> actions = new ArrayList<>();
    private final List<String> schemes = new ArrayList<>();

    public IntentFilter() {}

    public IntentFilter(String action) {
        addAction(action);
    }

    public final void addAction(String action) {
        actions.add(action);
    }

    public final boolean hasAction(String action) {
        return actions.contains(action);
    }

    public final void addCategory(String category) {}

    public final void addDataScheme(String scheme) {
        schemes.add(scheme);
    }

    public final boolean matches(Intent intent) {
        return hasAction(intent.getAction()) && (schemes.isEmpty() || schemes.contains(intent.getScheme()));
    }
}
