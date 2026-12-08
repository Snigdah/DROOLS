package leads.ruleengine.decision.lookup;

import org.springframework.aop.support.AopUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.util.ClassUtils;

import java.lang.reflect.Method;
import java.util.List;

/**
 * One resolved lookup row: which method of which bean to call, how each argument is built from the request
 * ({@link ArgumentPlan}, one per {@code META_DECISION_FLOW_LOOKUP_PARAM} row, in position order), and under which key the
 * result goes. Immutable apart from the lazily resolved bean; built by {@link DecisionLookupRegistry}.
 *
 * <p>The bean instance is fetched on first use (and then cached), so building the registry never forces
 * the service's lookup beans to be created early.</p>
 *
 * @author K M Farhat Snigdah
 */
public final class LookupEntry {

    private final Long rowId;
    private final Long flowId;
    private final String flowCode;
    private final String root;
    private final Class<?> serviceClass;
    private final Method method;
    private final Class<?> returnType;
    private final List<ArgumentPlan> arguments;   // null when the flow has no REQUEST_CLASS and the method has parameters
    private final List<String> warnings;
    private final ApplicationContext context;

    private volatile Object bean;
    private volatile Method invocable;

    LookupEntry(Long rowId, Long flowId, String flowCode, String root, Class<?> serviceClass, Method method,
                List<ArgumentPlan> arguments, List<String> warnings, ApplicationContext context) {
        this.rowId = rowId;
        this.flowId = flowId;
        this.flowCode = flowCode;
        this.root = root;
        this.serviceClass = serviceClass;
        this.method = method;
        // boxed: the context map holds objects, so a method returning int is read as Integer in the DRL cast
        this.returnType = ClassUtils.resolvePrimitiveIfNecessary(method.getReturnType());
        this.arguments = arguments == null ? null : List.copyOf(arguments);
        this.warnings = List.copyOf(warnings);
        this.context = context;
    }

    /**
     * Build every argument from the request, in position order, and call the method through the Spring proxy,
     * so annotations such as {@code @Transactional(readOnly = true)} on the lookup method apply.
     */
    public Object invoke(Object request) throws ReflectiveOperationException {
        if (arguments == null) {
            throw new IllegalStateException("Lookup '" + root + "' of flow " + flowCode
                    + " has no argument plan: the flow has no REQUEST_CLASS.");
        }
        Object[] args = new Object[arguments.size()];
        for (int i = 0; i < args.length; i++) {
            args[i] = arguments.get(i).resolve(request, flowCode, root);
        }
        Object target = bean();
        return invocable.invoke(target, args);
    }

    private Object bean() {
        Object b = bean;
        if (b == null) {
            synchronized (this) {
                b = bean;
                if (b == null) {
                    b = context.getBean(serviceClass);
                    invocable = AopUtils.selectInvocableMethod(method, b.getClass());
                    bean = b;
                }
            }
        }
        return b;
    }

    public Long rowId() {
        return rowId;
    }

    public Long flowId() {
        return flowId;
    }

    public String flowCode() {
        return flowCode;
    }

    /** TARGET_NAME - the context-map key. */
    public String root() {
        return root;
    }

    public Class<?> serviceClass() {
        return serviceClass;
    }

    public Method method() {
        return method;
    }

    /** Type of the value under {@link #root()} (primitives boxed) - used by the DRL generator for the cast. */
    public Class<?> returnType() {
        return returnType;
    }

    /** One plan per method parameter, in position order; null when the flow has no REQUEST_CLASS yet. */
    public List<ArgumentPlan> arguments() {
        return arguments;
    }

    /** Non-fatal findings from resolving the row (shown in the admin view and logged at startup). */
    public List<String> warnings() {
        return warnings;
    }
}
