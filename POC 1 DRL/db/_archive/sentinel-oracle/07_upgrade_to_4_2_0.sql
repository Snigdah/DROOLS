-- =============================================================================
--  Rule Engine POC - upgrade the rule tables from rule-engine 4.1 to 4.2.0 (Oracle, SENTINEL)
-- =============================================================================
--  Same as the library's db/oracle/V4_2_0__rule_flow_lookup_param.sql. Run ONCE, before the POC
--  starts on rule-engine 4.2.0 (the 4.2.0 library refuses to start without RULE_FLOW_LOOKUP_PARAM).
--
--  A lookup method may now have any number of parameters. They move out of the single column
--  RULE_FLOW_LOOKUP.PARAM_DTO into the child table RULE_FLOW_LOOKUP_PARAM. Every existing lookup
--  becomes one parameter row (position 1, PARAM_TYPE = the old PARAM_DTO, SOURCE_PROPERTY NULL =
--  DTO mode), so all 4.1 lookups behave exactly as before.
--
--  Then run 08_seed_4_2_0_additions.sql for the POC's new 4.2 scenarios.
-- =============================================================================

-- 1. the new child table
CREATE TABLE RULE_FLOW_LOOKUP_PARAM (
    ID              NUMBER(19)    NOT NULL,
    LOOKUP_ID       NUMBER(19)    NOT NULL,
    PARAM_POSITION  NUMBER(3)     NOT NULL,
    PARAM_TYPE      VARCHAR2(500) NOT NULL,
    SOURCE_PROPERTY VARCHAR2(100),
    CONSTRAINT PK_RULE_FLOW_LOOKUP_PARAM PRIMARY KEY (ID),
    CONSTRAINT FK_RULE_FLOW_LOOKUP_PARAM FOREIGN KEY (LOOKUP_ID) REFERENCES RULE_FLOW_LOOKUP (ID) ON DELETE CASCADE,
    CONSTRAINT UK_RULE_FLOW_LOOKUP_PARAM_POS UNIQUE (LOOKUP_ID, PARAM_POSITION),
    CONSTRAINT CK_RULE_FLOW_LOOKUP_PARAM_POS CHECK (PARAM_POSITION >= 1)
);
CREATE SEQUENCE RULE_FLOW_LOOKUP_PARAM_SEQ START WITH 1 INCREMENT BY 1 NOCACHE;

-- 2. one DTO-mode parameter per existing lookup
INSERT INTO RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY)
SELECT RULE_FLOW_LOOKUP_PARAM_SEQ.NEXTVAL, ID, 1, PARAM_DTO, NULL
  FROM RULE_FLOW_LOOKUP
 WHERE PARAM_DTO IS NOT NULL;
COMMIT;

-- 3. the old column is no longer read
ALTER TABLE RULE_FLOW_LOOKUP DROP COLUMN PARAM_DTO;

-- check: both counts must be equal (every lookup has exactly one parameter row)
SELECT 'RULE_FLOW_LOOKUP' AS T, COUNT(*) AS N FROM RULE_FLOW_LOOKUP
UNION ALL SELECT 'RULE_FLOW_LOOKUP_PARAM', COUNT(*) FROM RULE_FLOW_LOOKUP_PARAM;
