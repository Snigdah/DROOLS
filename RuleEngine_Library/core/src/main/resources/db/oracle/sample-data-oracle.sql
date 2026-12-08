-- =============================================================================
--  Rule Engine library 5.0.0 - SAMPLE / DEMO data (Oracle)
-- =============================================================================
--  A small example: two flows (transfer and
--  loan), their agenda groups, lookup rows, a provided row, catalog fields and three builder rules.
--  Classes use the demo package com.leads.transfer. Run AFTER schema-oracle.sql.
--
--  NOT production data. Each service ships its own seed script with its own classes.
--  Every class named in META_RULE_FLOW_LOOKUP must exist in the service, or the library
--  refuses to start (it lists every invalid row).
--
--  DRL_TEXT of builder rules: the library regenerates it from SOURCE_JSON at startup,
--  so a placeholder is enough here.
-- =============================================================================
SET DEFINE OFF;
SET SQLBLANKLINES ON;

-- ---- META_RULE_FLOW --------------------------------------------------------------
INSERT INTO META_RULE_FLOW (ID, FLOW_CODE, REQUEST_CLASS, LABEL, ACTIVE) VALUES
    (1, 'TRANSFER_TRANSACTION', 'com.leads.transfer.dto.TransactionRequest', 'Transfer Transaction', 1);
INSERT INTO META_RULE_FLOW (ID, FLOW_CODE, REQUEST_CLASS, LABEL, ACTIVE) VALUES
    (2, 'LOAN_APPLICATION', 'com.leads.transfer.dto.LoanRequest', 'Loan Application', 1);

-- ---- DEFN_RULE_GROUP -------------------------------------------------------------
INSERT INTO DEFN_RULE_GROUP (ID, FLOW_ID, GROUP_CODE, ORDER_NO, ACTIVE) VALUES (1, NULL, 'COMMON', 1, 1);
INSERT INTO DEFN_RULE_GROUP (ID, FLOW_ID, GROUP_CODE, ORDER_NO, ACTIVE) VALUES (2, 1, 'TRANSFER', 2, 1);
INSERT INTO DEFN_RULE_GROUP (ID, FLOW_ID, GROUP_CODE, ORDER_NO, ACTIVE) VALUES (3, 1, 'COMPLIANCE', 3, 1);
INSERT INTO DEFN_RULE_GROUP (ID, FLOW_ID, GROUP_CODE, ORDER_NO, ACTIVE) VALUES (4, 2, 'LOAN', 2, 1);

-- ---- META_RULE_FLOW_LOOKUP : how each flow's context map is built -----------------
--  Rows 5/6: one service, two methods returning the same type, kept apart by TARGET_NAME.
--  Rows 2/7: one service, two methods taking the same DTO, kept apart by METHOD_NAME.
--  Rows 2/9: the same lookup used by two flows - one row per flow.
INSERT INTO META_RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME) VALUES
    (1, 1, 'com.leads.transfer.lookup.TransactionLookupService', 'transaction', 'transaction');
INSERT INTO META_RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME) VALUES
    (2, 1, 'com.leads.transfer.lookup.UserLookupService', 'user', 'user');
INSERT INTO META_RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME) VALUES
    (3, 1, 'com.leads.transfer.lookup.LimitLookupService', 'userLimit', 'userLimit');
INSERT INTO META_RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME) VALUES
    (4, 1, 'com.leads.transfer.lookup.ProductLookupService', 'product', 'product');
INSERT INTO META_RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME) VALUES
    (5, 1, 'com.leads.transfer.lookup.AccountLookupService', 'sourceAccount', 'sourceAccount');
INSERT INTO META_RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME) VALUES
    (6, 1, 'com.leads.transfer.lookup.AccountLookupService', 'destinationAccount', 'destinationAccount');
INSERT INTO META_RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME) VALUES
    (7, 1, 'com.leads.transfer.lookup.UserLookupService', 'userKyc', 'userKyc');
INSERT INTO META_RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME) VALUES
    (8, 2, 'com.leads.transfer.lookup.LoanLookupService', 'loan', 'loan');
INSERT INTO META_RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME) VALUES
    (9, 2, 'com.leads.transfer.lookup.UserLookupService', 'user', 'user');
INSERT INTO META_RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME) VALUES
    (10, 2, 'com.leads.transfer.lookup.CustomerLookupService', 'customer', 'customer');
--  Row 11: a method with two simple parameters and no DTO: fee(String currency, BigDecimal amount).
INSERT INTO META_RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME) VALUES
    (11, 1, 'com.leads.transfer.lookup.FeeLookupService', 'fee', 'fee');

-- ---- META_RULE_FLOW_LOOKUP_PARAM : the parameters of each lookup method -----
--  SOURCE_PROPERTY NULL = DTO mode (new PARAM_TYPE, same-named request properties copied).
--  SOURCE_PROPERTY set  = value mode (that request property's value is passed as it is).
INSERT INTO META_RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (1, 1, 1, 'com.leads.transfer.lookup.dto.Transaction', NULL);
INSERT INTO META_RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (2, 2, 1, 'com.leads.transfer.lookup.dto.GetUser', NULL);
INSERT INTO META_RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (3, 3, 1, 'com.leads.transfer.lookup.dto.GetUserLimit', NULL);
INSERT INTO META_RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (4, 4, 1, 'com.leads.transfer.lookup.dto.GetProduct', NULL);
INSERT INTO META_RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (5, 5, 1, 'com.leads.transfer.lookup.dto.GetSourceAccount', NULL);
INSERT INTO META_RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (6, 6, 1, 'com.leads.transfer.lookup.dto.GetDestinationAccount', NULL);
INSERT INTO META_RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (7, 7, 1, 'com.leads.transfer.lookup.dto.GetUser', NULL);
INSERT INTO META_RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (8, 8, 1, 'com.leads.transfer.lookup.dto.Loan', NULL);
INSERT INTO META_RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (9, 9, 1, 'com.leads.transfer.lookup.dto.GetUser', NULL);
INSERT INTO META_RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (10, 10, 1, 'com.leads.transfer.lookup.dto.GetCustomer', NULL);
INSERT INTO META_RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (11, 11, 1, 'java.lang.String', 'currency');
INSERT INTO META_RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (12, 11, 2, 'java.math.BigDecimal', 'amount');

-- ---- META_RULE_FLOW_PROVIDED : values the caller passes (no method) --------------
--  The transfer service computes an FxQuote and calls execute(request, Map.of("fxQuote", quote)).
INSERT INTO META_RULE_FLOW_PROVIDED (ID, FLOW_ID, TARGET_NAME, PROVIDED_TYPE) VALUES
    (1, 1, 'fxQuote', 'com.leads.transfer.pricing.FxQuote');

-- ---- META_RULE_FIELD_CATALOG : first DRL_PATH segment = a TARGET_NAME of the flow --
INSERT INTO META_RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES
    (1, NULL, 'user.kycVerified', 'KYC Verified', 'BOOLEAN', 'user!.kycVerified', '==', 'Yes (true), No (false)');
INSERT INTO META_RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES
    (2, 1, 'transaction.amount', 'Transaction Amount', 'NUMBER', 'transaction.amount', '>,<,>=,<=,==', NULL);
INSERT INTO META_RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES
    (3, 1, 'transaction.currency', 'Currency', 'ENUM', 'transaction.currency', '==,!=', 'BDT,USD,EUR,GBP');
INSERT INTO META_RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES
    (4, 1, 'userLimit.limit', 'User Limit', 'NUMBER', 'userLimit!.limit', '>,<,>=,<=', NULL);
INSERT INTO META_RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES
    (5, 1, 'product.drRes', 'Debit Restricted', 'BOOLEAN', 'product!.drRes', '==', 'Yes (1), No (0)');
INSERT INTO META_RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES
    (6, 1, 'sourceAccount.balance', 'Source Balance', 'NUMBER', 'sourceAccount!.balance', '>,<,>=,<=', NULL);
INSERT INTO META_RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES
    (7, 1, 'destinationAccount.status', 'Destination Status', 'ENUM', 'destinationAccount!.status', '==,!=', 'ACTIVE,FROZEN,CLOSED');
INSERT INTO META_RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES
    (8, 2, 'customer.creditScore', 'Credit Score', 'NUMBER', 'customer!.creditScore', '>,<,>=,<=', NULL);
INSERT INTO META_RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES
    (9, 2, 'loan.amount', 'Loan Amount', 'NUMBER', 'loan.amount', '>,<,>=,<=', NULL);
INSERT INTO META_RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES
    (10, 1, 'fxQuote.spread', 'FX Spread', 'NUMBER', 'fxQuote!.spread', '>,<,>=,<=', NULL);

-- ---- DEFN_RULE_DEFINITION : builder rules (DRL_TEXT regenerated at startup) -------
INSERT INTO DEFN_RULE_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT)
VALUES (10, 2, 'Block over-limit debit-restricted BDT transaction',
'{"ruleName":"Block over-limit debit-restricted BDT transaction","flow":"TRANSFER_TRANSACTION","agendaGroup":"TRANSFER","salience":10,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"transaction.currency","operator":"==","value":"BDT"},{"type":"CONDITION","field":"product.drRes","operator":"==","value":1},{"type":"CONDITION","field":"transaction.amount","operator":">","valueField":"userLimit.limit"}]},"then":{"decision":"block","message":"Blocked: amount exceeds limit on a debit-restricted BDT account"}}',
'// regenerated from SOURCE_JSON at startup', 1, 'ACTIVE', 1, 'system', SYSTIMESTAMP);

INSERT INTO DEFN_RULE_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT)
VALUES (11, 3, 'Block transfer to a frozen account',
'{"ruleName":"Block transfer to a frozen account","flow":"TRANSFER_TRANSACTION","agendaGroup":"COMPLIANCE","salience":10,"conditionTree":{"type":"CONDITION","field":"destinationAccount.status","operator":"==","value":"FROZEN"},"then":{"decision":"block","message":"Blocked: destination account is frozen"}}',
'// regenerated from SOURCE_JSON at startup', 1, 'ACTIVE', 1, 'system', SYSTIMESTAMP);

INSERT INTO DEFN_RULE_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT)
VALUES (12, 4, 'Block loan below credit-score threshold',
'{"ruleName":"Block loan below credit-score threshold","flow":"LOAN_APPLICATION","agendaGroup":"LOAN","salience":10,"conditionTree":{"type":"CONDITION","field":"customer.creditScore","operator":"<","value":600},"then":{"decision":"block","message":"Blocked: credit score below 600"}}',
'// regenerated from SOURCE_JSON at startup', 1, 'ACTIVE', 1, 'system', SYSTIMESTAMP);

-- move the sequences past the explicit ids above
DROP SEQUENCE META_RULE_FLOW_SEQ;          CREATE SEQUENCE META_RULE_FLOW_SEQ          START WITH 100 INCREMENT BY 1 NOCACHE;
DROP SEQUENCE DEFN_RULE_GROUP_SEQ;         CREATE SEQUENCE DEFN_RULE_GROUP_SEQ         START WITH 100 INCREMENT BY 1 NOCACHE;
DROP SEQUENCE META_RULE_FLOW_LOOKUP_SEQ;   CREATE SEQUENCE META_RULE_FLOW_LOOKUP_SEQ   START WITH 100 INCREMENT BY 1 NOCACHE;
DROP SEQUENCE META_RULE_FLOW_LOOKUP_PARAM_SEQ; CREATE SEQUENCE META_RULE_FLOW_LOOKUP_PARAM_SEQ START WITH 100 INCREMENT BY 1 NOCACHE;
DROP SEQUENCE META_RULE_FLOW_PROVIDED_SEQ; CREATE SEQUENCE META_RULE_FLOW_PROVIDED_SEQ START WITH 100 INCREMENT BY 1 NOCACHE;
DROP SEQUENCE META_RULE_FIELD_CATALOG_SEQ; CREATE SEQUENCE META_RULE_FIELD_CATALOG_SEQ START WITH 100 INCREMENT BY 1 NOCACHE;
DROP SEQUENCE DEFN_RULE_DEFINITION_SEQ;    CREATE SEQUENCE DEFN_RULE_DEFINITION_SEQ    START WITH 100 INCREMENT BY 1 NOCACHE;

COMMIT;
