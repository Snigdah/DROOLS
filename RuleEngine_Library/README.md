# Rule Engine Starter (`com.leads:rule-engine`) — 4.5.3

A shared Spring Boot starter that gives any Microcube service a Drools rule engine with
**runtime rule authoring** (Visual Rule Builder JSON), **DB-driven flow routing** and, from 4.0.0,
a **context built by the library from the database**. A service no longer writes a context class
or a `buildContext()` method: it registers its lookup methods in `RULE_FLOW_LOOKUP` and calls

```java
RuleResult result = ruleEngine.execute(request);
```

> **Versions:** 4.0.0 dynamic context · 4.0.1 per-flow `#flow` guard, DRL regenerated on rule activation ·
> 4.1.0 provided values moved to their own table `RULE_FLOW_PROVIDED` ·
> 4.2.0 lookup methods take any number of parameters (`RULE_FLOW_LOOKUP_PARAM`): DTOs and single values ·
> 4.3.0 a second, independent engine `decisionEngine.execute(request)` on its own `DECISION_*` tables
> (off by default, see [§11 Decision engine](#11-decision-engine)) ·
> 4.4.0 master switch `rule-engine.enabled` (default **true**), the twin of `decision-engine.enabled`
> (default false): a service can run either engine, or both ·
> 4.4.1 decision engine only: new table `DECISION_FLOW_RESULT` (a flow's result keys and their data types),
> listed by `GET /admin/decision/flows/{flowCode}/results` ·
> 4.5.0 **decision engine only, breaking:** decision rules return values - `decisionEngine.execute(..)` returns
> `Map<String, Object>` (one entry per `DECISION_FLOW_RESULT` key), `DecisionResult` and block/allow are gone
> (see [§11.2](#112-return-based-decision-rules-450)). The rule engine is unchanged ·
> 4.5.1 decision engine only: a STRING result key also takes a number (a calculation, a numeric field or literal) or
> true/false - written as plain text (`150000.00` → `"150000"`, `7.5` → `"7.5"`, `true` → `"true"`) ·
> 4.5.2 decision engine only: a result key may have **several rules, but only one active** (older versions,
> alternatives); `RESULT_ID` is no longer unique - run the POC's `D05_decision_rule_result.sql` once (drops
> `UK_DEC_DEFINITION_RESULT`, adds `IX_DEC_DEFINITION_RESULT`) ·
> 4.5.3 decision engine only: helper `DecisionResults.fill(out, target)` / `DecisionResults.to(out, Type.class)` copies
> the result map into your own object by property name (see [§11](#11-decision-engine)). No schema change, no other change.
>
> **4.x is a breaking release.** `execute(context, X.class)`, `requiredData(..)`, hand-written DRL
> rules and the context-class setters are gone. See [§9 Upgrading from 3.x](#9-upgrading-from-3x).

Business microservices run on **Oracle**. The library ships its own entities; each service points
them at its own schema.

The library holds **two independent engines**:

| | Rule engine | Decision engine |
|---|---|---|
| Answers | Is this request allowed? | What are the values? (tier, limit, fee, yes/no) |
| Call → result | `ruleEngine.execute(request)` → `RuleResult` | `decisionEngine.execute(request)` → `Map<String, Object>` |
| Switch (default) | `rule-engine.enabled` (**true**) | `decision-engine.enabled` (**false**) |
| Tables | 7 `RULE_*` | 8 `DECISION_*` |
| Admin API | `/admin/**` | `/admin/decision/**` |
| This README | §1–§10 | [§11](#11-decision-engine) |

The full manual (both engines, Admin API reference with examples) is the **Rule Engine Developer Guide**:
`Claude outputs/Rule_Engine_Developer_Guide.html`.

---

## 1. Add the dependency

```xml
<dependency>
    <groupId>com.leads</groupId>
    <artifactId>rule-engine</artifactId>
    <version>4.5.3</version>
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
  enabled: true                       # default true (4.4.0): false = rule engine off, no RULE_* tables read
  admin:
    enabled: true                     # expose the /admin/** API (default true)
  lookups:
    skip-unused: true                 # default true: skip lookups no active rule reads
  approval:
    enabled: false                    # default false: maker-checker for rule and group changes
    # app-id: 1                       # required when approval is on
    # function-id: 101022             # Sentinel: rule engine workflow

decision-engine:
  enabled: false                      # default false: true = decision engine on, see §11
  admin:
    enabled: true                     # expose the /admin/decision/** API (default true)
  lookups:
    skip-unused: true                 # default true: skip lookups no active decision rule reads
  approval:
    enabled: false                    # default false: maker-checker for decision rule and group changes
    # app-id: 1                       # required when approval is on
    # function-id: 101027             # Sentinel: decision engine workflow
```

Both blocks have the **same settings and defaults**, except `enabled`: the rule engine is on by default, the decision
engine off. The decision engine's `admin`, `lookups` and `approval` settings only matter once
`decision-engine.enabled: true`.

The two master switches side by side:

| Property | Default | Off means |
|---|---|---|
| `rule-engine.enabled` | `true` (also when missing) | no rule-engine beans, entities, `/admin/**` endpoints or `RULE_*` reads |
| `decision-engine.enabled` | `false` | no decision-engine beans, entities, `/admin/decision/**` endpoints or `DECISION_*` reads |

A service that uses only the decision engine sets `rule-engine.enabled: false` and `decision-engine.enabled: true`.

The service supplies the Oracle JDBC driver (`ojdbc`).

### 2.1 Before you go live (every service)

1. **Declare your own JPA scanning.** The library declares `@EntityScan` and `@EnableJpaRepositories` for its own
   packages, which switches off Spring Boot's default scanning of **yours**. Without this class the service fails at
   startup ("Not a managed type" / missing repository bean):

   ```java
   @Configuration
   @EntityScan("com.leads.transfer.model")                  // your entity packages
   @EnableJpaRepositories("com.leads.transfer.repository")  // your repository packages
   public class JpaConfig { }
   ```

2. **Protect the admin API.** `/admin/**`, `/admin/decision/**`, `/ApprovalRegister/**` and
   `/decision-engine/ApprovalRegister/**` have no authentication of their own and are on by default. Protect them at
   the gateway / with Spring Security, or set `*.admin.enabled: false` where the Rule Builder is not hosted.
3. **Approval in the base configuration.** If approval is switched on only in a profile (e.g. `application-sentinel.yml`
   with `${RULE_ENGINE_APPROVAL:true}`), a deployment started without that profile runs with approval **off**. Set
   `rule-engine.approval.enabled` / `decision-engine.approval.enabled` in the configuration every profile loads, or
   check `SPRING_PROFILES_ACTIVE`.
4. **Several instances.** A rule change or final approval reloads only the instance that served it. With more than one
   pod, call `POST /admin/flows/reload` (decision: `/admin/decision/flows/reload`) on each pod, or restart them.
5. **DDL.** The DBA runs `schema-oracle.sql` (and `decision-schema-oracle.sql` when the decision engine is on); keep
   `ddl-auto` at `none` or `validate`.
6. **Lookup timeouts.** The library does not time out a lookup; give remote calls inside a lookup their own timeout.

## 3. Schema — rule engine (seven tables)

The decision engine has its own eight `DECISION_*` tables, see [§11](#11-decision-engine).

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
- Upgrade from 4.2.x or later: nothing for the rule engine - its schema has not changed since 4.2.0.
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

## 11. Decision engine

A second engine in the same library (4.3.0, return-based since 4.5.0): `DecisionExecutionService`. It reuses the
rule engine's concepts - flows, groups, lookups, lookup parameters, provided values, field catalog, condition tree,
skip-unused, flow guard, admin API, approval - on its own eight tables. What is different: a decision rule
**computes the value of one result key** (IF / ELSE IF / ELSE, or a direct value) instead of blocking or allowing,
and `execute` returns a `Map<String, Object>` (§11.2). The two engines share nothing mutable: each has its own
registry, routing, Drools rule base, caches, executor and endpoints, so a service can run both.

```java
@Service
public class CardDecisionService {
    private final DecisionExecutionService decisionEngine;   // leads.ruleengine.decision.service

    public CardDecisionService(DecisionExecutionService decisionEngine) {
        this.decisionEngine = decisionEngine;
    }

    public Map<String, Object> decide(CardApplicationRequest request) {
        return decisionEngine.execute(request);                       // or execute(request, Map.of(key, value))
    }
}
```

**Return type: `Map<String, Object>`.** One entry per `DECISION_FLOW_RESULT` row of the flow: the map key is the
`RESULT_KEY`, the value has the Java type of its `DATA_TYPE`. Read a value with `get("<resultKey>")` and cast it:

```java
Map<String, Object> out = decisionEngine.execute(request);

Boolean    approved = (Boolean)    out.get("approved");        // BOOLEAN -> Boolean
String     tier     = (String)     out.get("cardTier");        // STRING  -> String
BigDecimal limit    = (BigDecimal) out.get("approvedLimit");   // NUMBER  -> BigDecimal
Integer    scoreGap = (Integer)    out.get("scoreGap");        // INTEGER -> Integer (LONG -> Long, DOUBLE -> Double)
String     reason   = (String)     out.get("rejectReason");    // null when no rule gave a value

if (!Boolean.TRUE.equals(approved)) {
    throw new CardRejectedException(reason);
}
```

**Into your own object: `DecisionResults` (4.5.3).** Instead of casting every value, copy the map into a class of your
service; each property gets the result key with the same name:

```java
public class CardDecision {                       // your class: setters, wrapper types
    private Boolean approved;                     // BOOLEAN
    private String cardTier;                      // STRING
    private BigDecimal approvedLimit;             // NUMBER
    // getters / setters
}

CardDecision d = DecisionResults.fill(out, new CardDecision());   // leads.ruleengine.decision.context
CardDecision d = DecisionResults.to(out, CardDecision.class);     // or: the library creates it (no-arg constructor)
```

A key with no property is ignored, a property with no key is left as it is, a `null` value is set (not into a
primitive). A property whose type differs from the key's Java type (e.g. `Integer` for a NUMBER key) throws
`IllegalArgumentException` - there is no conversion.

Every key of the flow is always in the map (read-only, in id order); a value is `null` when no active rule computes the
key, no branch holds and there is no `otherwise`, a field is missing, or the flow is off. A NUMBER key is always a
`BigDecimal`, even for whole numbers.

| | Rule engine | Decision engine |
|---|---|---|
| Entry point | `RuleExecutionService.execute(..)` → `RuleResult` | `DecisionExecutionService.execute(..)` → `Map<String, Object>` (4.5.0) |
| Tables | `RULE_FLOW`, `RULE_GROUP`, `RULE_DEFINITION`, `RULE_FIELD_CATALOG`, `RULE_FLOW_LOOKUP`, `RULE_FLOW_LOOKUP_PARAM`, `RULE_FLOW_PROVIDED` | `DECISION_FLOW`, `DECISION_GROUP`, `DECISION_DEFINITION`, `DECISION_FIELD_CATALOG`, `DECISION_FLOW_LOOKUP`, `DECISION_FLOW_LOOKUP_PARAM`, `DECISION_FLOW_PROVIDED` (same columns) + `DECISION_FLOW_RESULT` (4.4.1, decision engine only) |
| DDL | `db/oracle/schema-oracle.sql` | `db/oracle/decision-schema-oracle.sql` (constraints `PK/FK/UK/CK/IX_DEC_*`) |
| Code | `leads.ruleengine.core.*` | `leads.ruleengine.decision.*` |
| Config | `rule-engine.*` (master switch `rule-engine.enabled`, default true) | `decision-engine.*` (master switch `decision-engine.enabled`, default false) |
| Admin API | `/admin/**` | `/admin/decision/**` (same endpoints + `GET /admin/decision/flows/{flowCode}/results`) |
| Approval checker | `/ApprovalRegister/ExecuteApprovalOperation/...` | `/decision-engine/ApprovalRegister/ExecuteApprovalOperation/...` |
| Approval function (Sentinel) | `101022` | `101027` (needs its own Centrino workflow) |
| Rule | condition → block / allow | computes one result key; several rules per key, **one active** (4.5.2) |
| Approval tables (changeboard) | `RULE_DEFINITION`, `RULE_GROUP` | `DECISION_DEFINITION`, `DECISION_GROUP` |
| Generated DRL | package `leads.ruleengine.generated`, global `RuleResult result` | package `leads.ruleengine.decision.generated`, global `DecisionOutput result` (4.5.0) |
| Lookup executor bean | `ruleEngineLookupExecutor` | `decisionEngineLookupExecutor` |

Switch it on per service (**off by default**: without it no `DECISION_*` table is read, so existing services start
unchanged). The block has the same settings as `rule-engine` (§2):

```yaml
decision-engine:
  enabled: true                 # default false
  admin:
    enabled: true               # /admin/decision/** (default true)
  lookups:
    skip-unused: true           # default true
  approval:
    enabled: true               # default false
    app-id: 1
    function-id: 101027         # the decision engine's changeboard / Centrino function
```

1. The DBA runs `db/oracle/decision-schema-oracle.sql` once per service schema (eight tables, unchanged since 4.5.2).
2. Seed `DECISION_FLOW`, `DECISION_GROUP`, `DECISION_FLOW_LOOKUP` (+ `_PARAM`), `DECISION_FLOW_PROVIDED` and
   `DECISION_FIELD_CATALOG` exactly as for the rule engine (§3), using the `DECISION_*_SEQ` sequences.
3. Seed the flow's result keys in `DECISION_FLOW_RESULT` (§11.1).
4. Author decision rules in the Rule Builder UI's Decision Builder, which calls
   `/admin/decision/groups/{groupId}/rules` with the decision rule format of §11.2 (not the rule engine's format).

§3–§8 apply with the decision names for flows, groups, lookups, provided values, the catalog, startup checks and the
admin API; only the rule format and the result differ (§11.2). The runtime exceptions of the decision engine
(`FlowNotConfiguredException`, `LookupFailedException`, ...) are its own classes in
`leads.ruleengine.decision.*`; a service that maps them to HTTP statuses handles both packages. Both engines use
changeboard's Feign clients; they are registered once: by the rule engine when it runs with approval on, otherwise
by the decision engine (also when `rule-engine.enabled: false`).

### 11.1 `DECISION_FLOW_RESULT` (4.4.1)

The first table the decision engine has and the rule engine does not: the keys a decision flow's result will carry
and their data types. One-to-many from `DECISION_FLOW`, seeded by the developer (like the lookups and the catalog).

| Column | Type | Meaning |
|---|---|---|
| `ID` | `NUMBER(19)` PK | from `DECISION_FLOW_RESULT_SEQ` |
| `FLOW_ID` | `NUMBER(19)` FK → `DECISION_FLOW` | the flow |
| `RESULT_KEY` | `VARCHAR2(100)`, unique per flow | the key the value is returned under |
| `DATA_TYPE` | `VARCHAR2(20)`, check | `NUMBER` → `BigDecimal`, `INTEGER` → `Integer`, `LONG` → `Long`, `DOUBLE` → `Double`, `STRING` → `String`, `BOOLEAN` → `Boolean` |

```sql
INSERT INTO DECISION_FLOW_RESULT (ID, FLOW_ID, RESULT_KEY, DATA_TYPE)
VALUES (DECISION_FLOW_RESULT_SEQ.NEXTVAL, (SELECT ID FROM DECISION_FLOW WHERE FLOW_CODE = 'CARD_ISSUANCE'), 'cardTier', 'STRING');
```

`GET /admin/decision/flows/{flowCode}/results` lists them (`resultKey`, `dataType`, `javaType`). Deleting a flow
counts them like its other rows (409 unless `?force=true`, which deletes them too).

Since 4.5.0 these keys are the decision engine's result (§11.2).

Existing schemas add the table with the last block of `db/oracle/decision-schema-oracle.sql`
(the table must exist before a 4.4.1 service lists results or deletes a decision flow).

Result keys have no admin write endpoint: add or remove them with SQL, then call `POST /admin/decision/flows/reload`.

### 11.2 Return-based decision rules (4.5.0)

**Breaking for the decision engine** (the rule engine is unchanged). A decision rule no longer blocks or allows: it
computes the value of **one** result key of its flow, and `execute` returns all keys.

```java
Map<String, Object> out = decisionEngine.execute(request);                     // or execute(request, provided)
String tier = (String) out.get("cardTier");                                     // STRING key
BigDecimal limit = (BigDecimal) out.get("approvedLimit");                       // NUMBER key, null = no value
```

| Rule | |
|---|---|
| Structure | flow → group → rules. Groups stay (order, on/off); **no salience** - one rule per key, order does not matter |
| One key, one **active** rule | `DECISION_DEFINITION.RESULT_ID` → `DECISION_FLOW_RESULT.ID`. 4.5.2: not unique - a key may have any number of rules, but only ONE active. Saving a new (active) rule or switching a rule on while another active rule computes its key → **409**; the same check runs on the final approval of a change set (two pending sets can't both switch on a rule of one key - the second approval is rolled back) and at startup. Saving an existing rule keeps its on/off state, so an inactive version can be edited without switching it on |
| Value | if / else-if / else: the first branch whose `when` holds gives the value, else `otherwise`; no branch and no `otherwise` → `null`. Only `otherwise` = a direct calculation |
| Value kinds | `LITERAL` (number, text, true/false, null) · `FIELD` (a catalog field) · `OP` (`+ - * /` of two values, nested = brackets) · `CONDITION` (BOOLEAN keys: `true` when the condition holds, else `false`) |
| Conditions | unchanged: catalog fields, `> < >= <= == !=`, AND/OR to any depth; missing data makes a condition false |
| Null | a null operand, a missing field or a division by zero gives `null` - never an error |
| Types | the value must fit the key: numbers (`OP`, numeric fields/literals) for NUMBER/INTEGER/LONG/DOUBLE, text for STRING (4.5.1: or a number / true-false, written as plain text without trailing zeros), true/false or `CONDITION` for BOOLEAN; checked at save. Converted on set: INTEGER/LONG rounded half-up, out of range → `null` |
| Result | `Map<String, Object>`, read-only, every key of the flow in id order; values `BigDecimal`/`Integer`/`Long`/`Double`/`String`/`Boolean` or `null`. Inactive flow → all `null` |

```json
{
  "ruleName": "Approved limit",
  "resultKey": "approvedLimit",
  "branches": [
    { "when":  { "type": "CONDITION", "field": "cardOffer.tier", "operator": "==", "value": "PLATINUM" },
      "value": { "type": "OP", "op": "*",
                 "left":  { "type": "FIELD",   "field": "application.monthlyIncome" },
                 "right": { "type": "LITERAL", "value": 3 } } },
    { "when":  { "type": "CONDITION", "field": "creditScore.score", "operator": ">=", "value": 650 },
      "value": { "type": "FIELD", "field": "cardOffer.maxLimit" } }
  ],
  "otherwise": { "type": "LITERAL", "value": 0 }
}
```

Generated DRL: one Drools rule per branch - the branch condition plus `not` patterns for the earlier branches - and
the consequence `result.set("approvedLimit", DecisionValues.as(<value>, "NUMBER"))` (global
`leads.ruleengine.decision.context.DecisionOutput result`, null-safe helpers `DecisionValues`). Lookup planning
(skip-unused) also counts the fields the values read.

`GET /admin/decision/flows/{flowCode}/results` returns each key with `ruleId` / `ruleName` of the **active** rule that
computes it (`null` = no active rule - the key is free for a new rule) and, since 4.5.2, `inactiveRules`
(`[{id, name}]`, the switched-off rules of the key). `RuleView` has `resultId`.

**Upgrading from 4.5.2 to 4.5.3:** change the dependency version only - no schema or behaviour change.

**Upgrading from 4.5.0 / 4.5.1 to 4.5.2 (or later):** drop the unique constraint - `ALTER TABLE DECISION_DEFINITION DROP
CONSTRAINT UK_DEC_DEFINITION_RESULT DROP INDEX;` and `CREATE INDEX IX_DEC_DEFINITION_RESULT ON DECISION_DEFINITION
(RESULT_ID);` (the POC's `D05_decision_rule_result.sql` does both and is safe to re-run). 4.5.2 also runs against a
schema that still has the constraint - only a second rule for a key is then refused by the database.

**Upgrading from 4.4.x:** add `DECISION_DEFINITION.RESULT_ID` (+ `UK_DEC_DEFINITION_RESULT`, `FK_DEC_DEFINITION_RESULT`;
see the end of `decision-schema-oracle.sql`), seed `DECISION_FLOW_RESULT`, and rewrite every decision rule in the new
format - an active pre-4.5.0 block/allow decision rule stops startup with a message naming it. At startup `RESULT_ID`
is filled from each rule's `resultKey`, so a seed script may leave it empty.

## Module layout

```
core/src/main/java/leads/ruleengine/autoconfigure/
 └─ ChangeboardSupportAutoConfiguration, DecisionEngineAutoConfiguration (decision-engine.enabled)
core/src/main/java/leads/ruleengine/decision/   (4.3.0: same layout as core/, every class Decision*-named)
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
