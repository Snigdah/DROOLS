package leads.ruleengine.decision.lookup;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Everything the registry knows about one flow's context entries.
 *
 * @param lookups  resolved lookup rows, in row-id order
 * @param provided resolved provided rows, by key
 * @param types    every key of the flow (lookup and provided) to the Java type of its value
 *
 * @author K M Farhat Snigdah
 */
public record FlowLookups(List<LookupEntry> lookups, Map<String, ProvidedEntry> provided, Map<String, Class<?>> types) {

    public static final FlowLookups EMPTY = new FlowLookups(List.of(), Map.of(), Map.of());

    public FlowLookups {
        lookups = List.copyOf(lookups);
        provided = Map.copyOf(provided);
        types = Map.copyOf(types);
    }

    static FlowLookups of(List<LookupEntry> lookups, List<ProvidedEntry> provided) {
        Map<String, ProvidedEntry> byKey = new LinkedHashMap<>();
        Map<String, Class<?>> types = new LinkedHashMap<>();
        for (LookupEntry e : lookups) {
            types.put(e.root(), e.returnType());
        }
        for (ProvidedEntry p : provided) {
            byKey.put(p.root(), p);
            types.put(p.root(), p.type());
        }
        return new FlowLookups(lookups, byKey, types);
    }

    /** True when {@code key} is the TARGET_NAME of a lookup row of this flow. */
    public boolean isLookupKey(String key) {
        return lookups.stream().anyMatch(e -> e.root().equals(key));
    }
}
