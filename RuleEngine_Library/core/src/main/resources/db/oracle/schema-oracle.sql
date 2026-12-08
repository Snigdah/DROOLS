-- =============================================================================
--  Rule Engine library 5.0.0 - Oracle schema (reference DDL) - 7 tables, FK-linked
-- =============================================================================
--  Naming: META_ = tables the developer fills with a seed script (flows, field catalog,
--  lookups, lookup parameters, provided values); DEFN_ = tables rule admins fill at
--  runtime in the Rule Builder, through approval (groups, rules). Sequences, constraints and
--  indexes carry the prefix of their table. Some names are longer than 30 characters:
--  Oracle 12.2 or later (COMPATIBLE >= 12.2).
--
--  Code-first entities drive the tables. In a BANKING/production database the DBA
--  runs this vetted DDL and the app runs with `spring.jpa.hibernate.ddl-auto: none`
--  (or `validate`). Run once per service schema. Create order honours the FKs.
--
--  Tables:
--    META_RULE_FLOW          - the flow master + routing. One row per flow; holds the
--                              routing key (REQUEST_CLASS).
--    DEFN_RULE_GROUP         - a flow's agenda groups, ordered; FLOW_ID NULL = shared (COMMON)
--    DEFN_RULE_DEFINITION    - the rules; each points at ONE group (GROUP_ID)
--    META_RULE_FIELD_CATALOG - builder palette fields; FLOW_ID NULL = shared field
--    META_RULE_FLOW_LOOKUP   - methods the library calls to build a flow's context map:
--                         SERVICE_CLASS.METHOD_NAME(...), result under TARGET_NAME.
--    META_RULE_FLOW_LOOKUP_PARAM - the parameters of each lookup method, in order:
--                         PARAM_TYPE + SOURCE_PROPERTY (NULL = DTO filled by name).
--    META_RULE_FLOW_PROVIDED - values the caller passes in execute(request, Map):
--                         TARGET_NAME + PROVIDED_TYPE, no method.
--
--  Routing is 1:1 - one REQUEST_CLASS maps to exactly one flow - so the router and
--  the flow master are the same row (no separate mapping table). A rule belongs to a
--  specific group ROW, so two flows can each have a "COMPLIANCE" group with completely
--  different rules; the same rule name is allowed across different groups (UNIQUE is
--  per group, not global).
-- =============================================================================

-- ---- META_RULE_FLOW : the flow master + router ----------------------------------
--  Developer-managed (seeded by DBA). REQUEST_CLASS is the fully-qualified class of
--  the request object the caller passes to ruleEngine.execute(request) - the routing
--  key; it is 1:1 with the flow, so it lives here as a UNIQUE column.
CREATE TABLE META_RULE_FLOW (
    ID            NUMBER(19)    NOT NULL,
    FLOW_CODE     VARCHAR2(255) NOT NULL,
    REQUEST_CLASS VARCHAR2(500),
    LABEL         VARCHAR2(255),
    ACTIVE        NUMBER(1)     DEFAULT 1 NOT NULL,
    CONSTRAINT PK_META_RULE_FLOW PRIMARY KEY (ID),
    CONSTRAINT UK_META_RULE_FLOW_CODE UNIQUE (FLOW_CODE),
    CONSTRAINT UK_META_RULE_FLOW_REQUEST UNIQUE (REQUEST_CLASS),
    CONSTRAINT CK_META_RULE_FLOW_ACTIVE CHECK (ACTIVE IN (0, 1))
);
CREATE SEQUENCE META_RULE_FLOW_SEQ START WITH 1 INCREMENT BY 1 NOCACHE;

-- ---- DEFN_RULE_GROUP : a flow's ordered agenda groups ----------------------------
--  FLOW_ID NULL = a shared group (COMMON) that every flow runs first.
--  GROUP_CODE is the Drools agenda-group name. Ordering: shared groups first,
--  then the flow's own groups by ORDER_NO.
CREATE TABLE DEFN_RULE_GROUP (
    ID         NUMBER(19)    NOT NULL,
    FLOW_ID    NUMBER(19),
    GROUP_CODE VARCHAR2(100) NOT NULL,
    ORDER_NO   NUMBER(10)    NOT NULL,
    ACTIVE     NUMBER(1)     DEFAULT 1 NOT NULL,
    RECORD_USER_ID VARCHAR2(255 CHAR),
    RECORD_DT      TIMESTAMP(6),
    ACTION_TYPE    NUMBER(3),
    APPROVE_FLAG   NUMBER(3),
    CONSTRAINT PK_DEFN_RULE_GROUP PRIMARY KEY (ID),
    CONSTRAINT FK_DEFN_RULE_GROUP_FLOW FOREIGN KEY (FLOW_ID) REFERENCES META_RULE_FLOW (ID),
    CONSTRAINT UK_DEFN_RULE_GROUP UNIQUE (FLOW_ID, GROUP_CODE),
    CONSTRAINT CK_DEFN_RULE_GROUP_ACTIVE CHECK (ACTIVE IN (0, 1))
);
CREATE SEQUENCE DEFN_RULE_GROUP_SEQ START WITH 1 INCREMENT BY 1 NOCACHE;
CREATE INDEX IX_DEFN_RULE_GROUP_FLOW ON DEFN_RULE_GROUP (FLOW_ID);

-- ---- DEFN_RULE_DEFINITION : the rules -------------------------------------------
--  Each rule points at ONE group (GROUP_ID). SOURCE_JSON is what the Rule Builder saved;
--  DRL_TEXT is generated from it by the library (never edit it by hand). The
--  engine compiles DRL_TEXT of rows where ACTIVE = 1. UNIQUE is (GROUP_ID, RULE_NAME),
--  so the same display name may exist in two different groups.
CREATE TABLE DEFN_RULE_DEFINITION (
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
    CONSTRAINT PK_DEFN_RULE_DEFINITION PRIMARY KEY (ID),
    CONSTRAINT FK_DEFN_RULE_DEF_GROUP FOREIGN KEY (GROUP_ID) REFERENCES DEFN_RULE_GROUP (ID),
    CONSTRAINT UK_DEFN_RULE_DEFINITION_NAME UNIQUE (GROUP_ID, RULE_NAME),
    CONSTRAINT CK_DEFN_RULE_DEFINITION_ACTIVE CHECK (ACTIVE IN (0, 1))
);
CREATE SEQUENCE DEFN_RULE_DEFINITION_SEQ START WITH 1 INCREMENT BY 1 NOCACHE;
CREATE INDEX IX_DEFN_RULE_DEFINITION_GROUP ON DEFN_RULE_DEFINITION (GROUP_ID);

-- ---- META_RULE_FIELD_CATALOG : builder palette, scoped by flow -------------------
--  FLOW_ID holds a specific flow or NULL (shared = shows in every flow).
--  The UI reads: WHERE FLOW_ID = :flowId OR FLOW_ID IS NULL.
CREATE TABLE META_RULE_FIELD_CATALOG (
    ID             NUMBER(19)    NOT NULL,
    FLOW_ID        NUMBER(19),
    FIELD_KEY      VARCHAR2(200) NOT NULL,
    LABEL          VARCHAR2(200) NOT NULL,
    DATA_TYPE      VARCHAR2(20)  NOT NULL,
    DRL_PATH       VARCHAR2(300) NOT NULL,
    ALLOWED_OPS    VARCHAR2(200) NOT NULL,
    ALLOWED_VALUES VARCHAR2(1000),
    CONSTRAINT PK_META_RULE_FIELD_CATALOG PRIMARY KEY (ID),
    CONSTRAINT FK_META_RULE_FIELD_FLOW FOREIGN KEY (FLOW_ID) REFERENCES META_RULE_FLOW (ID),
    CONSTRAINT UK_META_RULE_FIELD UNIQUE (FLOW_ID, FIELD_KEY),
    CONSTRAINT CK_META_RULE_FIELD_TYPE CHECK (DATA_TYPE IN ('NUMBER', 'ENUM', 'BOOLEAN', 'STRING'))
);
CREATE SEQUENCE META_RULE_FIELD_CATALOG_SEQ START WITH 1 INCREMENT BY 1 NOCACHE;
CREATE INDEX IX_META_RULE_FIELD_FLOW ON META_RULE_FIELD_CATALOG (FLOW_ID);

-- ---- META_RULE_FLOW_LOOKUP : methods that build a flow's context ----------------
--  One row = one context key the library LOOKS UP. TARGET_NAME is the key (mandatory);
--  builder catalog paths start with it, e.g. userLimit.limit -> TARGET_NAME 'userLimit'.
--  The library builds the arguments from META_RULE_FLOW_LOOKUP_PARAM, calls
--  SERVICE_CLASS.METHOD_NAME(...) on the Spring bean and stores the result.
--  No UNIQUE on the method columns: the library rejects the same method (name + parameter
--  types) twice per flow with a readable message.
CREATE TABLE META_RULE_FLOW_LOOKUP (
    ID            NUMBER(19)    NOT NULL,
    FLOW_ID       NUMBER(19)    NOT NULL,
    SERVICE_CLASS VARCHAR2(500) NOT NULL,
    METHOD_NAME   VARCHAR2(200) NOT NULL,
    TARGET_NAME   VARCHAR2(100) NOT NULL,
    CONSTRAINT PK_META_RULE_FLOW_LOOKUP PRIMARY KEY (ID),
    CONSTRAINT FK_META_RULE_FLOW_LOOKUP_FLOW FOREIGN KEY (FLOW_ID) REFERENCES META_RULE_FLOW (ID),
    CONSTRAINT UK_META_RULE_FLOW_LOOKUP_TARGET UNIQUE (FLOW_ID, TARGET_NAME)
);
CREATE SEQUENCE META_RULE_FLOW_LOOKUP_SEQ START WITH 1 INCREMENT BY 1 NOCACHE;
CREATE INDEX IX_META_RULE_FLOW_LOOKUP_FLOW ON META_RULE_FLOW_LOOKUP (FLOW_ID);

-- ---- META_RULE_FLOW_LOOKUP_PARAM : parameters of a lookup method -----------------
--  One row = one parameter. PARAM_POSITION is 1..n in declaration order (no gaps - checked
--  by the library); PARAM_TYPE is the declared type, a FQN or a primitive name (int, long).
--  SOURCE_PROPERTY NULL     -> DTO mode: new PARAM_TYPE, same-named request properties copied.
--  SOURCE_PROPERTY 'shift'  -> value mode: request.getShift() is passed as it is (no conversion).
--  A lookup without rows here calls a no-argument method. Rows are deleted with their lookup.
CREATE TABLE META_RULE_FLOW_LOOKUP_PARAM (
    ID              NUMBER(19)    NOT NULL,
    LOOKUP_ID       NUMBER(19)    NOT NULL,
    PARAM_POSITION  NUMBER(3)     NOT NULL,
    PARAM_TYPE      VARCHAR2(500) NOT NULL,
    SOURCE_PROPERTY VARCHAR2(100),
    CONSTRAINT PK_META_RULE_FLOW_LOOKUP_PARAM PRIMARY KEY (ID),
    CONSTRAINT FK_META_RULE_FLOW_LOOKUP_PARAM FOREIGN KEY (LOOKUP_ID) REFERENCES META_RULE_FLOW_LOOKUP (ID) ON DELETE CASCADE,
    CONSTRAINT UK_META_RULE_FLOW_LOOKUP_PARAM_POS UNIQUE (LOOKUP_ID, PARAM_POSITION),
    CONSTRAINT CK_META_RULE_FLOW_LOOKUP_PARAM_POS CHECK (PARAM_POSITION >= 1)
);
CREATE SEQUENCE META_RULE_FLOW_LOOKUP_PARAM_SEQ START WITH 1 INCREMENT BY 1 NOCACHE;

-- ---- META_RULE_FLOW_PROVIDED : values the caller passes ---------------------------
--  One row = one context key the CALLER provides in execute(request, Map.of(TARGET_NAME, value)).
--  No method: the row only declares the key and the value's class, so builder rules on it
--  get a typed cast and the engine checks what the caller passes.
--  TARGET_NAME shares one key space with META_RULE_FLOW_LOOKUP per flow - enforced by the library
--  (a key is either looked up or provided, never both).
CREATE TABLE META_RULE_FLOW_PROVIDED (
    ID            NUMBER(19)    NOT NULL,
    FLOW_ID       NUMBER(19)    NOT NULL,
    TARGET_NAME   VARCHAR2(100) NOT NULL,
    PROVIDED_TYPE VARCHAR2(500) NOT NULL,
    CONSTRAINT PK_META_RULE_FLOW_PROVIDED PRIMARY KEY (ID),
    CONSTRAINT FK_META_RULE_FLOW_PROVIDED_FLOW FOREIGN KEY (FLOW_ID) REFERENCES META_RULE_FLOW (ID),
    CONSTRAINT UK_META_RULE_FLOW_PROVIDED_TARGET UNIQUE (FLOW_ID, TARGET_NAME)
);
CREATE SEQUENCE META_RULE_FLOW_PROVIDED_SEQ START WITH 1 INCREMENT BY 1 NOCACHE;
CREATE INDEX IX_META_RULE_FLOW_PROVIDED_FLOW ON META_RULE_FLOW_PROVIDED (FLOW_ID);
