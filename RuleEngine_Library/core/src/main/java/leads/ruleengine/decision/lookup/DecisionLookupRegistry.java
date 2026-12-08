package leads.ruleengine.decision.lookup;

import jakarta.annotation.PostConstruct;
import leads.ruleengine.decision.model.DecisionFlow;
import leads.ruleengine.decision.model.DecisionFlowLookup;
import leads.ruleengine.decision.model.DecisionFlowLookupParam;
import leads.ruleengine.decision.model.DecisionFlowProvided;
import leads.ruleengine.decision.repository.DecisionFlowLookupRepository;
import leads.ruleengine.decision.repository.DecisionFlowProvidedRepository;
import leads.ruleengine.decision.repository.DecisionFlowRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.ClassUtils;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The resolved, in-memory form of every {@code META_DECISION_FLOW_LOOKUP} row with its {@code META_DECISION_FLOW_LOOKUP_PARAM} rows
 * (methods the library calls) and every {@code META_DECISION_FLOW_PROVIDED} row (values the caller passes). Both key tables
 * share one key space per flow. All class loading, reflection and validation happens here, once, at startup and
 * on reload; a request only reads {@link #forFlow(Long)}.
 *
 * <p>A lookup method is found by its name and its exact parameter types in position order (so overloads are
 * told apart); each parameter becomes an {@link ArgumentPlan} - a DTO filled from the request, or one request
 * property's value.</p>
 *
 * <p>Must be built before the rule base: the DRL generator needs the Java type of every key
 * ({@link #typesFor(Long)}). Beans that need that order depend on this class by constructor.</p>
 *
 * <p>A row that cannot be resolved fails startup (a service running without one of its lookups would
 * evaluate rules on missing data). On {@link #reload()} through the admin API the old registry stays live
 * and the error is reported.</p>
 *
 * @author K M Farhat Snigdah
 */
@Component
public class DecisionLookupRegistry {

    private static final Logger log = LoggerFactory.getLogger(DecisionLookupRegistry.class);
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    private final DecisionFlowLookupRepository lookupRepository;
    private final DecisionFlowProvidedRepository providedRepository;
    private final DecisionFlowRepository flowRepository;
    private final ApplicationContext context;

    /** flow id -> its resolved entries. Swapped atomically. */
    private volatile Map<Long, FlowLookups> byFlow = Map.of();

    public DecisionLookupRegistry(DecisionFlowLookupRepository lookupRepository,
                          DecisionFlowProvidedRepository providedRepository,
                          DecisionFlowRepository flowRepository,
                          ApplicationContext context) {
        this.lookupRepository = lookupRepository;
        this.providedRepository = providedRepository;
        this.flowRepository = flowRepository;
        this.context = context;
    }

    @PostConstruct
    public void init() {
        Map<Long, FlowLookups> built = new HashMap<>();
        List<String> errors = buildAll(built);
        if (!errors.isEmpty()) {
            throw new IllegalStateException("META_DECISION_FLOW_LOOKUP / META_DECISION_FLOW_PROVIDED have " + errors.size()
                    + " invalid row(s); the rule engine cannot start:\n - " + String.join("\n - ", errors));
        }
        this.byFlow = Map.copyOf(built);
    }

    /** Rebuild from the database. On any invalid row the current registry stays live and an exception is thrown. */
    @Transactional(readOnly = true)
    public synchronized void reload() {
        Map<Long, FlowLookups> built = new HashMap<>();
        List<String> errors = buildAll(built);
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException("Lookup registry not reloaded:\n - " + String.join("\n - ", errors));
        }
        this.byFlow = Map.copyOf(built);
    }

    /** The resolved entries of a flow (empty when the flow has none). In memory, no I/O. */
    public FlowLookups forFlow(Long flowId) {
        return byFlow.getOrDefault(flowId, FlowLookups.EMPTY);
    }

    /** Every key of a flow to the Java type of its value - the DRL generator's cast types. */
    public Map<String, Class<?>> typesFor(Long flowId) {
        return forFlow(flowId).types();
    }

    /**
     * Resolve one candidate lookup row against the rows already stored for its flow (both tables), without
     * saving or swapping anything. Used by the admin API before a row is saved.
     *
     * @throws IllegalArgumentException with every problem found
     */
    public Resolution check(DecisionFlowLookup candidate) {
        Long flowId = candidate.getFlow().getId();
        List<DecisionFlowLookup> lookups = new ArrayList<>(lookupRepository.findByFlow_IdOrderByIdAsc(flowId));
        lookups.add(candidate);
        return checked(candidate.getFlow(), lookups, providedRepository.findByFlow_IdOrderByIdAsc(flowId), candidate);
    }

    /** Same as {@link #check(DecisionFlowLookup)} for a candidate provided row. */
    public Resolution check(DecisionFlowProvided candidate) {
        Long flowId = candidate.getFlow().getId();
        List<DecisionFlowProvided> provided = new ArrayList<>(providedRepository.findByFlow_IdOrderByIdAsc(flowId));
        provided.add(candidate);
        return checked(candidate.getFlow(), lookupRepository.findByFlow_IdOrderByIdAsc(flowId), provided, candidate);
    }

    private Resolution checked(DecisionFlow flow, List<DecisionFlowLookup> lookups, List<DecisionFlowProvided> provided,
                               Object candidate) {
        List<String> errors = new ArrayList<>();
        Map<Object, Resolution> resolved = resolveFlow(flow, lookups, provided, errors);
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException(String.join(" ", errors));
        }
        return resolved.get(candidate);
    }

    /** Resolution details of a stored lookup row, for the admin view (empty when not in the registry). */
    public Optional<Resolution> describe(DecisionFlowLookup row) {
        for (LookupEntry e : forFlow(row.getFlow().getId()).lookups()) {
            if (e.rowId().equals(row.getId())) {
                return Optional.of(Resolution.of(e));   // carries the entry's warnings
            }
        }
        return Optional.empty();
    }

    /** Resolution details of a stored provided row, for the admin view (empty when not in the registry). */
    public Optional<Resolution> describe(DecisionFlowProvided row) {
        ProvidedEntry p = forFlow(row.getFlow().getId()).provided().get(row.getTargetName());
        return p != null && p.rowId().equals(row.getId()) ? Optional.of(Resolution.of(p)) : Optional.empty();
    }

    // ---- building -------------------------------------------------------------------------

    private List<String> buildAll(Map<Long, FlowLookups> out) {
        List<String> errors = new ArrayList<>();
        Map<Long, List<DecisionFlowLookup>> lookupsByFlow = new LinkedHashMap<>();
        for (DecisionFlowLookup row : lookupRepository.findAll()) {
            lookupsByFlow.computeIfAbsent(row.getFlow().getId(), k -> new ArrayList<>()).add(row);
        }
        Map<Long, List<DecisionFlowProvided>> providedByFlow = new LinkedHashMap<>();
        for (DecisionFlowProvided row : providedRepository.findAll()) {
            providedByFlow.computeIfAbsent(row.getFlow().getId(), k -> new ArrayList<>()).add(row);
        }
        for (DecisionFlow flow : flowRepository.findAll()) {
            List<DecisionFlowLookup> lookupRows = new ArrayList<>(lookupsByFlow.getOrDefault(flow.getId(), List.of()));
            lookupRows.sort((a, b) -> Long.compare(a.getId(), b.getId()));
            List<DecisionFlowProvided> providedRows = new ArrayList<>(providedByFlow.getOrDefault(flow.getId(), List.of()));
            providedRows.sort((a, b) -> Long.compare(a.getId(), b.getId()));

            Map<Object, Resolution> resolved = resolveFlow(flow, lookupRows, providedRows, errors);
            List<LookupEntry> lookups = new ArrayList<>();
            List<ProvidedEntry> provided = new ArrayList<>();
            for (Resolution r : resolved.values()) {
                if (r.lookup() != null) {
                    lookups.add(r.lookup());
                } else {
                    provided.add(r.provided());
                }
                r.warnings().forEach(w -> log.warn("Lookup {} of flow {}: {}", r.rowId(), flow.getFlowCode(), w));
            }
            out.put(flow.getId(), FlowLookups.of(lookups, provided));
            if (!lookupRows.isEmpty() || !providedRows.isEmpty()) {
                log.info("Lookup registry {}: {} lookup(s) {}, {} provided {}", flow.getFlowCode(),
                        lookups.size(), lookups.stream().map(LookupEntry::root).toList(),
                        provided.size(), provided.stream().map(ProvidedEntry::root).toList());
            }
        }
        return errors;
    }

    /**
     * Resolve every row of one flow - lookups first, then provided values - including the flow-wide checks:
     * a TARGET_NAME is unique across both tables, and a method is registered once.
     *
     * @return row (DecisionFlowLookup or DecisionFlowProvided) -&gt; its resolution, for rows without errors
     */
    private Map<Object, Resolution> resolveFlow(DecisionFlow flow, List<DecisionFlowLookup> lookupRows,
                                                List<DecisionFlowProvided> providedRows, List<String> errors) {
        Map<Object, Resolution> out = new LinkedHashMap<>();
        Set<String> keys = new HashSet<>();
        Set<String> methods = new HashSet<>();
        Class<?> requestClass = loadRequestClass(flow, errors);

        for (DecisionFlowLookup row : lookupRows) {
            String label = "Lookup " + (row.getId() == null ? "(new)" : row.getId()) + " of " + flow.getFlowCode();
            try {
                Resolution r = resolveLookup(flow, row, requestClass);
                claimKey(keys, r.root(), flow);
                Method m = r.lookup().method();
                if (!methods.add(r.lookup().serviceClass().getName() + "#" + m.getName()
                        + Arrays.toString(m.getParameterTypes()))) {
                    throw new IllegalArgumentException(r.lookup().serviceClass().getSimpleName() + "."
                            + signature(m.getName(), m.getParameterTypes()) + " is already registered in "
                            + flow.getFlowCode() + ".");
                }
                out.put(row, r);
            } catch (IllegalArgumentException e) {
                errors.add(label + ": " + e.getMessage());
            }
        }
        for (DecisionFlowProvided row : providedRows) {
            String label = "Provided " + (row.getId() == null ? "(new)" : row.getId()) + " of " + flow.getFlowCode();
            try {
                Resolution r = resolveProvided(flow, row);
                claimKey(keys, r.root(), flow);
                out.put(row, r);
            } catch (IllegalArgumentException e) {
                errors.add(label + ": " + e.getMessage());
            }
        }
        return out;
    }

    /** One key space per flow across META_DECISION_FLOW_LOOKUP and META_DECISION_FLOW_PROVIDED. */
    private static void claimKey(Set<String> keys, String root, DecisionFlow flow) {
        if (!keys.add(root)) {
            throw new IllegalArgumentException("TARGET_NAME \"" + root + "\" is already used in " + flow.getFlowCode()
                    + " (META_DECISION_FLOW_LOOKUP and META_DECISION_FLOW_PROVIDED share one key space).");
        }
    }

    private Class<?> loadRequestClass(DecisionFlow flow, List<String> errors) {
        if (blank(flow.getRequestClass())) {
            return null;    // flow not callable yet: lookups are resolved without argument plans
        }
        try {
            return load(flow.getRequestClass());
        } catch (IllegalArgumentException e) {
            errors.add("Flow " + flow.getFlowCode() + ": REQUEST_CLASS " + e.getMessage());
            return null;
        }
    }

    private Resolution resolveProvided(DecisionFlow flow, DecisionFlowProvided row) {
        if (blank(row.getProvidedType())) {
            throw new IllegalArgumentException("PROVIDED_TYPE is mandatory.");
        }
        String root = checkTargetName(row.getTargetName());
        Class<?> type = load(row.getProvidedType());
        return Resolution.of(new ProvidedEntry(row.getId(), flow.getId(), root, type));
    }

    private Resolution resolveLookup(DecisionFlow flow, DecisionFlowLookup row, Class<?> requestClass) {
        if (blank(row.getServiceClass()) || blank(row.getMethodName())) {
            throw new IllegalArgumentException(
                    "A lookup row needs SERVICE_CLASS and METHOD_NAME (a value the caller passes belongs in META_DECISION_FLOW_PROVIDED).");
        }
        String root = checkTargetName(row.getTargetName());
        Class<?> serviceClass = load(row.getServiceClass());

        // 1. parameters: positions 1..n without gaps, each type loadable
        List<DecisionFlowLookupParam> params = orderedParams(row);
        Class<?>[] types = new Class<?>[params.size()];
        for (int i = 0; i < params.size(); i++) {
            DecisionFlowLookupParam p = params.get(i);
            if (blank(p.getParamType())) {
                throw new IllegalArgumentException("parameter " + (i + 1) + ": PARAM_TYPE is mandatory.");
            }
            types[i] = load(p.getParamType());
        }

        // 2. the exact method: name + parameter types in order
        Method method = findMethod(ClassUtils.getUserClass(serviceClass), row.getMethodName(), types);

        String[] beans = context.getBeanNamesForType(serviceClass, true, false);
        if (beans.length != 1) {
            throw new IllegalArgumentException("No unique Spring bean of type " + serviceClass.getSimpleName()
                    + " (found " + beans.length + ").");
        }

        // 3. how each argument is built from the request
        List<String> warnings = new ArrayList<>();
        List<ArgumentPlan> arguments = null;
        if (requestClass != null) {
            arguments = new ArrayList<>(params.size());
            for (int i = 0; i < params.size(); i++) {
                ArgumentPlan plan = ArgumentPlan.of(i + 1, requestClass, types[i], params.get(i).getSourceProperty());
                arguments.add(plan);
                warnings.addAll(plan.warnings());
            }
        } else if (params.isEmpty()) {
            arguments = List.of();   // a no-argument method needs nothing from the request
        } else {
            warnings.add("Flow " + flow.getFlowCode() + " has no REQUEST_CLASS; the argument plan is built when it is set.");
        }
        LookupEntry entry = new LookupEntry(row.getId(), flow.getId(), flow.getFlowCode(), root, serviceClass, method,
                arguments, warnings, context);
        return Resolution.of(entry);
    }

    /** The row's parameters by position, after checking that positions are exactly 1..n. */
    private static List<DecisionFlowLookupParam> orderedParams(DecisionFlowLookup row) {
        List<DecisionFlowLookupParam> params = row.getParams() == null ? List.of() : row.getParams();
        if (params.stream().anyMatch(p -> p.getPosition() == null)) {
            throw new IllegalArgumentException("every parameter needs a PARAM_POSITION.");
        }
        List<DecisionFlowLookupParam> sorted = params.stream()
                .sorted(Comparator.comparing(DecisionFlowLookupParam::getPosition))
                .toList();
        for (int i = 0; i < sorted.size(); i++) {
            if (sorted.get(i).getPosition() != i + 1) {
                throw new IllegalArgumentException("PARAM_POSITION must be 1.." + sorted.size()
                        + " without gaps or repeats (found " + sorted.stream().map(DecisionFlowLookupParam::getPosition)
                        .toList() + ").");
            }
        }
        return sorted;
    }

    private static Method findMethod(Class<?> type, String name, Class<?>[] parameterTypes) {
        List<Method> named = Arrays.stream(type.getMethods())
                .filter(m -> m.getName().equals(name))
                .filter(m -> !Modifier.isStatic(m.getModifiers()) && !m.isBridge())
                .toList();
        List<Method> matches = named.stream()
                .filter(m -> Arrays.equals(m.getParameterTypes(), parameterTypes))
                .toList();
        if (matches.isEmpty()) {
            String found = named.isEmpty() ? "" : " Found: " + named.stream()
                    .map(m -> signature(m.getName(), m.getParameterTypes()))
                    .sorted()
                    .collect(Collectors.joining(", ")) + ".";
            throw new IllegalArgumentException(type.getSimpleName() + " has no public method "
                    + signature(name, parameterTypes) + "." + found);
        }
        Method m = matches.get(0);
        if (m.getReturnType() == void.class) {
            throw new IllegalArgumentException(type.getSimpleName() + "." + name + " returns void; a lookup must return its data.");
        }
        if (m.getReturnType() == Optional.class) {
            throw new IllegalArgumentException(type.getSimpleName() + "." + name
                    + " returns Optional; return the value or null instead.");
        }
        return m;
    }

    /** {@code name(TypeA, TypeB)} with simple type names, for messages. */
    static String signature(String name, Class<?>[] parameterTypes) {
        return name + "(" + Arrays.stream(parameterTypes).map(ArgumentPlan::simpleName)
                .collect(Collectors.joining(", ")) + ")";
    }

    private static String checkTargetName(String name) {
        if (blank(name)) {
            throw new IllegalArgumentException("TARGET_NAME is mandatory.");
        }
        String t = name.trim();
        if (!IDENTIFIER.matcher(t).matches()) {
            throw new IllegalArgumentException("TARGET_NAME \"" + t + "\" is not a Java identifier.");
        }
        return t;
    }

    private Class<?> load(String fqn) {
        try {
            return ClassUtils.forName(fqn.trim(), context.getClassLoader());
        } catch (ClassNotFoundException | LinkageError e) {
            throw new IllegalArgumentException("class " + fqn + " not found.");
        }
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    /**
     * Result of resolving one row: exactly one of {@code lookup} / {@code provided} is set.
     */
    public record Resolution(LookupEntry lookup, ProvidedEntry provided, List<String> warnings) {

        static Resolution of(LookupEntry e) {
            return new Resolution(e, null, e.warnings());
        }

        static Resolution of(ProvidedEntry p) {
            return new Resolution(null, p, List.of());
        }

        public String root() {
            return lookup != null ? lookup.root() : provided.root();
        }

        public Long rowId() {
            return lookup != null ? lookup.rowId() : provided.rowId();
        }

        public Class<?> type() {
            return lookup != null ? lookup.returnType() : provided.type();
        }
    }
}
