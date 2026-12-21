package ic2.port.dynamite;

import java.util.LinkedHashMap;
import java.util.function.BiPredicate;

/** One dimension's positions for one remote. A new stick at an old position has a new token. */
public final class RemoteLinks {
    private final LinkedHashMap<Long, Long> entries = new LinkedHashMap<>();

    public RemoteLinks(long[] stored) {
        for (int i = 0; i + 1 < stored.length; i += 2)
            if (stored[i + 1] != 0) entries.put(stored[i], stored[i + 1]);
    }

    public void link(long position, long token) {
        if (token == 0) throw new IllegalArgumentException("Missing link token");
        entries.put(position, token);
    }

    public boolean unlink(long position, long token) { return entries.remove(position, token); }

    /** Keep unloaded and inaccessible entries. Clear stale entries in loaded chunks. */
    public void resolve(BiPredicate<Long, Long> handled) {
        entries.entrySet().removeIf(e -> handled.test(e.getKey(), e.getValue()));
    }

    public long[] save() {
        long[] result = new long[2 * entries.size()];
        int i = 0;
        for (var entry : entries.entrySet()) {
            result[i++] = entry.getKey();
            result[i++] = entry.getValue();
        }
        return result;
    }
}
