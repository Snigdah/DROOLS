-- =============================================================================
--  Rule Engine POC - upgrade an EXISTING 3.0.2 install to rule-engine 4.0.0 (Oracle, SENTINEL schema)
-- =============================================================================
--  Run ONCE, as sentinel, BEFORE starting the POC on rule-engine 4.0.0, then run 05_seed_4_0_0.sql.
--  (A fresh install runs 01_create.sql + 02_seed.sql + 05_seed_4_0_0.sql instead.)
--
--  What it does:
--    1. backs up the four rule tables into *_BAK302 copies (rollback / comparison)
--    2. deletes the 3.0.2 rule data (flows, groups, catalog, rules) - these are this POC's own dummy
--       tables from 01_create.sql, not Sentinel tables. RE_* business data is NOT touched.
--    3. makes RULE_FLOW.FACT_TYPE nullable (4.0.0 no longer reads it)
--    4. creates RULE_FLOW_LOOKUP + its sequence and index
--
--  Why delete: 4.0.0 regenerates every builder rule at startup against RULE_FLOW_LOOKUP. The old rules
--  were written for the 3.x context classes; the POC now gets a fresh, 4.0.0-native rule set (05).
--  Approval records already in TREG_* (function 101022) are left alone.
--
--  Plain SQL / PL-SQL - runs in a PL/SQL Developer SQL window or SQL*Plus.
-- =============================================================================

-- ---- 0. guard: stop if this upgrade already ran --------------------------------
DECLARE
    v_count NUMBER;
BEGIN
    SELECT COUNT(*) INTO v_count FROM user_objects
     WHERE object_name IN ('RULE_FLOW_LOOKUP', 'RULE_FLOW_LOOKUP_SEQ',
                           'RULE_FLOW_BAK302', 'RULE_GROUP_BAK302', 'RULE_DEFINITION_BAK302', 'RULE_FIELD_CATALOG_BAK302');
    IF v_count > 0 THEN
        RAISE_APPLICATION_ERROR(-20002, 'Upgrade to 4.0.0 already ran (' || v_count || ' object(s) exist).');
    END IF;
END;
/

-- ---- 1. backup -----------------------------------------------------------------
CREATE TABLE RULE_FLOW_BAK302          AS SELECT * FROM RULE_FLOW;
CREATE TABLE RULE_GROUP_BAK302         AS SELECT * FROM RULE_GROUP;
CREATE TABLE RULE_DEFINITION_BAK302    AS SELECT * FROM RULE_DEFINITION;
CREATE TABLE RULE_FIELD_CATALOG_BAK302 AS SELECT * FROM RULE_FIELD_CATALOG;

-- ---- 2. remove the 3.0.2 rule data (children first) -----------------------------
DELETE FROM RULE_DEFINITION;
DELETE FROM RULE_FIELD_CATALOG;
DELETE FROM RULE_GROUP;
DELETE FROM RULE_FLOW;
COMMIT;

-- ---- 3. FACT_TYPE is not read by 4.0.0 ------------------------------------------
ALTER TABLE RULE_FLOW MODIFY (FACT_TYPE NULL);

-- ---- RULE_FLOW_LOOKUP (rule-engine 4.0.0): how each flow's context map is built --
--  One row = one context key (TARGET_NAME, unique per flow). Either a lookup row
--  (SERVICE_CLASS + METHOD_NAME + PARAM_DTO, called with a DTO copied from the request)
--  or a provided row (PROVIDED_TYPE, value passed in execute(request, Map)).
CREATE TABLE RULE_FLOW_LOOKUP (
    ID            NUMBER(19)    NOT NULL,
    FLOW_ID       NUMBER(19)    NOT NULL,
    SERVICE_CLASS VARCHAR2(500),
    METHOD_NAME   VARCHAR2(200),
    PARAM_DTO     VARCHAR2(500),
    PROVIDED_TYPE VARCHAR2(500),
    TARGET_NAME   VARCHAR2(100) NOT NULL,
    CONSTRAINT PK_RULE_FLOW_LOOKUP PRIMARY KEY (ID),
    CONSTRAINT FK_RULE_FLOW_LOOKUP_FLOW FOREIGN KEY (FLOW_ID) REFERENCES RULE_FLOW (ID),
    CONSTRAINT UK_RULE_FLOW_LOOKUP_TARGET UNIQUE (FLOW_ID, TARGET_NAME),
    CONSTRAINT CK_RULE_FLOW_LOOKUP_KIND CHECK (
        (PROVIDED_TYPE IS NULL AND SERVICE_CLASS IS NOT NULL AND METHOD_NAME IS NOT NULL AND PARAM_DTO IS NOT NULL)
     OR (PROVIDED_TYPE IS NOT NULL AND SERVICE_CLASS IS NULL AND METHOD_NAME IS NULL AND PARAM_DTO IS NULL))
);
CREATE SEQUENCE RULE_FLOW_LOOKUP_SEQ START WITH 1 INCREMENT BY 1 NOCACHE;
CREATE INDEX IX_RULE_FLOW_LOOKUP_FLOW ON RULE_FLOW_LOOKUP (FLOW_ID);

-- ---- check -----------------------------------------------------------------------
SELECT 'RULE_FLOW' t, COUNT(*) n FROM RULE_FLOW
UNION ALL SELECT 'RULE_GROUP', COUNT(*) FROM RULE_GROUP
UNION ALL SELECT 'RULE_DEFINITION', COUNT(*) FROM RULE_DEFINITION
UNION ALL SELECT 'RULE_FIELD_CATALOG', COUNT(*) FROM RULE_FIELD_CATALOG
UNION ALL SELECT 'RULE_FLOW_LOOKUP', COUNT(*) FROM RULE_FLOW_LOOKUP
UNION ALL SELECT 'RULE_DEFINITION_BAK302', COUNT(*) FROM RULE_DEFINITION_BAK302;
