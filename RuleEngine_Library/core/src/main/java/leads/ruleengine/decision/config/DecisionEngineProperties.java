package leads.ruleengine.decision.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Behaviour of the decision engine is chosen by YAML in each service, not by code.
 *
 * <p>Example ({@code application.yaml}):</p>
 * <pre>
 * decision-engine:
 *   enabled: true            # switch the decision engine on (default false: no DECISION_* tables needed)
 *   admin:
 *     enabled: true          # expose /admin/decision/** (default true)
 *   lookups:
 *     skip-unused: true      # run only the lookups whose key an active rule reads (default true)
 *   approval:
 *     enabled: true          # rule/group changes go through changeboard maker-checker (default false)
 *     app-id: 1              # used when the request has no X-App-Id header
 *     function-id: 101027    # changeboard / Centrino function the approval workflow is mapped to
 * </pre>
 *
 * <p>Which lookups build a flow's context is NOT configured here - it lives in the database
 * ({@code META_DECISION_FLOW_LOOKUP}, {@code META_DECISION_FLOW_PROVIDED}), alongside the rest of the routing.</p>
 *
 * @author K M Farhat Snigdah
 */
@ConfigurationProperties(prefix = "decision-engine")
public class DecisionEngineProperties {

    /**
     * Master switch (default false). Off, none of the decision engine's beans, entities or endpoints exist,
     * so a service without the DECISION_* tables starts exactly as before. Read by
     * {@code DecisionEngineAutoConfiguration}; kept here so it is bound and documented with the rest.
     */
    private boolean enabled = false;

    private final Admin admin = new Admin();
    private final Lookups lookups = new Lookups();

    private final Approval approval = new Approval();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public Admin getAdmin() {
        return admin;
    }

    public Lookups getLookups() {
        return lookups;
    }

    public Approval getApproval() {
        return approval;
    }

    /**
     * Controls the runtime admin API (rule save + flow CRUD). On by default; a service
     * can switch it off - or secure it separately - with {@code decision-engine.admin.enabled: false}.
     */
    public static class Admin {
        private boolean enabled = true;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }
    }

    /**
     * Context building (4.0.0). With {@code skip-unused} on (the default) a request runs only the lookup rows
     * whose key an active builder rule reads; off, every lookup row of the flow runs on every request.
     */
    public static class Lookups {
        private boolean skipUnused = true;

        public boolean isSkipUnused() {
            return skipUnused;
        }

        public void setSkipUnused(boolean skipUnused) {
            this.skipUnused = skipUnused;
        }
    }

    /**
     * Maker-checker approval for rule and group changes. Off by default: every admin write is
     * applied immediately, exactly as before. When on, rule create/update/delete/toggle and group
     * create/rename/delete/toggle are submitted to changeboard and only reach the rule tables
     * after final approval. Flows, group reorder and the field catalog are never gated.
     */
    public static class Approval {
        private boolean enabled = false;
        private Long appId;
        private Long functionId;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public Long getAppId() {
            return appId;
        }

        public void setAppId(Long appId) {
            this.appId = appId;
        }

        public Long getFunctionId() {
            return functionId;
        }

        public void setFunctionId(Long functionId) {
            this.functionId = functionId;
        }
    }
}
