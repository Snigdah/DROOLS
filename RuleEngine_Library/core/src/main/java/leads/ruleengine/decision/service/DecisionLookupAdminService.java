package leads.ruleengine.decision.service;

import jakarta.transaction.Transactional;
import leads.ruleengine.decision.dto.LookupParamRequest;
import leads.ruleengine.decision.dto.LookupParamView;
import leads.ruleengine.decision.dto.LookupRequest;
import leads.ruleengine.decision.dto.LookupView;
import leads.ruleengine.decision.dto.ProvidedRequest;
import leads.ruleengine.decision.dto.ProvidedView;
import leads.ruleengine.decision.exception.FlowNotConfiguredException;
import leads.ruleengine.decision.exception.LookupInUseException;
import leads.ruleengine.decision.lookup.ArgumentPlan;
import leads.ruleengine.decision.lookup.DecisionLookupRegistry;
import leads.ruleengine.decision.model.DecisionDefinition;
import leads.ruleengine.decision.model.DecisionFlow;
import leads.ruleengine.decision.model.DecisionFlowLookup;
import leads.ruleengine.decision.model.DecisionFlowLookupParam;
import leads.ruleengine.decision.model.DecisionFlowProvided;
import leads.ruleengine.decision.repository.DecisionFlowLookupRepository;
import leads.ruleengine.decision.repository.DecisionFlowProvidedRepository;
import leads.ruleengine.decision.repository.DecisionFlowRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Manages a flow's context sources at runtime: META_DECISION_FLOW_LOOKUP (methods the library calls) and
 * META_DECISION_FLOW_PROVIDED (values the caller passes). The primary path for these rows is the service's seed script;
 * this API exists for development and corrections.
 *
 * <ul>
 *   <li><b>add</b> - the candidate (with its parameter rows) is resolved and validated against the flow's rows in
 *       BOTH key tables <i>before</i> it is saved (classes, exact method signature, bean, argument plans, one key
 *       space, unique method); then the registry and the required-data analysis reload.</li>
 *   <li><b>delete</b> - refused while an active builder rule of the flow reads the row's key.</li>
 * </ul>
 *
 * There is no update: change a row by deleting and adding it. Not gated by maker-checker approval, like the
 * field catalog.
 *
 * @author K M Farhat Snigdah
 */
@Service
public class DecisionLookupAdminService {

    private static final Logger log = LoggerFactory.getLogger(DecisionLookupAdminService.class);

    private final DecisionFlowLookupRepository lookupRepository;
    private final DecisionFlowProvidedRepository providedRepository;
    private final DecisionFlowRepository flowRepository;
    private final DecisionLookupRegistry lookupRegistry;
    private final DecisionRequiredDataResolver requiredDataResolver;

    public DecisionLookupAdminService(DecisionFlowLookupRepository lookupRepository,
                              DecisionFlowProvidedRepository providedRepository,
                              DecisionFlowRepository flowRepository,
                              DecisionLookupRegistry lookupRegistry,
                              DecisionRequiredDataResolver requiredDataResolver) {
        this.lookupRepository = lookupRepository;
        this.providedRepository = providedRepository;
        this.flowRepository = flowRepository;
        this.lookupRegistry = lookupRegistry;
        this.requiredDataResolver = requiredDataResolver;
    }

    // ---- META_DECISION_FLOW_LOOKUP ------------------------------------------------------------------

    public List<LookupView> listLookups(String flowCode) {
        DecisionFlow flow = requireFlow(flowCode);
        return lookupRepository.findByFlow_IdOrderByIdAsc(flow.getId()).stream()
                .map(row -> toView(row, lookupRegistry.describe(row)))
                .toList();
    }

    @Transactional
    public LookupView addLookup(String flowCode, LookupRequest req) {
        DecisionFlow flow = requireFlow(flowCode);
        DecisionFlowLookup row = new DecisionFlowLookup();
        row.setFlow(flow);
        row.setServiceClass(req.serviceClass().trim());
        row.setMethodName(req.methodName().trim());
        row.setTargetName(req.targetName().trim());
        List<LookupParamRequest> params = req.params() == null ? List.of() : req.params();
        for (int i = 0; i < params.size(); i++) {
            LookupParamRequest p = params.get(i);
            if (p == null || p.paramType() == null || p.paramType().isBlank()) {
                throw new IllegalArgumentException("params[" + i + "] (parameter " + (i + 1) + ") needs a paramType.");
            }
            String source = p.sourceProperty() == null || p.sourceProperty().isBlank() ? null : p.sourceProperty().trim();
            row.addParam(new DecisionFlowLookupParam(i + 1, p.paramType().trim(), source));   // list order = position
        }

        DecisionLookupRegistry.Resolution resolution = lookupRegistry.check(row);   // throws IAE -> 400, nothing saved
        DecisionFlowLookup saved = lookupRepository.save(row);
        reload();
        log.info("Lookup '{}' added to flow {}.", saved.getTargetName(), flowCode);
        return toView(saved, Optional.of(resolution));
    }

    @Transactional
    public void deleteLookup(Long id) {
        DecisionFlowLookup row = lookupRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("No lookup row with id " + id + "."));
        refuseWhileRead(row.getFlow().getId(), row.getTargetName());
        lookupRepository.delete(row);
        reload();
        log.info("Lookup row {} ('{}') deleted from flow {}.", id, row.getTargetName(), row.getFlow().getFlowCode());
    }

    // ---- META_DECISION_FLOW_PROVIDED ----------------------------------------------------------------

    public List<ProvidedView> listProvided(String flowCode) {
        DecisionFlow flow = requireFlow(flowCode);
        return providedRepository.findByFlow_IdOrderByIdAsc(flow.getId()).stream()
                .map(row -> toView(row, lookupRegistry.describe(row).isPresent()))
                .toList();
    }

    @Transactional
    public ProvidedView addProvided(String flowCode, ProvidedRequest req) {
        DecisionFlow flow = requireFlow(flowCode);
        DecisionFlowProvided row = new DecisionFlowProvided();
        row.setFlow(flow);
        row.setTargetName(req.targetName().trim());
        row.setProvidedType(req.providedType().trim());

        lookupRegistry.check(row);                                          // throws IAE -> 400, nothing saved
        DecisionFlowProvided saved = providedRepository.save(row);
        reload();
        log.info("Provided value '{}' ({}) added to flow {}.", saved.getTargetName(), saved.getProvidedType(), flowCode);
        return toView(saved, true);
    }

    @Transactional
    public void deleteProvided(Long id) {
        DecisionFlowProvided row = providedRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("No provided row with id " + id + "."));
        refuseWhileRead(row.getFlow().getId(), row.getTargetName());
        providedRepository.delete(row);
        reload();
        log.info("Provided row {} ('{}') deleted from flow {}.", id, row.getTargetName(), row.getFlow().getFlowCode());
    }

    // ---- shared ----------------------------------------------------------------------------

    /** 409 while an active builder rule of the flow reads this key. */
    private void refuseWhileRead(Long flowId, String targetName) {
        Optional<DecisionDefinition> user = requiredDataResolver.activeRuleReading(flowId, targetName);
        if (user.isPresent()) {
            throw new LookupInUseException("Root \"" + targetName + "\" is read by active rule "
                    + user.get().getId() + " (" + user.get().getRuleName() + "). Deactivate or change the rule first.");
        }
    }

    private void reload() {
        lookupRegistry.reload();
        requiredDataResolver.reload();
    }

    private DecisionFlow requireFlow(String flowCode) {
        return flowRepository.findByFlowCode(flowCode)
                .orElseThrow(() -> new FlowNotConfiguredException("No flow with code '" + flowCode + "'."));
    }

    private static LookupView toView(DecisionFlowLookup row, Optional<DecisionLookupRegistry.Resolution> resolution) {
        String valueType = resolution.map(r -> r.type().getName()).orElse(null);
        List<ArgumentPlan> plans = resolution
                .filter(r -> r.lookup() != null && r.lookup().arguments() != null)
                .map(r -> r.lookup().arguments())
                .orElse(List.of());
        List<LookupParamView> params = new ArrayList<>();
        Set<String> read = new LinkedHashSet<>();
        for (DecisionFlowLookupParam p : row.getParams()) {
            ArgumentPlan plan = p.getPosition() != null && p.getPosition() >= 1 && p.getPosition() <= plans.size()
                    ? plans.get(p.getPosition() - 1) : null;
            String mode = p.getSourceProperty() == null || p.getSourceProperty().isBlank()
                    ? ArgumentPlan.Mode.DTO.name() : ArgumentPlan.Mode.VALUE.name();
            List<String> props = plan == null ? List.of() : plan.readProperties();
            read.addAll(props);
            params.add(new LookupParamView(p.getPosition(), p.getParamType(), p.getSourceProperty(), mode, props));
        }
        List<String> warnings = resolution.map(DecisionLookupRegistry.Resolution::warnings).orElse(List.of());
        return new LookupView(row.getId(), row.getFlow().getFlowCode(), row.getServiceClass(), row.getMethodName(),
                row.getTargetName(), params, valueType, List.copyOf(read), warnings);
    }

    private static ProvidedView toView(DecisionFlowProvided row, boolean resolved) {
        return new ProvidedView(row.getId(), row.getFlow().getFlowCode(), row.getTargetName(), row.getProvidedType(),
                resolved);
    }
}
