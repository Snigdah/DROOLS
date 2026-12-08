package leads.ruleengine.decision.controller;

import jakarta.validation.Valid;
import leads.ruleengine.decision.dto.LookupRequest;
import leads.ruleengine.decision.dto.LookupView;
import leads.ruleengine.decision.dto.ProvidedRequest;
import leads.ruleengine.decision.dto.ProvidedView;
import leads.ruleengine.decision.service.DecisionLookupAdminService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Runtime management of a flow's context sources.
 *
 * <p>META_DECISION_FLOW_LOOKUP - methods the library calls:</p>
 * <ul>
 *   <li>{@code GET    /admin/decision/flows/{flowCode}/lookups} - the flow's lookups and what each resolved to.</li>
 *   <li>{@code POST   /admin/decision/flows/{flowCode}/lookups} - add one (validated before it is saved).</li>
 *   <li>{@code DELETE /admin/decision/lookups/{id}} - delete one (409 while an active rule reads its key).</li>
 * </ul>
 * <p>META_DECISION_FLOW_PROVIDED - values the caller passes in {@code execute(request, provided)}:</p>
 * <ul>
 *   <li>{@code GET    /admin/decision/flows/{flowCode}/provided}</li>
 *   <li>{@code POST   /admin/decision/flows/{flowCode}/provided}</li>
 *   <li>{@code DELETE /admin/decision/provided/{id}} (409 while an active rule reads its key)</li>
 * </ul>
 *
 * <p>Exposed only when {@code decision-engine.admin.enabled} is true (the default). Not gated by approval.</p>
 *
 * @author K M Farhat Snigdah
 */
@RestController
@RequestMapping("/admin/decision")
@ConditionalOnProperty(prefix = "decision-engine.admin", name = "enabled", havingValue = "true", matchIfMissing = true)
public class DecisionLookupAdminController {

    private final DecisionLookupAdminService lookupAdminService;

    public DecisionLookupAdminController(DecisionLookupAdminService lookupAdminService) {
        this.lookupAdminService = lookupAdminService;
    }

    @GetMapping("/flows/{flowCode}/lookups")
    public List<LookupView> listLookups(@PathVariable String flowCode) {
        return lookupAdminService.listLookups(flowCode);
    }

    @PostMapping("/flows/{flowCode}/lookups")
    public LookupView addLookup(@PathVariable String flowCode, @Valid @RequestBody LookupRequest request) {
        return lookupAdminService.addLookup(flowCode, request);
    }

    @DeleteMapping("/lookups/{id}")
    public ResponseEntity<Void> deleteLookup(@PathVariable Long id) {
        lookupAdminService.deleteLookup(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/flows/{flowCode}/provided")
    public List<ProvidedView> listProvided(@PathVariable String flowCode) {
        return lookupAdminService.listProvided(flowCode);
    }

    @PostMapping("/flows/{flowCode}/provided")
    public ProvidedView addProvided(@PathVariable String flowCode, @Valid @RequestBody ProvidedRequest request) {
        return lookupAdminService.addProvided(flowCode, request);
    }

    @DeleteMapping("/provided/{id}")
    public ResponseEntity<Void> deleteProvided(@PathVariable Long id) {
        lookupAdminService.deleteProvided(id);
        return ResponseEntity.noContent().build();
    }
}
