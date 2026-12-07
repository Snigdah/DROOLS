package leads.ruleengine.decision.lookup;

import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

import java.util.AbstractMap.SimpleImmutableEntry;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;

/**
 * Builds the per-request context map: provided values as they are, plus the result of every planned
 * lookup, run in parallel on the library's virtual-thread executor.
 *
 * <ul>
 *   <li><b>Fail fast:</b> the first lookup that throws completes the build; the others are cancelled
 *       (best effort - a call already running finishes on its own thread, its result is ignored).</li>
 *   <li><b>Unwrap:</b> the caller sees the exception the lookup method threw. Runtime exceptions are
 *       rethrown unchanged; checked ones are wrapped in {@link LookupFailedException}.</li>
 *   <li><b>Null:</b> a lookup that returns {@code null} is not a failure; its key maps to {@code null}.</li>
 *   <li><b>Thread context:</b> the caller's {@code SecurityContext}, MDC and request attributes are
 *       carried onto each lookup thread, so a lookup that forwards the caller's token still has it.</li>
 * </ul>
 *
 * @author K M Farhat Snigdah
 */
@Component
public class DecisionContextBuilder {

    private final ExecutorService executor;

    public DecisionContextBuilder(@Qualifier("decisionEngineLookupExecutor") ExecutorService executor) {
        this.executor = executor;
    }

    public Map<String, Object> build(Object request, List<LookupEntry> plan, Map<String, ?> provided) {
        Map<String, Object> context = new HashMap<>();
        provided.forEach((k, v) -> {
            if (v != null) {
                context.put(k, v);
            }
        });
        if (plan.isEmpty()) {
            return context;
        }

        CallerContext caller = CallerContext.capture();
        CompletableFuture<Void> firstFailure = new CompletableFuture<>();
        List<CompletableFuture<SimpleImmutableEntry<String, Object>>> tasks = new ArrayList<>(plan.size());
        for (LookupEntry entry : plan) {
            CompletableFuture<SimpleImmutableEntry<String, Object>> task =
                    CompletableFuture.supplyAsync(() -> caller.run(() -> call(entry, request)), executor);
            task.whenComplete((r, ex) -> {
                if (ex != null) {
                    firstFailure.completeExceptionally(ex);
                }
            });
            tasks.add(task);
        }

        CompletableFuture<Void> all = CompletableFuture.allOf(tasks.toArray(new CompletableFuture<?>[0]));
        try {
            CompletableFuture.anyOf(all, firstFailure).join();
        } catch (CompletionException | CancellationException ex) {
            tasks.forEach(t -> t.cancel(true));
            throw rethrow(ex, plan);
        }

        for (CompletableFuture<SimpleImmutableEntry<String, Object>> task : tasks) {
            SimpleImmutableEntry<String, Object> e = task.join();
            context.put(e.getKey(), e.getValue());   // HashMap: null values allowed
        }
        return context;
    }

    private static SimpleImmutableEntry<String, Object> call(LookupEntry entry, Object request) {
        try {
            return new SimpleImmutableEntry<>(entry.root(), entry.invoke(request));
        } catch (ReflectiveOperationException e) {
            Throwable cause = CopyPlan.cause(e);
            if (cause instanceof RuntimeException re) {
                throw re;
            }
            if (cause instanceof Error err) {
                throw err;
            }
            throw new LookupFailedException(entry.flowCode(), entry.root(), cause);
        }
    }

    private static RuntimeException rethrow(Throwable ex, List<LookupEntry> plan) {
        Throwable t = ex;
        while ((t instanceof CompletionException || t instanceof ExecutionException) && t.getCause() != null) {
            t = t.getCause();
        }
        if (t instanceof RuntimeException re) {
            return re;
        }
        if (t instanceof Error err) {
            throw err;
        }
        LookupEntry any = plan.get(0);
        return new LookupFailedException(any.flowCode(), "?", t);
    }

    /** Thread-bound state of the calling thread, restored on the lookup thread for the duration of one call. */
    private record CallerContext(SecurityContext security, Map<String, String> mdc, RequestAttributes request) {

        static CallerContext capture() {
            return new CallerContext(SecurityContextHolder.getContext(), MDC.getCopyOfContextMap(),
                    RequestContextHolder.getRequestAttributes());
        }

        <T> T run(java.util.function.Supplier<T> body) {
            SecurityContext previousSecurity = SecurityContextHolder.getContext();
            Map<String, String> previousMdc = MDC.getCopyOfContextMap();
            RequestAttributes previousRequest = RequestContextHolder.getRequestAttributes();
            try {
                SecurityContextHolder.setContext(security);
                if (mdc != null) {
                    MDC.setContextMap(mdc);
                } else {
                    MDC.clear();
                }
                RequestContextHolder.setRequestAttributes(request);
                return body.get();
            } finally {
                SecurityContextHolder.setContext(previousSecurity);
                if (previousMdc != null) {
                    MDC.setContextMap(previousMdc);
                } else {
                    MDC.clear();
                }
                RequestContextHolder.setRequestAttributes(previousRequest);
            }
        }
    }
}
