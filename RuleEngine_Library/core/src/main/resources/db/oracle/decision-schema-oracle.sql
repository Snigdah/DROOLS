-- =============================================================================
--  Rule Engine library 5.0.0 - DECISION ENGINE - Oracle schema (reference DDL) - 8 tables
-- =============================================================================
--  Naming: META_ = tables the developer fills with a seed script (flows, field catalog,
--  lookups, lookup parameters, provided values, decision result keys); DEFN_ = tables rule admins fill at
--  runtime in the Rule Builder, through approval (groups, rules). Sequences, constraints and
--  indexes carry the prefix of their table. Some names are longer than 30 characters:
--  Oracle 12.2 or later (COMPATIBLE >= 12.2).
--
--  The decision engine (decisionEngine.execute(request)) is a separate copy of the rule
--  engine with its own tables. The first seven tables have the columns, types, defaults, checks
--  and foreign keys of schema-oracle.sql; only the names differ. META_DECISION_FLOW_RESULT and
--  DEFN_DECISION_DEFINITION.RESULT_ID are the decision engine's own:
--      META_RULE_<X> / DEFN_RULE_<X>   ->  META_DECISION_<X> / DEFN_DECISION_<X>   (tables)
--      ..._SEQ                         ->  ..._SEQ                                 (sequences)
--      PK/FK/UK/CK/IX_META_RULE_<X>    ->  PK/FK/UK/CK/IX_META_DEC_<X>             (constraints, indexes; same for DEFN_)
--
--  Run once per service schema, only in services that set `decision-engine.enabled: true`.
--  With `spring.jpa.hibernate.ddl-auto: none` (or `validate`) the DBA runs this vetted DDL;
--  with ddl-auto update/create Hibernate creates the same tables. Create order honours the FKs.
--
--  Tables:
--    META_DECISION_FLOW          - the flow master + routing (REQUEST_CLASS is the routing key)
--    DEFN_DECISION_GROUP         - a flow's agenda groups, ordered; FLOW_ID NULL = shared
--    DEFN_DECISION_DEFINITION    - the rules; each points at ONE group (GROUP_ID)
--    META_DECISION_FIELD_CATALOG - builder palette fields; FLOW_ID NULL = shared field
--    META_DECISION_FLOW_LOOKUP   - methods the library calls to build a flow's context map
--    META_DECISION_FLOW_LOOKUP_PARAM - the parameters of each lookup method, in order
--    META_DECISION_FLOW_PROVIDED - values the caller passes in decisionEngine.execute(request, Map)
--    META_DECISION_FLOW_RESULT   - the keys of a flow's result and their data types (decision engine only)
--
--  A request class may be routed by META_RULE_FLOW and by META_DECISION_FLOW at the same time: the two
--  engines are independent (each has its own routing, lookups, rules and caches).
-- =============================================================================

-- ---- META_DECISION_FLOW : the flow master + router ----------------------------------
--  Developer-managed (seeded by DBA). REQUEST_CLASS is the fully-qualified class of
--  the request object the caller passes to decisionEngine.execute(request) - the routing
--  key; it is 1:1 with the flow, so it lives here as a UNIQUE column.
CREATE TABLE META_DECISION_FLOW (
    ID            NUMBER(19)    NOT NULL,
    FLOW_CODE     VARCHAR2(255) NOT NULL,
    REQUEST_CLASS VARCHAR2(500),
    LABEL         VARCHAR2(255),
    ACTIVE        NUMBER(1)     DEFAULT 1 NOT NULL,
    CONSTRAINT PK_META_DEC_FLOW PRIMARY KEY (ID),
    CONSTRAINT UK_META_DEC_FLOW_CODE UNIQUE (FLOW_CODE),
    CONSTRAINT UK_META_DEC_FLOW_REQUEST UNIQUE (REQUEST_CLASS),
    CONSTRAINT CK_META_DEC_FLOW_ACTIVE CHECK (ACTIVE IN (0, 1))
);
CREATE SEQUENCE META_DECISION_FLOW_SEQ START WITH 1 INCREMENT BY 1 NOCACHE;

-- ---- DEFN_DECISION_GROUP : a flow's ordered agenda groups ----------------------------
--  FLOW_ID NULL = a shared group (COMMON) that every flow runs first.
--  GROUP_CODE is the Drools agenda-group name. Ordering: shared groups first,
--  then the flow's own groups by ORDER_NO.
CREATE TABLE DEFN_DECISION_GROUP (
    ID         NUMBER(19)    NOT NULL,
    FLOW_ID    NUMBER(19),
    GROUP_CODE VARCHAR2(100) NOT NULL,
    ORDER_NO   NUMBER(10)    NOT NULL,
    ACTIVE     NUMBER(1)     DEFAULT 1 NOT NULL,
    RECORD_USER_ID VARCHAR2(255 CHAR),
    RECORD_DT      TIMESTAMP(6),
    ACTION_TYPE    NUMBER(3),
    APPROVE_FLAG   NUMBER(3),
    CONSTRAINT PK_DEFN_DEC_GROUP PRIMARY KEY (ID),
    CONSTRAINT FK_DEFN_DEC_GROUP_FLOW FOREIGN KEY (FLOW_ID) REFERENCES META_DECISION_FLOW (ID),
    CONSTRAINT UK_DEFN_DEC_GROUP UNIQUE (FLOW_ID, GROUP_CODE),
    CONSTRAINT CK_DEFN_DEC_GROUP_ACTIVE CHECK (ACTIVE IN (0, 1))
);
CREATE SEQUENCE DEFN_DECISION_GROUP_SEQ START WITH 1 INCREMENT BY 1 NOCACHE;
CREATE INDEX IX_DEFN_DEC_GROUP_FLOW ON DEFN_DECISION_GROUP (FLOW_ID);

-- ---- DEFN_DECISION_DEFINITION : the rules -------------------------------------------
--  Each rule points at ONE group (GROUP_ID). SOURCE_JSON is what the Rule Builder saved;
--  DRL_TEXT is generated from it by the library (never edit it by hand). The
--  engine compiles DRL_TEXT of rows where ACTIVE = 1. UNIQUE is (GROUP_ID, RULE_NAME),
--  so the same display name may exist in two different groups.
CREATE TABLE DEFN_DECISION_DEFINITION (
    ID          NUMBER(19)    NOT NULL,
    GROUP_ID    NUMBER(19)    NOT NULL,
    RULE_NAME   VARCHAR2(255) NOT NULL,
    SOURCE_JSON CLOB          NOT NULL,
    DRL_TEXT    CLOB          NOT NULL,
    VERSION_NO  NUMBER(10)    DEFAULT 1 NOT NULL,
    STATUS      VARCHAR2(20)  DEFAULT 'ACTIVE' NOT NULL,
    ACTIVE      NUMBER(1)     DEFAULT 1 NOT NULL,
    CREATED_BY  VARCHAR2(100),
    UPDATED_AT  TIMESTAMP     NOT NULL,
    RECORD_USER_ID VARCHAR2(255 CHAR),
    RECORD_DT      TIMESTAMP(6),
    ACTION_TYPE    NUMBER(3),
    APPROVE_FLAG   NUMBER(3),
    RESULT_ID      NUMBER(19),                 -- the META_DECISION_FLOW_RESULT key this rule computes (FK below);
                                               -- not unique: several rules per key, ONE of them active
    CONSTRAINT PK_DEFN_DEC_DEFINITION PRIMARY KEY (ID),
    CONSTRAINT FK_DEFN_DEC_DEF_GROUP FOREIGN KEY (GROUP_ID) REFERENCES DEFN_DECISION_GROUP (ID),
    CONSTRAINT UK_DEFN_DEC_DEFINITION_NAME UNIQUE (GROUP_ID, RULE_NAME),
    CONSTRAINT CK_DEFN_DEC_DEFINITION_ACTIVE CHECK (ACTIVE IN (0, 1))
);
CREATE SEQUENCE DEFN_DECISION_DEFINITION_SEQ START WITH 1 INCREMENT BY 1 NOCACHE;
CREATE INDEX IX_DEFN_DEC_DEFINITION_GROUP ON DEFN_DECISION_DEFINITION (GROUP_ID);

-- ---- META_DECISION_FIELD_CATALOG : builder palette, scoped by flow -------------------
--  FLOW_ID holds a specific flow or NULL (shared = shows in every flow).
--  The UI reads: WHERE FLOW_ID = :flowId OR FLOW_ID IS NULL.
CREATE TABLE META_DECISION_FIELD_CATALOG (
    ID             NUMBER(19)    NOT NULL,
    FLOW_ID        NUMBER(19),
    FIELD_KEY      VARCHAR2(200) NOT NULL,
    LABEL          VARCHAR2(200) NOT NULL,
    DATA_TYPE      VARCHAR2(20)  NOT NULL,
    DRL_PATH       VARCHAR2(300) NOT NULL,
    ALLOWED_OPS    VARCHAR2(200) NOT NULL,
    ALLOWED_VALUES VARCHAR2(1000),
    CONSTRAINT PK_META_DEC_FIELD_CATALOG PRIMARY KEY (ID),
    CONSTRAINT FK_META_DEC_FIELD_FLOW FOREIGN KEY (FLOW_ID) REFERENCES META_DECISION_FLOW (ID),
    CONSTRAINT UK_META_DEC_FIELD UNIQUE (FLOW_ID, FIELD_KEY),
    CONSTRAINT CK_META_DEC_FIELD_TYPE CHECK (DATA_TYPE IN ('NUMBER', 'ENUM', 'BOOLEAN', 'STRING'))
);
CREATE SEQUENCE META_DECISION_FIELD_CATALOG_SEQ START WITH 1 INCREMENT BY 1 NOCACHE;
CREATE INDEX IX_META_DEC_FIELD_FLOW ON META_DECISION_FIELD_CATALOG (FLOW_ID);

-- ---- META_DECISION_FLOW_LOOKUP : methods that build a flow's context ----------------
--  One row = one context key the library LOOKS UP. TARGET_NAME is the key (mandatory);
--  builder catalog paths start with it, e.g. userLimit.limit -> TARGET_NAME 'userLimit'.
--  The library builds the arguments from META_DECISION_FLOW_LOOKUP_PARAM, calls
--  SERVICE_CLASS.METHOD_NAME(...) on the Spring bean and stores the result.
--  No UNIQUE on the method columns: the library rejects the same method (name + parameter
--  types) twice per flow with a readable message.
CREATE TABLE META_DECISION_FLOW_LOOKUP (
    ID            NUMBER(19)    NOT NULL,
    FLOW_ID       NUMBER(19)    NOT NULL,
    SERVICE_CLASS VARCHAR2(500) NOT NULL,
    METHOD_NAME   VARCHAR2(200) NOT NULL,
    TARGET_NAME   VARCHAR2(100) NOT NULL,
    CONSTRAINT PK_META_DEC_FLOW_LOOKUP PRIMARY KEY (ID),
    CONSTRAINT FK_META_DEC_FLOW_LOOKUP_FLOW FOREIGN KEY (FLOW_ID) REFERENCES META_DECISION_FLOW (ID),
    CONSTRAINT UK_META_DEC_FLOW_LOOKUP_TARGET UNIQUE (FLOW_ID, TARGET_NAME)
);
CREATE SEQUENCE META_DECISION_FLOW_LOOKUP_SEQ START WITH 1 INCREMENT BY 1 NOCACHE;
CREATE INDEX IX_META_DEC_FLOW_LOOKUP_FLOW ON META_DECISION_FLOW_LOOKUP (FLOW_ID);

-- ---- META_DECISION_FLOW_LOOKUP_PARAM : parameters of a lookup method -----------------
--  One row = one parameter. PARAM_POSITION is 1..n in declaration order (no gaps - checked
--  by the library); PARAM_TYPE is the declared type, a FQN or a primitive name (int, long).
--  SOURCE_PROPERTY NULL     -> DTO mode: new PARAM_TYPE, same-named request properties copied.
--  SOURCE_PROPERTY 'shift'  -> value mode: request.getShift() is passed as it is (no conversion).
--  A lookup without rows here calls a no-argument method. Rows are deleted with their lookup.
CREATE TABLE META_DECISION_FLOW_LOOKUP_PARAM (
    ID              NUMBER(19)    NOT NULL,
    LOOKUP_ID       NUMBER(19)    NOT NULL,
    PARAM_POSITION  NUMBER(3)     NOT NULL,
    PARAM_TYPE      VARCHAR2(500) NOT NULL,
    SOURCE_PROPERTY VARCHAR2(100),
    CONSTRAINT PK_META_DEC_FLOW_LOOKUP_PARAM PRIMARY KEY (ID),
    CONSTRAINT FK_META_DEC_FLOW_LOOKUP_PARAM FOREIGN KEY (LOOKUP_ID) REFERENCES META_DECISION_FLOW_LOOKUP (ID) ON DELETE CASCADE,
    CONSTRAINT UK_META_DEC_FLOW_LOOKUP_PARAM_POS UNIQUE (LOOKUP_ID, PARAM_POSITION),
    CONSTRAINT CK_META_DEC_FLOW_LOOKUP_PARAM_POS CHECK (PARAM_POSITION >= 1)
);
CREATE SEQUENCE META_DECISION_FLOW_LOOKUP_PARAM_SEQ START WITH 1 INCREMENT BY 1 NOCACHE;

-- ---- META_DECISION_FLOW_PROVIDED : values the caller passes ---------------------------
--  One row = one context key the CALLER provides in execute(request, Map.of(TARGET_NAME, value)).
--  No method: the row only declares the key and the value's class, so builder rules on it
--  get a typed cast and the engine checks what the caller passes.
--  TARGET_NAME shares one key space with META_DECISION_FLOW_LOOKUP per flow - enforced by the library
--  (a key is either looked up or provided, never both).
CREATE TABLE META_DECISION_FLOW_PROVIDED (
    ID            NUMBER(19)    NOT NULL,
    FLOW_ID       NUMBER(19)    NOT NULL,
    TARGET_NAME   VARCHAR2(100) NOT NULL,
    PROVIDED_TYPE VARCHAR2(500) NOT NULL,
    CONSTRAINT PK_META_DEC_FLOW_PROVIDED PRIMARY KEY (ID),
    CONSTRAINT FK_META_DEC_FLOW_PROVIDED_FLOW FOREIGN KEY (FLOW_ID) REFERENCES META_DECISION_FLOW (ID),
    CONSTRAINT UK_META_DEC_FLOW_PROVIDED_TARGET UNIQUE (FLOW_ID, TARGET_NAME)
);
CREATE SEQUENCE META_DECISION_FLOW_PROVIDED_SEQ START WITH 1 INCREMENT BY 1 NOCACHE;
CREATE INDEX IX_META_DEC_FLOW_PROVIDED_FLOW ON META_DECISION_FLOW_PROVIDED (FLOW_ID);

-- ---- META_DECISION_FLOW_RESULT : the keys of a flow's result ---------------------------
--  Decision engine only (no RULE_* twin). One row = one key the flow's result will carry and its data type:
--  NUMBER -> BigDecimal, INTEGER -> Integer, LONG -> Long, DOUBLE -> Double, STRING -> String,
--  BOOLEAN -> Boolean. Developer-seeded, one-to-many from META_DECISION_FLOW.
--  decisionEngine.execute(..) returns a Map with exactly these keys; each decision rule computes ONE key
--  (DEFN_DECISION_DEFINITION.RESULT_ID). A key may have several rules but only ONE active rule (checked by the
--  library); a key no active rule gives a value to is null.
--  GET /admin/decision/flows/{flowCode}/results lists them with the rule that computes each.
CREATE TABLE META_DECISION_FLOW_RESULT (
    ID         NUMBER(19)    NOT NULL,
    FLOW_ID    NUMBER(19)    NOT NULL,
    RESULT_KEY VARCHAR2(100) NOT NULL,
    DATA_TYPE  VARCHAR2(20)  NOT NULL,
    CONSTRAINT PK_META_DEC_FLOW_RESULT PRIMARY KEY (ID),
    CONSTRAINT FK_META_DEC_FLOW_RESULT_FLOW FOREIGN KEY (FLOW_ID) REFERENCES META_DECISION_FLOW (ID),
    CONSTRAINT UK_META_DEC_FLOW_RESULT_KEY UNIQUE (FLOW_ID, RESULT_KEY),
    CONSTRAINT CK_META_DEC_FLOW_RESULT_TYPE CHECK (DATA_TYPE IN ('NUMBER', 'INTEGER', 'LONG', 'DOUBLE', 'STRING', 'BOOLEAN'))
);
CREATE SEQUENCE META_DECISION_FLOW_RESULT_SEQ START WITH 1 INCREMENT BY 1 NOCACHE;

-- ---- DEFN_DECISION_DEFINITION.RESULT_ID -> META_DECISION_FLOW_RESULT -------------------------------
--  Added after META_DECISION_FLOW_RESULT exists. No UNIQUE: a key may have several rules (one active, the
--  library checks it), so RESULT_ID gets a plain index for the FK and the per-key lookups.
ALTER TABLE DEFN_DECISION_DEFINITION ADD CONSTRAINT FK_DEFN_DEC_DEFINITION_RESULT
    FOREIGN KEY (RESULT_ID) REFERENCES META_DECISION_FLOW_RESULT (ID);
CREATE INDEX IX_DEFN_DEC_DEFINITION_RESULT ON DEFN_DECISION_DEFINITION (RESULT_ID);
