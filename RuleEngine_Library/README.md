# Rule Engine Starter (`com.leads:rule-engine`) — 4.2.0

A shared Spring Boot starter that gives any Microcube service a Drools rule engine with
**runtime rule authoring** (Visual Rule Builder JSON), **DB-driven flow routing** and, from 4.0.0,
a **context built by the library from the database**. A service no longer writes a context class
or a `buildContext()` method: it registers its lookup methods in `RULE_FLOW_LOOKUP` and calls

```java
RuleResult result = ruleEngine.execute(request);
```

> **Versions:** 4.0.0 dynamic context · 4.0.1 per-flow `#flow` guard, DRL regenerated on rule activation ·
> 4.1.0 provided values moved to their own table `RULE_FLOW_PROVIDED` ·
> 4.2.0 lookup methods take any number of parameters (`RULE_FLOW_LOOKUP_PARAM`): DTOs and single values.
>
> **4.x is a breaking release.** `execute(context, X.class)`, `requiredData(..)`, hand-written DRL
> rules and the context-class setters are gone. See [§9 Upgrading from 3.x](#9-upgrading-from-3x).

Business microservices run on **Oracle**. The library ships its own entities; each service points
them at its own schema.

---

## 1. Add the dependency

```xml
<dependency>
    <groupId>com.leads</groupId>
    <artifactId>rule-engine</artifactId>
    <version>4.2.0</version>
</dependency>
```

Publish to Nexus from this repo: `cd core && mvn clean deploy`.

> **Java 21 and Spring Boot 3.5.10.** Lookups run on virtual threads, so Java 21 is required.

## 2. Configure (service `application.yaml`)

```yaml
spring:
  datasource:
    url: jdbc:oracle:thin:@//db-host:1521/ORCLPDB1
    username: MYSVC
    password: ${DB_PASSWORD}
    driver-class-name: oracle.jdbc.OracleDriver
  jpa:
    hibernate:
      ddl-auto: none                  # DBA runs schema-oracle.sql

rule-engine:
  admin:
    enabled: true                     # expose the /admin/** API (default true)
  lookups:
    skip-unused: true                 # default true: skip lookups no active rule reads
```

The service supplies the Oracle JDBC driver (`ojdbc`).

## 3. Schema — seven tables

| Table | Holds |
|---|---|
| `RULE_FLOW` | One row per flow. `REQUEST_CLASS` (FQN of the request) is the routing key. `FACT_TYPE` is no longer read (nullable). |
| `RULE_GROUP` | A flow's ordered agenda groups. |
| `RULE_DEFINITION` | The rules (builder JSON + generated DRL). |
| `RULE_FIELD_CATALOG` | Fields rule authors can pick. The first segment of `DRL_PATH` is a `TARGET_NAME`. |
| `RULE_FLOW_LOOKUP` | **New (4.0).** One row per context key the library **looks up**: a method on a Spring bean. |
| `RULE_FLOW_LOOKUP_PARAM` | **New (4.2).** The parameters of each lookup method, in order (zero or more rows per lookup). |
| `RULE_FLOW_PROVIDED` | **New (4.1).** One row per context key the **caller passes** in `execute(request, Map)`: key + class, no method. |

- New install: run `core/src/main/resources/db/oracle/schema-oracle.sql`.
- Upgrade from 3.x: run `V4_0_0__rule_flow_lookup.sql`, `V4_1_0__rule_flow_provided.sql`, then
  `V4_2_0__rule_flow_lookup_param.sql` (same folder).
- Upgrade from 4.0.x: run `V4_1_0__rule_flow_provided.sql`, then `V4_2_0__rule_flow_lookup_param.sql`.
- Upgrade from 4.1.x: run `V4_2_0__rule_flow_lookup_param.sql` (every lookup's `PARAM_DTO` becomes one
  parameter row; behaviour is unchanged).
- `sample-data-oracle.sql` holds the design-document example (two flows, 11 lookup rows, 1 provided row, 3 rules).

### `RULE_FLOW_LOOKUP`, `RULE_FLOW_LOOKUP_PARAM` and `RULE_FLOW_PROVIDED`

| Table | Columns | Where the value comes from |
|---|---|---|
| `RULE_FLOW_LOOKUP` | `SERVICE_CLASS`, `METHOD_NAME`, `TARGET_NAME` | The library calls the Spring bean's method with arguments built from the request |
| `RULE_FLOW_LOOKUP_PARAM` | `LOOKUP_ID`, `PARAM_POSITION`, `PARAM_TYPE`, `SOURCE_PROPERTY` (nullable) | One row per method parameter, see below |
| `RULE_FLOW_PROVIDED` | `TARGET_NAME`, `PROVIDED_TYPE` | The caller passes it: `execute(request, Map.of(TARGET_NAME, value))` |

`RULE_FLOW_LOOKUP_PARAM` rows of one lookup have positions `1..n` in declaration order, and their `PARAM_TYPE`s
are the method's exact parameter types (so overloads are told apart). Each argument is built in one of two ways:

| `SOURCE_PROPERTY` | Mode | The library passes |
|---|---|---|
| `NULL` | DTO | a new `PARAM_TYPE` with every same-named request property copied (as in 4.0/4.1) |
| e.g. `employeeId` | value | `request.getEmployeeId()`, as it is — its type must be assignable to `PARAM_TYPE` (no conversion) |

Simple types (`int`, `Integer`, `String`, `BigDecimal`, dates, enums …) must use value mode. A lookup with no
parameter rows calls a no-argument method. `RULE_FIELD_CATALOG` is not affected.

`TARGET_NAME` is the key in the context map and the first segment of the catalog paths that read it
(`userLimit.limit` → `userLimit`). It is unique per flow **across both tables**: a key is either looked up or
provided, never both (each table has its own unique key; the library checks across them).

```sql
-- getStudent(GetStudent getStudent, Integer userId, GetProfile getProfile, String shift)
INSERT INTO RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME)
VALUES (21, 7, 'com.leads.admission.lookup.StudentLookupService', 'getStudent', 'student');

INSERT INTO RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES
    (RULE_FLOW_LOOKUP_PARAM_SEQ.NEXTVAL, 21, 1, 'com.leads.admission.lookup.dto.GetStudent', NULL);
INSERT INTO RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES
    (RULE_FLOW_LOOKUP_PARAM_SEQ.NEXTVAL, 21, 2, 'java.lang.Integer', 'employeeId');
INSERT INTO RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES
    (RULE_FLOW_LOOKUP_PARAM_SEQ.NEXTVAL, 21, 3, 'com.leads.admission.lookup.dto.GetProfile', NULL);
INSERT INTO RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES
    (RULE_FLOW_LOOKUP_PARAM_SEQ.NEXTVAL, 21, 4, 'java.lang.String', 'shift');

INSERT INTO RULE_FLOW_PROVIDED (ID, FLOW_ID, TARGET_NAME, PROVIDED_TYPE)
VALUES (RULE_FLOW_PROVIDED_SEQ.NEXTVAL, 1, 'fxQuote', 'com.leads.transfer.pricing.FxQuote');
```

## 4. What a service writes

- the **request DTO** (e.g. `TransactionRequest`)
- **lookup methods** on Spring beans — any parameters (DTOs and/or single values, or none), a non-void
  return value:

```java
@Service
public class LimitLookupService {
    private final UserLimitRepository repository;

    public LimitLookupService(UserLimitRepository repository) {
        this.repository = repository;
    }

    // GetUserLimit is filled from the request by property name (userId -> userId)
    public UserLimit userLimit(GetUserLimit dto) {
        return repository.findByUserId(dto.getUserId());
    }
}
```

- several parameters, mixing DTOs and single values (rows shown in §3):

```java
public Student getStudent(GetStudent getStudent,   // 1: DTO, filled by property name
                          Integer userId,          // 2: request.getEmployeeId()
                          GetProfile getProfile,   // 3: DTO, filled by property name
                          String shift) {          // 4: request.getShift()
    ...
}

public FeePlan fee(String shift, BigDecimal amount) { ... }   // single values only
public RateCard currentRates() { ... }                        // no parameter rows
```

- request data the rules read directly is a normal lookup that returns its DTO:

```java
public Transaction transaction(Transaction dto) { return dto; }
```

- a **seed script** with the service's `RULE_FLOW`, `RULE_GROUP`, `RULE_FLOW_LOOKUP`, `RULE_FLOW_PROVIDED` and
  `RULE_FIELD_CATALOG` rows
- the **rules**, authored at runtime in the Rule Builder UI

### Lookup method contract

- public, non-static, its parameter types exactly the `PARAM_TYPE`s in position order, not `void`, not `Optional`
- positions `1..n` without gaps; the same method (name + parameter types) at most once per flow
- exactly one Spring bean of `SERVICE_CLASS`; it is called through its proxy, so `@Transactional`,
  `@Cacheable` etc. apply
- DTO mode: the type needs a public no-arg constructor; same-named request properties must have compatible
  types (checked at startup). Properties missing from the request stay `null` and are reported as warnings.
- value mode: `SOURCE_PROPERTY` is one top-level request property (no dots); its type must be assignable to
  `PARAM_TYPE` (primitive/wrapper pairs are fine, no widening or conversion). A primitive parameter (`int`) is
  warned about at startup: a `null` request value fails the request with `IllegalArgumentException` — prefer
  `Integer`.
- returning `null` is allowed: rules reading that key simply do not match
- **only register read-only methods** — every request of the flow calls them

## 5. Calling the engine

```java
@Service
public class TransactionRuleService {
    private final RuleExecutionService ruleEngine;

    public TransactionRuleService(RuleExecutionService ruleEngine) {
        this.ruleEngine = ruleEngine;
    }

    public TransactionResponse validate(TransactionRequest request) {
        RuleResult result = ruleEngine.execute(request);
        return new TransactionResponse(result.isValid(), result.isPermissionDenied(), result.getMessage());
    }
}
```

With provided values (each key must have a `RULE_FLOW_PROVIDED` row with a matching `PROVIDED_TYPE`):

```java
FxQuote quote = pricingService.quote(request);
RuleResult result = ruleEngine.execute(request, Map.of("fxQuote", quote));
```

What `execute` does:

1. finds the flow by `request.getClass().getName()` (`FlowNotConfiguredException` if none)
2. checks provided values: undeclared key, a key that belongs to a lookup row, or a wrong type →
   `IllegalArgumentException`; a `null` value is allowed
3. picks the lookups the active rules read (all of them when `skip-unused: false`)
4. runs them **in parallel on virtual threads**, with the caller's `SecurityContext`, MDC and request
   attributes; the first failure cancels the rest and is rethrown as-is (checked exceptions are wrapped
   in `LookupFailedException`)
5. inserts the context map, fires the flow's groups in order and returns the `RuleResult`

## 6. Startup and save-time checks

At startup the library loads every `RULE_FLOW_LOOKUP` row (with its `RULE_FLOW_LOOKUP_PARAM` rows) and every
`RULE_FLOW_PROVIDED` row, resolves classes, exact method signatures, beans and argument plans, and
**refuses to start** with one message listing every invalid row. It then regenerates the DRL of every
builder rule; an **active** rule that reads a key with no lookup row, or a property that does not
exist on the key's type, also stops startup (inactive ones are only logged).

When a rule is saved or previewed, the same path check runs, so a misspelt field fails at save time.

## 7. Admin API (`rule-engine.admin.enabled`)

```bash
# flows and groups
curl -X POST localhost:8080/admin/flows -H 'Content-Type: application/json' \
  -d '{"flowCode":"TRANSFER_TRANSACTION","requestClass":"com.leads.transfer.dto.TransactionRequest","label":"Transfer","groups":["TRANSFER","COMPLIANCE"]}'

# lookups (RULE_FLOW_LOOKUP)
curl localhost:8080/admin/flows/TRANSFER_TRANSACTION/lookups
curl -X POST localhost:8080/admin/flows/TRANSFER_TRANSACTION/lookups -H 'Content-Type: application/json' \
  -d '{"serviceClass":"com.leads.transfer.lookup.LimitLookupService","methodName":"userLimit","targetName":"userLimit",
       "params":[{"paramType":"com.leads.transfer.lookup.dto.GetUserLimit"}]}'
# several parameters: list order = position; sourceProperty set = value mode, omitted = DTO mode
curl -X POST localhost:8080/admin/flows/ADMISSION/lookups -H 'Content-Type: application/json' \
  -d '{"serviceClass":"com.leads.admission.lookup.StudentLookupService","methodName":"getStudent","targetName":"student",
       "params":[{"paramType":"com.leads.admission.lookup.dto.GetStudent"},
                 {"paramType":"java.lang.Integer","sourceProperty":"employeeId"},
                 {"paramType":"com.leads.admission.lookup.dto.GetProfile"},
                 {"paramType":"java.lang.String","sourceProperty":"shift"}]}'
curl -X DELETE localhost:8080/admin/lookups/3      # 409 while an active rule reads the key

# provided values (RULE_FLOW_PROVIDED)
curl localhost:8080/admin/flows/TRANSFER_TRANSACTION/provided
curl -X POST localhost:8080/admin/flows/TRANSFER_TRANSACTION/provided -H 'Content-Type: application/json' \
  -d '{"targetName":"fxQuote","providedType":"com.leads.transfer.pricing.FxQuote"}'
curl -X DELETE localhost:8080/admin/provided/1     # 409 while an active rule reads the key

# catalog, rules, inspection
curl localhost:8080/admin/flows/TRANSFER_TRANSACTION/fields
curl -X POST localhost:8080/admin/rules/preview -H 'Content-Type: application/json' -d @rule.json
curl localhost:8080/admin/flows/TRANSFER_TRANSACTION/required-data
curl -X POST localhost:8080/admin/flows/reload     # lookups -> regenerate rules -> required data -> routing -> rule base
```

Lookup and provided changes are validated before they are saved, take effect immediately and are **not**
approval-gated (same as the field catalog). Rule changes keep the maker-checker flow.

## 8. Generated DRL

Builder rules match the context map and read each key through a typed cast, with a null guard per key:

```
rule "Block over-limit debit-restricted BDT transaction"
    agenda-group "TRANSFER"
    salience 10
    when
        $ctx : java.util.Map(
            this["#flow"] == "1",
            (this["transaction"] != null && ((com.leads.transfer.lookup.dto.Transaction) this["transaction"]).currency == "BDT")
         && (this["transaction"] != null && this["userLimit"] != null
             && ((com.leads.transfer.lookup.dto.Transaction) this["transaction"]).amount
              > ((com.leads.transfer.model.UserLimit) this["userLimit"]).limit))
    then
        result.block("Blocked: amount exceeds limit on a debit-restricted BDT account");
end
```

- `this["#flow"] == "<flow id>"`: every flow's rules match the same `java.util.Map` fact and two flows may
  have a group with the same code (e.g. COMPLIANCE), so each rule checks the flow id the engine puts in the
  map under the reserved key `#flow`. A rule never fires for another flow's request.
- Missing data (a `null` key) makes a condition false in both the main and the `otherwise` rule, as in 3.x.
- Switching a builder rule on regenerates its DRL first, so a rule that was off while lookups changed is
  checked against the current lookup rows.

## 9. Upgrading from 3.x

1. Run `V4_0_0__rule_flow_lookup.sql`, `V4_1_0__rule_flow_provided.sql`, then `V4_2_0__rule_flow_lookup_param.sql`.
2. Turn each `buildContext()` lookup into a lookup method and a `RULE_FLOW_LOOKUP` row (values you already
   hold become `RULE_FLOW_PROVIDED` rows); make the
   `TARGET_NAME`s equal the roots your catalog paths already use (`transaction`, `userLimit`, ...).
3. Replace `ruleEngine.execute(context, X.class)` with `ruleEngine.execute(request)` and delete the
   context class, `buildContext()` and any `requiredData()` / `needs()` code.
4. Remove `rule-engine.required-data.*` from YAML.
5. Hand-written DRL rules are not supported in 4.x: rebuild them in the Rule Builder or deactivate them.
6. Start the service: builder rules are regenerated in the new form automatically.

## 10. Tests and spikes

`mvn test` in `core/` runs, among others:

- `CopyPlanTest` — request → DTO copy rules
- `ArgumentPlanTest` — one argument: DTO mode, value mode, primitive/null, no conversion (4.2)
- `LookupParamRegistryTest` — methods with zero/one/many parameters, overloads, positions, invocation (4.2)
- `LookupRegistryTest` — both tables, one key space per flow, startup validation
- `MapContextDroolsTest` — compiles and fires generated map-form DRL with Drools (spikes S1/S2 of the
  design). `spikeDroolsTypeChecksBehindCast` prints whether Drools itself catches a misspelt property
  behind a cast; it never fails the build.

## Module layout

```
core/src/main/java/leads/ruleengine/core/
 ├─ config/      RuleEngineAutoConfiguration (incl. ruleEngineLookupExecutor), RuleEngineProperties
 ├─ lookup/      LookupRegistry, ContextBuilder, ArgumentPlan, CopyPlan, LookupEntry, ProvidedEntry,
 │               ProvidedValidator, FlowLookups, LookupFailedException
 ├─ service/     RuleExecutionService, RuleBaseProvider, DecisionFlowResolver, RuleDrlGenerator,
 │               BuilderDrlUpgrader, RequiredDataResolver, FieldUsageAnalyzer,
 │               RuleAdminService, FlowAdminService, LookupAdminService
 ├─ controller/  RuleAdminController, FlowAdminController, LookupAdminController
 ├─ approval/    maker-checker submission for rule changes
 ├─ model/       RuleFlow, RuleGroup, RuleDefinition, RuleFieldCatalog, RuleFlowLookup, RuleFlowProvided
 ├─ repository/  one Spring Data repository per table
 ├─ context/     RuleResult (+ GlobalContext classes, unused by builder rules)
 ├─ dto/         request / view records
 └─ exception/   RuleCompilationException, FlowNotConfiguredException, LookupInUseException, ...
```
