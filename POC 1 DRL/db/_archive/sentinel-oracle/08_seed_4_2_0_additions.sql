-- =============================================================================
--  Rule Engine POC - 4.2.0 scenario rows, added to an EXISTING 4.1 rule seed (Oracle, SENTINEL)
-- =============================================================================
--  Run ONCE, after 07_upgrade_to_4_2_0.sql, on the database that already holds the 4.1 rule seed
--  (05_seed_4_0_0.sql + 06_upgrade_to_4_1_0.sql). A fresh install runs 05_seed_rules.sql instead,
--  which already contains everything below.
--
--  What it adds / changes:
--    1. ACCOUNT_CLOSURE / user  : switch to the overload user(String userId)   (value mode)
--    2. 3 new lookups            : riskProfile(GetProduct, String, String, BigDecimal), fxRates(), emi(BigDecimal, Integer)
--    3. 3 new catalog fields     : riskProfile.score, fxRates.usdCapPerTxn, emi.monthlyInstallment
--    4. 3 new builder rules      : Block high-risk transfer; Block USD above per-transaction cap; Block EMI above 200,000
--  Existing rules, fields and business (RE_*) data are not touched.
--
--  Approval: rows inserted by SQL do not go through maker-checker (same as 05).
-- =============================================================================

-- 1. ACCOUNT_CLOSURE / user: user(GetUser) -> user(String userId)
UPDATE RULE_FLOW_LOOKUP_PARAM
   SET PARAM_TYPE = 'java.lang.String', SOURCE_PROPERTY = 'userId'
 WHERE LOOKUP_ID = (SELECT l.ID FROM RULE_FLOW_LOOKUP l JOIN RULE_FLOW f ON f.ID = l.FLOW_ID WHERE f.FLOW_CODE = 'ACCOUNT_CLOSURE' AND l.TARGET_NAME = 'user')
   AND PARAM_POSITION = 1;

-- 2. new lookups with their parameters
-- TRANSFER_TRANSACTION / riskProfile = riskProfile(GetProduct, String, String, BigDecimal)  -- 4.2: four parameters, DTO + single values mixed; request.userId goes into the parameter named customerId
INSERT INTO RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME) VALUES (RULE_FLOW_LOOKUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'TRANSFER_TRANSACTION'), 'com.example.droolspoc.lookup.RiskLookupService', 'riskProfile', 'riskProfile');
INSERT INTO RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (RULE_FLOW_LOOKUP_PARAM_SEQ.NEXTVAL, (SELECT l.ID FROM RULE_FLOW_LOOKUP l JOIN RULE_FLOW f ON f.ID = l.FLOW_ID WHERE f.FLOW_CODE = 'TRANSFER_TRANSACTION' AND l.TARGET_NAME = 'riskProfile'), 1, 'com.example.droolspoc.lookup.dto.GetProduct', NULL);
INSERT INTO RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (RULE_FLOW_LOOKUP_PARAM_SEQ.NEXTVAL, (SELECT l.ID FROM RULE_FLOW_LOOKUP l JOIN RULE_FLOW f ON f.ID = l.FLOW_ID WHERE f.FLOW_CODE = 'TRANSFER_TRANSACTION' AND l.TARGET_NAME = 'riskProfile'), 2, 'java.lang.String', 'userId');
INSERT INTO RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (RULE_FLOW_LOOKUP_PARAM_SEQ.NEXTVAL, (SELECT l.ID FROM RULE_FLOW_LOOKUP l JOIN RULE_FLOW f ON f.ID = l.FLOW_ID WHERE f.FLOW_CODE = 'TRANSFER_TRANSACTION' AND l.TARGET_NAME = 'riskProfile'), 3, 'java.lang.String', 'channel');
INSERT INTO RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (RULE_FLOW_LOOKUP_PARAM_SEQ.NEXTVAL, (SELECT l.ID FROM RULE_FLOW_LOOKUP l JOIN RULE_FLOW f ON f.ID = l.FLOW_ID WHERE f.FLOW_CODE = 'TRANSFER_TRANSACTION' AND l.TARGET_NAME = 'riskProfile'), 4, 'java.math.BigDecimal', 'amount');
-- TRANSFER_TRANSACTION / fxRates = fxRates()  -- 4.2: no-argument method (no RULE_FLOW_LOOKUP_PARAM rows)
INSERT INTO RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME) VALUES (RULE_FLOW_LOOKUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'TRANSFER_TRANSACTION'), 'com.example.droolspoc.lookup.FxRateLookupService', 'fxRates', 'fxRates');
-- LOAN_APPLICATION / emi = emi(BigDecimal, Integer)  -- 4.2: single values only, no DTO; tenureMonths may be null (Integer)
INSERT INTO RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME) VALUES (RULE_FLOW_LOOKUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'LOAN_APPLICATION'), 'com.example.droolspoc.lookup.EmiLookupService', 'emi', 'emi');
INSERT INTO RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (RULE_FLOW_LOOKUP_PARAM_SEQ.NEXTVAL, (SELECT l.ID FROM RULE_FLOW_LOOKUP l JOIN RULE_FLOW f ON f.ID = l.FLOW_ID WHERE f.FLOW_CODE = 'LOAN_APPLICATION' AND l.TARGET_NAME = 'emi'), 1, 'java.math.BigDecimal', 'amount');
INSERT INTO RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (RULE_FLOW_LOOKUP_PARAM_SEQ.NEXTVAL, (SELECT l.ID FROM RULE_FLOW_LOOKUP l JOIN RULE_FLOW f ON f.ID = l.FLOW_ID WHERE f.FLOW_CODE = 'LOAN_APPLICATION' AND l.TARGET_NAME = 'emi'), 2, 'java.lang.Integer', 'tenureMonths');

-- 3. new catalog fields
INSERT INTO RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES (RULE_FIELD_CATALOG_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'TRANSFER_TRANSACTION'), 'riskProfile.score', 'Risk Score', 'NUMBER', 'riskProfile.score', '> < >= <= ==', NULL);
INSERT INTO RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES (RULE_FIELD_CATALOG_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'TRANSFER_TRANSACTION'), 'fxRates.usdCapPerTxn', 'USD Cap per Transaction', 'NUMBER', 'fxRates.usdCapPerTxn', '> < >= <=', NULL);
INSERT INTO RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES (RULE_FIELD_CATALOG_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'LOAN_APPLICATION'), 'emi.monthlyInstallment', 'Monthly Installment (EMI)', 'NUMBER', 'emi.monthlyInstallment', '> < >= <=', NULL);

-- 4. new builder rules
-- TRANSFER_TRANSACTION.VELOCITY: Block high-risk transfer
INSERT INTO RULE_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_TYPE, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT, RECORD_DT)
VALUES (RULE_DEFINITION_SEQ.NEXTVAL, (SELECT g.ID FROM RULE_GROUP g JOIN RULE_FLOW f ON f.ID = g.FLOW_ID WHERE f.FLOW_CODE = 'TRANSFER_TRANSACTION' AND g.GROUP_CODE = 'VELOCITY'), 'Block high-risk transfer', 'BUILDER',
  TO_CLOB('{"ruleName":"Block high-risk transfer","flow":"TRANSFER_TRANSACTION","agendaGroup":"VELOCITY","salience":30,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"riskProfile.score","operator":">=","value":90}]},"then":{"decision":"block","message":"Blocked: transfer risk score is HIGH"}}'),
  TO_CLOB('// regenerated from SOURCE_JSON at startup'), 1, 'ACTIVE', 1, 'seed', SYSTIMESTAMP, SYSTIMESTAMP);
-- TRANSFER_TRANSACTION.COMPLIANCE: Block USD above per-transaction cap
INSERT INTO RULE_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_TYPE, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT, RECORD_DT)
VALUES (RULE_DEFINITION_SEQ.NEXTVAL, (SELECT g.ID FROM RULE_GROUP g JOIN RULE_FLOW f ON f.ID = g.FLOW_ID WHERE f.FLOW_CODE = 'TRANSFER_TRANSACTION' AND g.GROUP_CODE = 'COMPLIANCE'), 'Block USD above per-transaction cap', 'BUILDER',
  TO_CLOB('{"ruleName":"Block USD above per-transaction cap","flow":"TRANSFER_TRANSACTION","agendaGroup":"COMPLIANCE","salience":30,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"transaction.currency","operator":"==","value":"USD"},{"type":"CONDITION","field":"transaction.amount","operator":">","valueField":"fxRates.usdCapPerTxn"}]},"then":{"decision":"block","message":"Blocked: USD amount above the per-transaction cap"}}'),
  TO_CLOB('// regenerated from SOURCE_JSON at startup'), 1, 'ACTIVE', 1, 'seed', SYSTIMESTAMP, SYSTIMESTAMP);
-- LOAN_APPLICATION.LOAN: Block EMI above 200,000
INSERT INTO RULE_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_TYPE, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT, RECORD_DT)
VALUES (RULE_DEFINITION_SEQ.NEXTVAL, (SELECT g.ID FROM RULE_GROUP g JOIN RULE_FLOW f ON f.ID = g.FLOW_ID WHERE f.FLOW_CODE = 'LOAN_APPLICATION' AND g.GROUP_CODE = 'LOAN'), 'Block EMI above 200,000', 'BUILDER',
  TO_CLOB('{"ruleName":"Block EMI above 200,000","flow":"LOAN_APPLICATION","agendaGroup":"LOAN","salience":30,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"emi.monthlyInstallment","operator":">","value":200000}]},"then":{"decision":"block","message":"Blocked: monthly installment above 200,000"}}'),
  TO_CLOB('// regenerated from SOURCE_JSON at startup'), 1, 'ACTIVE', 1, 'seed', SYSTIMESTAMP, SYSTIMESTAMP);

COMMIT;

-- ---- check -----------------------------------------------------------------------
SELECT f.FLOW_CODE, g.GROUP_CODE, g.ORDER_NO, COUNT(d.ID) AS RULES
  FROM RULE_FLOW f JOIN RULE_GROUP g ON g.FLOW_ID = f.ID LEFT JOIN RULE_DEFINITION d ON d.GROUP_ID = g.ID
 GROUP BY f.FLOW_CODE, g.GROUP_CODE, g.ORDER_NO ORDER BY f.FLOW_CODE, g.ORDER_NO;
SELECT f.FLOW_CODE, l.TARGET_NAME, l.METHOD_NAME, p.PARAM_POSITION, p.PARAM_TYPE, NVL(p.SOURCE_PROPERTY, '(DTO)') AS SOURCE_PROPERTY
  FROM RULE_FLOW_LOOKUP l JOIN RULE_FLOW f ON f.ID = l.FLOW_ID
  LEFT JOIN RULE_FLOW_LOOKUP_PARAM p ON p.LOOKUP_ID = l.ID
 ORDER BY f.FLOW_CODE, l.TARGET_NAME, p.PARAM_POSITION;
SELECT f.FLOW_CODE, p.TARGET_NAME, p.PROVIDED_TYPE
  FROM RULE_FLOW_PROVIDED p JOIN RULE_FLOW f ON f.ID = p.FLOW_ID;

