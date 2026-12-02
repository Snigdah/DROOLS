-- =============================================================================
--  Rule Engine library 3.0.2 -> 4.0.0 upgrade (Oracle). Run once per service schema.
--  After this script: seed RULE_FLOW_LOOKUP rows for every flow and update the
--  builder catalog so every DRL_PATH starts with a TARGET_NAME. The library
--  regenerates all builder rules at startup and refuses to start if an active rule
--  reads a root that has no RULE_FLOW_LOOKUP row.
-- =============================================================================

ALTER TABLE RULE_FLOW MODIFY (FACT_TYPE NULL);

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
