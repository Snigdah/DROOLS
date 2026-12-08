-- =============================================================================
--  Rule Engine POC - rule-engine 4.1.0 seed (Oracle, SENTINEL schema)
-- =============================================================================
--  Run AFTER 01_create.sql + 02_seed.sql (fresh install), or after 04_upgrade_to_4_0_0.sql and
--  06_upgrade_to_4_1_0.sql (upgrade from 3.0.2).
--  Inserts: 3 flows, their groups, RULE_FLOW_LOOKUP + RULE_FLOW_PROVIDED rows, catalog fields and
--  16 builder rules. Generated from one definition together with seed.ps1 - keep both in sync.
--
--  DRL_TEXT is a placeholder: the library regenerates every builder rule from SOURCE_JSON at startup
--  (map form, typed casts, #flow guard) and saves it.
--
--  Scenarios covered
--    TRANSFER  4 services / 5 methods - request data as a lookup (transaction), two methods of one
--              service with the same DTO (user, userBlock), a lookup that may return null (userBlock),
--              a DTO with two copied keys (userLimit), field-to-field compare (amount > userLimit.limit)
--    LOAN      3 services - a lookup reused from another flow (user), a lookup no active rule reads
--              (userBlock -> skipped by rule-engine.lookups.skip-unused)
--    CLOSURE   2 services + a PROVIDED value (settlement, passed by ClosureRuleService)
--    all       COMPLIANCE exists in TRANSFER and CLOSURE - the #flow guard keeps them apart
--
--  Plain SQL - '&' is written as CHR(38) so no tool asks for substitution variables.
-- =============================================================================

-- ---- RULE_FLOW ---------------------------------------------------------------
INSERT INTO RULE_FLOW (ID, FLOW_CODE, REQUEST_CLASS, FACT_TYPE, LABEL, ACTIVE) VALUES (RULE_FLOW_SEQ.NEXTVAL, 'TRANSFER_TRANSACTION', 'com.example.droolspoc.dto.TransactionRequest', NULL, 'Transfer Transaction', 1);
INSERT INTO RULE_FLOW (ID, FLOW_CODE, REQUEST_CLASS, FACT_TYPE, LABEL, ACTIVE) VALUES (RULE_FLOW_SEQ.NEXTVAL, 'LOAN_APPLICATION', 'com.example.droolspoc.dto.LoanRequest', NULL, 'Loan Application', 1);
INSERT INTO RULE_FLOW (ID, FLOW_CODE, REQUEST_CLASS, FACT_TYPE, LABEL, ACTIVE) VALUES (RULE_FLOW_SEQ.NEXTVAL, 'ACCOUNT_CLOSURE', 'com.example.droolspoc.dto.AccountCloseRequest', NULL, 'Account Closure', 1);

-- ---- RULE_GROUP (fired in ORDER_NO order) -------------------------------------
INSERT INTO RULE_GROUP (ID, FLOW_ID, GROUP_CODE, ORDER_NO, ACTIVE, RECORD_DT) VALUES (RULE_GROUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'TRANSFER_TRANSACTION'), 'SECURITY', 1, 1, SYSTIMESTAMP);
INSERT INTO RULE_GROUP (ID, FLOW_ID, GROUP_CODE, ORDER_NO, ACTIVE, RECORD_DT) VALUES (RULE_GROUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'TRANSFER_TRANSACTION'), 'TRANSFER', 2, 1, SYSTIMESTAMP);
INSERT INTO RULE_GROUP (ID, FLOW_ID, GROUP_CODE, ORDER_NO, ACTIVE, RECORD_DT) VALUES (RULE_GROUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'TRANSFER_TRANSACTION'), 'VELOCITY', 3, 1, SYSTIMESTAMP);
INSERT INTO RULE_GROUP (ID, FLOW_ID, GROUP_CODE, ORDER_NO, ACTIVE, RECORD_DT) VALUES (RULE_GROUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'TRANSFER_TRANSACTION'), 'COMPLIANCE', 4, 1, SYSTIMESTAMP);
INSERT INTO RULE_GROUP (ID, FLOW_ID, GROUP_CODE, ORDER_NO, ACTIVE, RECORD_DT) VALUES (RULE_GROUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'LOAN_APPLICATION'), 'SECURITY', 1, 1, SYSTIMESTAMP);
INSERT INTO RULE_GROUP (ID, FLOW_ID, GROUP_CODE, ORDER_NO, ACTIVE, RECORD_DT) VALUES (RULE_GROUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'LOAN_APPLICATION'), 'LOAN', 2, 1, SYSTIMESTAMP);
INSERT INTO RULE_GROUP (ID, FLOW_ID, GROUP_CODE, ORDER_NO, ACTIVE, RECORD_DT) VALUES (RULE_GROUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'ACCOUNT_CLOSURE'), 'SECURITY', 1, 1, SYSTIMESTAMP);
INSERT INTO RULE_GROUP (ID, FLOW_ID, GROUP_CODE, ORDER_NO, ACTIVE, RECORD_DT) VALUES (RULE_GROUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'ACCOUNT_CLOSURE'), 'CLOSURE', 2, 1, SYSTIMESTAMP);
INSERT INTO RULE_GROUP (ID, FLOW_ID, GROUP_CODE, ORDER_NO, ACTIVE, RECORD_DT) VALUES (RULE_GROUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'ACCOUNT_CLOSURE'), 'COMPLIANCE', 3, 1, SYSTIMESTAMP);

-- ---- RULE_FLOW_LOOKUP (methods the library calls) ------------------------------
-- TRANSFER_TRANSACTION / transaction: request data: Transaction filled from the request, returned as-is
INSERT INTO RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, PARAM_DTO, TARGET_NAME) VALUES (RULE_FLOW_LOOKUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'TRANSFER_TRANSACTION'), 'com.example.droolspoc.lookup.TransactionLookupService', 'transaction', 'com.example.droolspoc.model.Transaction', 'transaction');
-- TRANSFER_TRANSACTION / userLimit: DTO with two copied keys (userId, transactionMode)
INSERT INTO RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, PARAM_DTO, TARGET_NAME) VALUES (RULE_FLOW_LOOKUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'TRANSFER_TRANSACTION'), 'com.example.droolspoc.lookup.LimitLookupService', 'userLimit', 'com.example.droolspoc.lookup.dto.GetUserLimit', 'userLimit');
INSERT INTO RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, PARAM_DTO, TARGET_NAME) VALUES (RULE_FLOW_LOOKUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'TRANSFER_TRANSACTION'), 'com.example.droolspoc.lookup.ProductLookupService', 'product', 'com.example.droolspoc.lookup.dto.GetProduct', 'product');
-- TRANSFER_TRANSACTION / user: same service + same DTO as the next row; METHOD_NAME tells them apart
INSERT INTO RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, PARAM_DTO, TARGET_NAME) VALUES (RULE_FLOW_LOOKUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'TRANSFER_TRANSACTION'), 'com.example.droolspoc.lookup.UserLookupService', 'user', 'com.example.droolspoc.lookup.dto.GetUser', 'user');
-- TRANSFER_TRANSACTION / userBlock: returns null when the user is not blocked
INSERT INTO RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, PARAM_DTO, TARGET_NAME) VALUES (RULE_FLOW_LOOKUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'TRANSFER_TRANSACTION'), 'com.example.droolspoc.lookup.UserLookupService', 'userBlock', 'com.example.droolspoc.lookup.dto.GetUser', 'userBlock');
-- LOAN_APPLICATION / loan: request data
INSERT INTO RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, PARAM_DTO, TARGET_NAME) VALUES (RULE_FLOW_LOOKUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'LOAN_APPLICATION'), 'com.example.droolspoc.lookup.LoanLookupService', 'loan', 'com.example.droolspoc.model.Loan', 'loan');
INSERT INTO RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, PARAM_DTO, TARGET_NAME) VALUES (RULE_FLOW_LOOKUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'LOAN_APPLICATION'), 'com.example.droolspoc.lookup.CustomerLookupService', 'customer', 'com.example.droolspoc.lookup.dto.GetCustomer', 'customer');
-- LOAN_APPLICATION / user: the transfer flow's user lookup, registered again for this flow
INSERT INTO RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, PARAM_DTO, TARGET_NAME) VALUES (RULE_FLOW_LOOKUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'LOAN_APPLICATION'), 'com.example.droolspoc.lookup.UserLookupService', 'user', 'com.example.droolspoc.lookup.dto.GetUser', 'user');
-- LOAN_APPLICATION / userBlock: no active loan rule reads it -> skipped (skip-unused)
INSERT INTO RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, PARAM_DTO, TARGET_NAME) VALUES (RULE_FLOW_LOOKUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'LOAN_APPLICATION'), 'com.example.droolspoc.lookup.UserLookupService', 'userBlock', 'com.example.droolspoc.lookup.dto.GetUser', 'userBlock');
INSERT INTO RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, PARAM_DTO, TARGET_NAME) VALUES (RULE_FLOW_LOOKUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'ACCOUNT_CLOSURE'), 'com.example.droolspoc.lookup.AccountLookupService', 'account', 'com.example.droolspoc.lookup.dto.GetAccount', 'account');
INSERT INTO RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, PARAM_DTO, TARGET_NAME) VALUES (RULE_FLOW_LOOKUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'ACCOUNT_CLOSURE'), 'com.example.droolspoc.lookup.UserLookupService', 'user', 'com.example.droolspoc.lookup.dto.GetUser', 'user');

-- ---- RULE_FLOW_PROVIDED (values the caller passes, no method) -------------------
-- ACCOUNT_CLOSURE / settlement: provided row: ClosureRuleService passes it in execute(request, Map)
INSERT INTO RULE_FLOW_PROVIDED (ID, FLOW_ID, TARGET_NAME, PROVIDED_TYPE) VALUES (RULE_FLOW_PROVIDED_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'ACCOUNT_CLOSURE'), 'settlement', 'com.example.droolspoc.model.SettlementQuote');

-- ---- RULE_FIELD_CATALOG (first DRL_PATH segment = a TARGET_NAME) ----------------
INSERT INTO RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES (RULE_FIELD_CATALOG_SEQ.NEXTVAL, NULL, 'user.kycVerified', 'KYC Verified', 'BOOLEAN', 'user.kycVerified', '==', 'Yes (true), No (false)');
INSERT INTO RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES (RULE_FIELD_CATALOG_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'TRANSFER_TRANSACTION'), 'transaction.amount', 'Transaction Amount', 'NUMBER', 'transaction.amount', '> < >= <= ==', NULL);
INSERT INTO RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES (RULE_FIELD_CATALOG_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'TRANSFER_TRANSACTION'), 'transaction.currency', 'Currency', 'ENUM', 'transaction.currency', '== !=', 'BDT, USD, EUR, GBP');
INSERT INTO RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES (RULE_FIELD_CATALOG_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'TRANSFER_TRANSACTION'), 'transaction.channel', 'Channel', 'ENUM', 'transaction.channel', '== !=', 'ATM, POS, ONLINE, BRANCH, AGENT');
INSERT INTO RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES (RULE_FIELD_CATALOG_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'TRANSFER_TRANSACTION'), 'transaction.country', 'Destination Country', 'ENUM', 'transaction.country', '== !=', 'BD, US, UK, AE, SG, OTHER');
INSERT INTO RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES (RULE_FIELD_CATALOG_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'TRANSFER_TRANSACTION'), 'transaction.dailyTxnCount', 'Daily Txn Count', 'NUMBER', 'transaction.dailyTxnCount', '> < >= <= ==', NULL);
INSERT INTO RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES (RULE_FIELD_CATALOG_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'TRANSFER_TRANSACTION'), 'product.drRes', 'Debit Restricted', 'BOOLEAN', 'product.drRes', '==', 'Yes (1), No (0)');
INSERT INTO RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES (RULE_FIELD_CATALOG_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'TRANSFER_TRANSACTION'), 'userLimit.limit', 'User Limit', 'NUMBER', 'userLimit.limit', '> < >= <=', NULL);
INSERT INTO RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES (RULE_FIELD_CATALOG_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'TRANSFER_TRANSACTION'), 'userBlock.blocked', 'User Blocked', 'BOOLEAN', 'userBlock.blocked', '==', 'Yes (true), No (false)');
INSERT INTO RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES (RULE_FIELD_CATALOG_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'LOAN_APPLICATION'), 'loan.amount', 'Loan Amount', 'NUMBER', 'loan.amount', '> < >= <=', NULL);
INSERT INTO RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES (RULE_FIELD_CATALOG_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'LOAN_APPLICATION'), 'customer.creditScore', 'Credit Score', 'NUMBER', 'customer.creditScore', '> < >= <=', NULL);
INSERT INTO RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES (RULE_FIELD_CATALOG_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'ACCOUNT_CLOSURE'), 'account.balance', 'Account Balance', 'NUMBER', 'account.balance', '> < >= <= == !=', NULL);
INSERT INTO RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES (RULE_FIELD_CATALOG_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'ACCOUNT_CLOSURE'), 'account.status', 'Account Status', 'ENUM', 'account.status', '== !=', 'ACTIVE, DORMANT, FROZEN, CLOSED');
INSERT INTO RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES (RULE_FIELD_CATALOG_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'ACCOUNT_CLOSURE'), 'settlement.pendingCharges', 'Pending Settlement Charges', 'NUMBER', 'settlement.pendingCharges', '> < >= <= ==', NULL);

-- ---- RULE_DEFINITION (builder rules; DRL_TEXT regenerated at startup) ----------
-- TRANSFER_TRANSACTION.SECURITY: Block blocked user
INSERT INTO RULE_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_TYPE, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT, RECORD_DT)
VALUES (RULE_DEFINITION_SEQ.NEXTVAL, (SELECT g.ID FROM RULE_GROUP g JOIN RULE_FLOW f ON f.ID = g.FLOW_ID WHERE f.FLOW_CODE = 'TRANSFER_TRANSACTION' AND g.GROUP_CODE = 'SECURITY'), 'Block blocked user', 'BUILDER',
  TO_CLOB('{"ruleName":"Block blocked user","flow":"TRANSFER_TRANSACTION","agendaGroup":"SECURITY","salience":100,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"userBlock.blocked","operator":"==","value":true}]},"then":{"decision":"block","message":"Blocked: user is blocked"}}'),
  TO_CLOB('// regenerated from SOURCE_JSON at startup'), 1, 'ACTIVE', 1, 'seed', SYSTIMESTAMP, SYSTIMESTAMP);
-- TRANSFER_TRANSACTION.SECURITY: Block if KYC not verified
INSERT INTO RULE_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_TYPE, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT, RECORD_DT)
VALUES (RULE_DEFINITION_SEQ.NEXTVAL, (SELECT g.ID FROM RULE_GROUP g JOIN RULE_FLOW f ON f.ID = g.FLOW_ID WHERE f.FLOW_CODE = 'TRANSFER_TRANSACTION' AND g.GROUP_CODE = 'SECURITY'), 'Block if KYC not verified', 'BUILDER',
  TO_CLOB('{"ruleName":"Block if KYC not verified","flow":"TRANSFER_TRANSACTION","agendaGroup":"SECURITY","salience":90,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"user.kycVerified","operator":"==","value":false}]},"then":{"decision":"block","message":"Blocked: KYC not verified"}}'),
  TO_CLOB('// regenerated from SOURCE_JSON at startup'), 1, 'ACTIVE', 1, 'seed', SYSTIMESTAMP, SYSTIMESTAMP);
-- TRANSFER_TRANSACTION.TRANSFER: Block over-limit debit-restricted BDT transaction
INSERT INTO RULE_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_TYPE, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT, RECORD_DT)
VALUES (RULE_DEFINITION_SEQ.NEXTVAL, (SELECT g.ID FROM RULE_GROUP g JOIN RULE_FLOW f ON f.ID = g.FLOW_ID WHERE f.FLOW_CODE = 'TRANSFER_TRANSACTION' AND g.GROUP_CODE = 'TRANSFER'), 'Block over-limit debit-restricted BDT transaction', 'BUILDER',
  TO_CLOB('{"ruleName":"Block over-limit debit-restricted BDT transaction","flow":"TRANSFER_TRANSACTION","agendaGroup":"TRANSFER","salience":10,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"transaction.currency","operator":"==","value":"BDT"},{"type":"CONDITION","field":"product.drRes","operator":"==","value":1},{"type":"CONDITION","field":"transaction.amount","operator":">","valueField":"userLimit.limit"}]},"then":{"decision":"block","message":"Blocked: amount exceeds limit on a debit-restricted BDT account"}}'),
  TO_CLOB('// regenerated from SOURCE_JSON at startup'), 1, 'ACTIVE', 1, 'seed', SYSTIMESTAMP, SYSTIMESTAMP);
-- TRANSFER_TRANSACTION.TRANSFER: High-value or cross-border transfer
INSERT INTO RULE_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_TYPE, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT, RECORD_DT)
VALUES (RULE_DEFINITION_SEQ.NEXTVAL, (SELECT g.ID FROM RULE_GROUP g JOIN RULE_FLOW f ON f.ID = g.FLOW_ID WHERE f.FLOW_CODE = 'TRANSFER_TRANSACTION' AND g.GROUP_CODE = 'TRANSFER'), 'High-value or cross-border transfer', 'BUILDER',
  TO_CLOB('{"ruleName":"High-value or cross-border transfer","flow":"TRANSFER_TRANSACTION","agendaGroup":"TRANSFER","salience":20,"conditionTree":{"type":"GROUP","operator":"OR","children":[{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"transaction.channel","operator":"==","value":"AGENT"},{"type":"CONDITION","field":"transaction.amount","operator":">","value":50000}]},{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"transaction.country","operator":"==","value":"OTHER"},{"type":"CONDITION","field":"transaction.currency","operator":"!=","value":"BDT"}]}]},"then":{"decision":"block","message":"Blocked: high-value agent transfer, or cross-border non-BDT transfer"}}'),
  TO_CLOB('// regenerated from SOURCE_JSON at startup'), 1, 'ACTIVE', 1, 'seed', SYSTIMESTAMP, SYSTIMESTAMP);
-- TRANSFER_TRANSACTION.VELOCITY: Block rapid high-value agent transfers
INSERT INTO RULE_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_TYPE, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT, RECORD_DT)
VALUES (RULE_DEFINITION_SEQ.NEXTVAL, (SELECT g.ID FROM RULE_GROUP g JOIN RULE_FLOW f ON f.ID = g.FLOW_ID WHERE f.FLOW_CODE = 'TRANSFER_TRANSACTION' AND g.GROUP_CODE = 'VELOCITY'), 'Block rapid high-value agent transfers', 'BUILDER',
  TO_CLOB('{"ruleName":"Block rapid high-value agent transfers","flow":"TRANSFER_TRANSACTION","agendaGroup":"VELOCITY","salience":20,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"transaction.channel","operator":"==","value":"AGENT"},{"type":"CONDITION","field":"transaction.amount","operator":">","value":50000},{"type":"CONDITION","field":"transaction.dailyTxnCount","operator":">=","value":5}]},"then":{"decision":"block","message":"Blocked: too many high-value agent transfers today"}}'),
  TO_CLOB('// regenerated from SOURCE_JSON at startup'), 1, 'ACTIVE', 1, 'seed', SYSTIMESTAMP, SYSTIMESTAMP);
-- TRANSFER_TRANSACTION.VELOCITY: Layered channel & geo screen
INSERT INTO RULE_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_TYPE, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT, RECORD_DT)
VALUES (RULE_DEFINITION_SEQ.NEXTVAL, (SELECT g.ID FROM RULE_GROUP g JOIN RULE_FLOW f ON f.ID = g.FLOW_ID WHERE f.FLOW_CODE = 'TRANSFER_TRANSACTION' AND g.GROUP_CODE = 'VELOCITY'), 'Layered channel ' || CHR(38) || ' geo screen', 'BUILDER',
  TO_CLOB('{"ruleName":"Layered channel ' || CHR(38) || ' geo screen","flow":"TRANSFER_TRANSACTION","agendaGroup":"VELOCITY","salience":20,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"transaction.amount","operator":">","value":10000},{"type":"GROUP","operator":"OR","children":[{"type":"CONDITION","field":"transaction.channel","operator":"==","value":"ONLINE"},{"type":"CONDITION","field":"transaction.channel","operator":"==","value":"AGENT"}]}]},{"type":"GROUP","operator":"AND","children":[{"type":"GROUP","operator":"OR","children":[{"type":"CONDITION","field":"transaction.country","operator":"==","value":"US"},{"type":"CONDITION","field":"transaction.country","operator":"==","value":"OTHER"}]},{"type":"CONDITION","field":"transaction.currency","operator":"!=","value":"BDT"}]}]},"then":{"decision":"block","message":"Blocked: layered channel ' || CHR(38) || ' geo screening"}}'),
  TO_CLOB('// regenerated from SOURCE_JSON at startup'), 1, 'ACTIVE', 1, 'seed', SYSTIMESTAMP, SYSTIMESTAMP);
-- TRANSFER_TRANSACTION.COMPLIANCE: Block high-value cross-border non-BDT transfer
INSERT INTO RULE_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_TYPE, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT, RECORD_DT)
VALUES (RULE_DEFINITION_SEQ.NEXTVAL, (SELECT g.ID FROM RULE_GROUP g JOIN RULE_FLOW f ON f.ID = g.FLOW_ID WHERE f.FLOW_CODE = 'TRANSFER_TRANSACTION' AND g.GROUP_CODE = 'COMPLIANCE'), 'Block high-value cross-border non-BDT transfer', 'BUILDER',
  TO_CLOB('{"ruleName":"Block high-value cross-border non-BDT transfer","flow":"TRANSFER_TRANSACTION","agendaGroup":"COMPLIANCE","salience":20,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"transaction.currency","operator":"!=","value":"BDT"},{"type":"CONDITION","field":"transaction.amount","operator":">=","value":100000},{"type":"CONDITION","field":"transaction.country","operator":"==","value":"OTHER"}]},"then":{"decision":"block","message":"Blocked: cross-border high-value transfer needs manual review"}}'),
  TO_CLOB('// regenerated from SOURCE_JSON at startup'), 1, 'ACTIVE', 1, 'seed', SYSTIMESTAMP, SYSTIMESTAMP);
-- TRANSFER_TRANSACTION.COMPLIANCE: Deep-nested compliance check
INSERT INTO RULE_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_TYPE, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT, RECORD_DT)
VALUES (RULE_DEFINITION_SEQ.NEXTVAL, (SELECT g.ID FROM RULE_GROUP g JOIN RULE_FLOW f ON f.ID = g.FLOW_ID WHERE f.FLOW_CODE = 'TRANSFER_TRANSACTION' AND g.GROUP_CODE = 'COMPLIANCE'), 'Deep-nested compliance check', 'BUILDER',
  TO_CLOB('{"ruleName":"Deep-nested compliance check","flow":"TRANSFER_TRANSACTION","agendaGroup":"COMPLIANCE","salience":20,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"GROUP","operator":"OR","children":[{"type":"GROUP","operator":"AND","children":[{"type":"GROUP","operator":"OR","children":[{"type":"CONDITION","field":"transaction.amount","operator":">","value":5000},{"type":"CONDITION","field":"transaction.currency","operator":"==","value":"USD"}]},{"type":"CONDITION","field":"product.drRes","operator":"==","value":1}]},{"type":"CONDITION","field":"transaction.dailyTxnCount","operator":">=","value":10}]},{"type":"GROUP","operator":"OR","children":[{"type":"CONDITION","field":"userLimit.limit","operator":">=","value":100000},{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"transaction.amount","operator":">","valueField":"userLimit.limit"},{"type":"CONDITION","field":"transaction.dailyTxnCount","operator":">=","value":5}]}]}]},"then":{"decision":"block","message":"Blocked: deep-nested compliance condition met"}}'),
  TO_CLOB('// regenerated from SOURCE_JSON at startup'), 1, 'ACTIVE', 1, 'seed', SYSTIMESTAMP, SYSTIMESTAMP);
-- LOAN_APPLICATION.SECURITY: Block if KYC not verified
INSERT INTO RULE_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_TYPE, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT, RECORD_DT)
VALUES (RULE_DEFINITION_SEQ.NEXTVAL, (SELECT g.ID FROM RULE_GROUP g JOIN RULE_FLOW f ON f.ID = g.FLOW_ID WHERE f.FLOW_CODE = 'LOAN_APPLICATION' AND g.GROUP_CODE = 'SECURITY'), 'Block if KYC not verified', 'BUILDER',
  TO_CLOB('{"ruleName":"Block if KYC not verified","flow":"LOAN_APPLICATION","agendaGroup":"SECURITY","salience":90,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"user.kycVerified","operator":"==","value":false}]},"then":{"decision":"block","message":"Blocked: KYC not verified"}}'),
  TO_CLOB('// regenerated from SOURCE_JSON at startup'), 1, 'ACTIVE', 1, 'seed', SYSTIMESTAMP, SYSTIMESTAMP);
-- LOAN_APPLICATION.LOAN: Block loan below credit-score threshold
INSERT INTO RULE_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_TYPE, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT, RECORD_DT)
VALUES (RULE_DEFINITION_SEQ.NEXTVAL, (SELECT g.ID FROM RULE_GROUP g JOIN RULE_FLOW f ON f.ID = g.FLOW_ID WHERE f.FLOW_CODE = 'LOAN_APPLICATION' AND g.GROUP_CODE = 'LOAN'), 'Block loan below credit-score threshold', 'BUILDER',
  TO_CLOB('{"ruleName":"Block loan below credit-score threshold","flow":"LOAN_APPLICATION","agendaGroup":"LOAN","salience":10,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"customer.creditScore","operator":"<","value":600}]},"then":{"decision":"block","message":"Blocked: credit score below 600"}}'),
  TO_CLOB('// regenerated from SOURCE_JSON at startup'), 1, 'ACTIVE', 1, 'seed', SYSTIMESTAMP, SYSTIMESTAMP);
-- LOAN_APPLICATION.LOAN: Block loan above 5,000,000
INSERT INTO RULE_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_TYPE, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT, RECORD_DT)
VALUES (RULE_DEFINITION_SEQ.NEXTVAL, (SELECT g.ID FROM RULE_GROUP g JOIN RULE_FLOW f ON f.ID = g.FLOW_ID WHERE f.FLOW_CODE = 'LOAN_APPLICATION' AND g.GROUP_CODE = 'LOAN'), 'Block loan above 5,000,000', 'BUILDER',
  TO_CLOB('{"ruleName":"Block loan above 5,000,000","flow":"LOAN_APPLICATION","agendaGroup":"LOAN","salience":20,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"loan.amount","operator":">","value":5000000}]},"then":{"decision":"block","message":"Blocked: loan amount above 5,000,000 needs a branch review"}}'),
  TO_CLOB('// regenerated from SOURCE_JSON at startup'), 1, 'ACTIVE', 1, 'seed', SYSTIMESTAMP, SYSTIMESTAMP);
-- ACCOUNT_CLOSURE.SECURITY: Block if KYC not verified
INSERT INTO RULE_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_TYPE, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT, RECORD_DT)
VALUES (RULE_DEFINITION_SEQ.NEXTVAL, (SELECT g.ID FROM RULE_GROUP g JOIN RULE_FLOW f ON f.ID = g.FLOW_ID WHERE f.FLOW_CODE = 'ACCOUNT_CLOSURE' AND g.GROUP_CODE = 'SECURITY'), 'Block if KYC not verified', 'BUILDER',
  TO_CLOB('{"ruleName":"Block if KYC not verified","flow":"ACCOUNT_CLOSURE","agendaGroup":"SECURITY","salience":90,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"user.kycVerified","operator":"==","value":false}]},"then":{"decision":"block","message":"Blocked: KYC not verified"}}'),
  TO_CLOB('// regenerated from SOURCE_JSON at startup'), 1, 'ACTIVE', 1, 'seed', SYSTIMESTAMP, SYSTIMESTAMP);
-- ACCOUNT_CLOSURE.CLOSURE: Block closure with outstanding balance
INSERT INTO RULE_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_TYPE, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT, RECORD_DT)
VALUES (RULE_DEFINITION_SEQ.NEXTVAL, (SELECT g.ID FROM RULE_GROUP g JOIN RULE_FLOW f ON f.ID = g.FLOW_ID WHERE f.FLOW_CODE = 'ACCOUNT_CLOSURE' AND g.GROUP_CODE = 'CLOSURE'), 'Block closure with outstanding balance', 'BUILDER',
  TO_CLOB('{"ruleName":"Block closure with outstanding balance","flow":"ACCOUNT_CLOSURE","agendaGroup":"CLOSURE","salience":10,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"account.balance","operator":">","value":0}]},"then":{"decision":"block","message":"Blocked: account has an outstanding balance"}}'),
  TO_CLOB('// regenerated from SOURCE_JSON at startup'), 1, 'ACTIVE', 1, 'seed', SYSTIMESTAMP, SYSTIMESTAMP);
-- ACCOUNT_CLOSURE.CLOSURE: Block closure with unpaid settlement charges
INSERT INTO RULE_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_TYPE, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT, RECORD_DT)
VALUES (RULE_DEFINITION_SEQ.NEXTVAL, (SELECT g.ID FROM RULE_GROUP g JOIN RULE_FLOW f ON f.ID = g.FLOW_ID WHERE f.FLOW_CODE = 'ACCOUNT_CLOSURE' AND g.GROUP_CODE = 'CLOSURE'), 'Block closure with unpaid settlement charges', 'BUILDER',
  TO_CLOB('{"ruleName":"Block closure with unpaid settlement charges","flow":"ACCOUNT_CLOSURE","agendaGroup":"CLOSURE","salience":20,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"settlement.pendingCharges","operator":">","value":0}]},"then":{"decision":"block","message":"Blocked: early-closure charges must be paid first"}}'),
  TO_CLOB('// regenerated from SOURCE_JSON at startup'), 1, 'ACTIVE', 1, 'seed', SYSTIMESTAMP, SYSTIMESTAMP);
-- ACCOUNT_CLOSURE.COMPLIANCE: Closure compliance - dormant review
INSERT INTO RULE_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_TYPE, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT, RECORD_DT)
VALUES (RULE_DEFINITION_SEQ.NEXTVAL, (SELECT g.ID FROM RULE_GROUP g JOIN RULE_FLOW f ON f.ID = g.FLOW_ID WHERE f.FLOW_CODE = 'ACCOUNT_CLOSURE' AND g.GROUP_CODE = 'COMPLIANCE'), 'Closure compliance - dormant review', 'BUILDER',
  TO_CLOB('{"ruleName":"Closure compliance - dormant review","flow":"ACCOUNT_CLOSURE","agendaGroup":"COMPLIANCE","salience":20,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"account.status","operator":"==","value":"DORMANT"}]},"then":{"decision":"block","message":"Blocked: dormant account closure needs compliance review"}}'),
  TO_CLOB('// regenerated from SOURCE_JSON at startup'), 1, 'ACTIVE', 1, 'seed', SYSTIMESTAMP, SYSTIMESTAMP);
-- ACCOUNT_CLOSURE.COMPLIANCE: Closure compliance - frozen block
INSERT INTO RULE_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_TYPE, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT, RECORD_DT)
VALUES (RULE_DEFINITION_SEQ.NEXTVAL, (SELECT g.ID FROM RULE_GROUP g JOIN RULE_FLOW f ON f.ID = g.FLOW_ID WHERE f.FLOW_CODE = 'ACCOUNT_CLOSURE' AND g.GROUP_CODE = 'COMPLIANCE'), 'Closure compliance - frozen block', 'BUILDER',
  TO_CLOB('{"ruleName":"Closure compliance - frozen block","flow":"ACCOUNT_CLOSURE","agendaGroup":"COMPLIANCE","salience":20,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"account.status","operator":"==","value":"FROZEN"}]},"then":{"decision":"block","message":"Blocked: a frozen account cannot be closed"}}'),
  TO_CLOB('// regenerated from SOURCE_JSON at startup'), 1, 'ACTIVE', 1, 'seed', SYSTIMESTAMP, SYSTIMESTAMP);

COMMIT;

-- ---- check -----------------------------------------------------------------------
SELECT f.FLOW_CODE, g.GROUP_CODE, g.ORDER_NO, COUNT(d.ID) AS RULES
  FROM RULE_FLOW f JOIN RULE_GROUP g ON g.FLOW_ID = f.ID LEFT JOIN RULE_DEFINITION d ON d.GROUP_ID = g.ID
 GROUP BY f.FLOW_CODE, g.GROUP_CODE, g.ORDER_NO ORDER BY f.FLOW_CODE, g.ORDER_NO;
SELECT f.FLOW_CODE, l.TARGET_NAME, l.METHOD_NAME AS SOURCE
  FROM RULE_FLOW_LOOKUP l JOIN RULE_FLOW f ON f.ID = l.FLOW_ID
UNION ALL
SELECT f.FLOW_CODE, p.TARGET_NAME, 'provided: ' || p.PROVIDED_TYPE
  FROM RULE_FLOW_PROVIDED p JOIN RULE_FLOW f ON f.ID = p.FLOW_ID
 ORDER BY 1, 2;
