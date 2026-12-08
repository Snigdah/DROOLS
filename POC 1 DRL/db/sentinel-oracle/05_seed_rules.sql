-- =============================================================================
--  Rule Engine POC - full rule seed for rule-engine 4.2.0 (Oracle, SENTINEL schema)
-- =============================================================================
--  Run on EMPTY rule tables: after 01_create.sql + 02_seed.sql (fresh install), or after
--  90_clear_rules.sql (start the rule data again from scratch).
--  Inserts: 3 flows, their groups, 14 RULE_FLOW_LOOKUP rows with their RULE_FLOW_LOOKUP_PARAM rows,
--  1 RULE_FLOW_PROVIDED row, 18 catalog fields and 21 builder rules.
--  Generated from the same definition as seed.ps1 and test-requests.http - keep them in sync.
--
--  RULE_FLOW_LOOKUP_PARAM: one row per method parameter, PARAM_POSITION 1..n in declaration order.
--    SOURCE_PROPERTY NULL  -> DTO mode   (new PARAM_TYPE, same-named request properties copied)
--    SOURCE_PROPERTY set   -> value mode (that request property is passed as it is)
--
--  DRL_TEXT is a placeholder: the library regenerates every builder rule from SOURCE_JSON at startup.
--
--  Scenarios covered
--    TRANSFER  request data as a lookup (transaction); two methods of one service with the same DTO
--              (user, userBlock); a lookup that may return null (userBlock); a DTO with two copied keys
--              (userLimit); field-to-field compare (amount > userLimit.limit)
--              4.2: riskProfile(GetProduct, String customerId<-userId, String channel, BigDecimal amount)
--                   = DTO + single values mixed, and a parameter whose name differs from the request property;
--                   fxRates() = a no-argument method
--    LOAN      a lookup reused from another flow (user); a lookup no active rule reads (userBlock -> skipped)
--              4.2: emi(BigDecimal amount, Integer tenureMonths) = single values only (null tenure allowed)
--    CLOSURE   a PROVIDED value (settlement, passed by ClosureRuleService)
--              4.2: user(String userId) = an overload of user(GetUser), chosen by PARAM_TYPE
--    all       COMPLIANCE exists in TRANSFER and CLOSURE - the #flow guard keeps them apart
--    4.5.5     LIKE / NOT_LIKE on transaction.remarks (contains / does not contain, case-sensitive)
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

-- ---- RULE_FLOW_LOOKUP + RULE_FLOW_LOOKUP_PARAM (methods the library calls) -------
-- TRANSFER_TRANSACTION / transaction = transaction(Transaction)  -- request data: Transaction filled from the request (DTO mode), returned as-is
INSERT INTO RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME) VALUES (RULE_FLOW_LOOKUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'TRANSFER_TRANSACTION'), 'com.example.droolspoc.lookup.TransactionLookupService', 'transaction', 'transaction');
INSERT INTO RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (RULE_FLOW_LOOKUP_PARAM_SEQ.NEXTVAL, (SELECT l.ID FROM RULE_FLOW_LOOKUP l JOIN RULE_FLOW f ON f.ID = l.FLOW_ID WHERE f.FLOW_CODE = 'TRANSFER_TRANSACTION' AND l.TARGET_NAME = 'transaction'), 1, 'com.example.droolspoc.model.Transaction', NULL);
-- TRANSFER_TRANSACTION / userLimit = userLimit(GetUserLimit)  -- DTO with two copied keys (userId, transactionMode)
INSERT INTO RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME) VALUES (RULE_FLOW_LOOKUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'TRANSFER_TRANSACTION'), 'com.example.droolspoc.lookup.LimitLookupService', 'userLimit', 'userLimit');
INSERT INTO RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (RULE_FLOW_LOOKUP_PARAM_SEQ.NEXTVAL, (SELECT l.ID FROM RULE_FLOW_LOOKUP l JOIN RULE_FLOW f ON f.ID = l.FLOW_ID WHERE f.FLOW_CODE = 'TRANSFER_TRANSACTION' AND l.TARGET_NAME = 'userLimit'), 1, 'com.example.droolspoc.lookup.dto.GetUserLimit', NULL);
-- TRANSFER_TRANSACTION / product = product(GetProduct)
INSERT INTO RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME) VALUES (RULE_FLOW_LOOKUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'TRANSFER_TRANSACTION'), 'com.example.droolspoc.lookup.ProductLookupService', 'product', 'product');
INSERT INTO RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (RULE_FLOW_LOOKUP_PARAM_SEQ.NEXTVAL, (SELECT l.ID FROM RULE_FLOW_LOOKUP l JOIN RULE_FLOW f ON f.ID = l.FLOW_ID WHERE f.FLOW_CODE = 'TRANSFER_TRANSACTION' AND l.TARGET_NAME = 'product'), 1, 'com.example.droolspoc.lookup.dto.GetProduct', NULL);
-- TRANSFER_TRANSACTION / user = user(GetUser)  -- same service + same DTO as the next row; METHOD_NAME tells them apart
INSERT INTO RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME) VALUES (RULE_FLOW_LOOKUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'TRANSFER_TRANSACTION'), 'com.example.droolspoc.lookup.UserLookupService', 'user', 'user');
INSERT INTO RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (RULE_FLOW_LOOKUP_PARAM_SEQ.NEXTVAL, (SELECT l.ID FROM RULE_FLOW_LOOKUP l JOIN RULE_FLOW f ON f.ID = l.FLOW_ID WHERE f.FLOW_CODE = 'TRANSFER_TRANSACTION' AND l.TARGET_NAME = 'user'), 1, 'com.example.droolspoc.lookup.dto.GetUser', NULL);
-- TRANSFER_TRANSACTION / userBlock = userBlock(GetUser)  -- returns null when the user is not blocked
INSERT INTO RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME) VALUES (RULE_FLOW_LOOKUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'TRANSFER_TRANSACTION'), 'com.example.droolspoc.lookup.UserLookupService', 'userBlock', 'userBlock');
INSERT INTO RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (RULE_FLOW_LOOKUP_PARAM_SEQ.NEXTVAL, (SELECT l.ID FROM RULE_FLOW_LOOKUP l JOIN RULE_FLOW f ON f.ID = l.FLOW_ID WHERE f.FLOW_CODE = 'TRANSFER_TRANSACTION' AND l.TARGET_NAME = 'userBlock'), 1, 'com.example.droolspoc.lookup.dto.GetUser', NULL);
-- TRANSFER_TRANSACTION / riskProfile = riskProfile(GetProduct, String, String, BigDecimal)  -- 4.2: four parameters, DTO + single values mixed; request.userId goes into the parameter named customerId
INSERT INTO RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME) VALUES (RULE_FLOW_LOOKUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'TRANSFER_TRANSACTION'), 'com.example.droolspoc.lookup.RiskLookupService', 'riskProfile', 'riskProfile');
INSERT INTO RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (RULE_FLOW_LOOKUP_PARAM_SEQ.NEXTVAL, (SELECT l.ID FROM RULE_FLOW_LOOKUP l JOIN RULE_FLOW f ON f.ID = l.FLOW_ID WHERE f.FLOW_CODE = 'TRANSFER_TRANSACTION' AND l.TARGET_NAME = 'riskProfile'), 1, 'com.example.droolspoc.lookup.dto.GetProduct', NULL);
INSERT INTO RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (RULE_FLOW_LOOKUP_PARAM_SEQ.NEXTVAL, (SELECT l.ID FROM RULE_FLOW_LOOKUP l JOIN RULE_FLOW f ON f.ID = l.FLOW_ID WHERE f.FLOW_CODE = 'TRANSFER_TRANSACTION' AND l.TARGET_NAME = 'riskProfile'), 2, 'java.lang.String', 'userId');
INSERT INTO RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (RULE_FLOW_LOOKUP_PARAM_SEQ.NEXTVAL, (SELECT l.ID FROM RULE_FLOW_LOOKUP l JOIN RULE_FLOW f ON f.ID = l.FLOW_ID WHERE f.FLOW_CODE = 'TRANSFER_TRANSACTION' AND l.TARGET_NAME = 'riskProfile'), 3, 'java.lang.String', 'channel');
INSERT INTO RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (RULE_FLOW_LOOKUP_PARAM_SEQ.NEXTVAL, (SELECT l.ID FROM RULE_FLOW_LOOKUP l JOIN RULE_FLOW f ON f.ID = l.FLOW_ID WHERE f.FLOW_CODE = 'TRANSFER_TRANSACTION' AND l.TARGET_NAME = 'riskProfile'), 4, 'java.math.BigDecimal', 'amount');
-- TRANSFER_TRANSACTION / fxRates = fxRates()  -- 4.2: no-argument method (no RULE_FLOW_LOOKUP_PARAM rows)
INSERT INTO RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME) VALUES (RULE_FLOW_LOOKUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'TRANSFER_TRANSACTION'), 'com.example.droolspoc.lookup.FxRateLookupService', 'fxRates', 'fxRates');
-- LOAN_APPLICATION / loan = loan(Loan)  -- request data
INSERT INTO RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME) VALUES (RULE_FLOW_LOOKUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'LOAN_APPLICATION'), 'com.example.droolspoc.lookup.LoanLookupService', 'loan', 'loan');
INSERT INTO RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (RULE_FLOW_LOOKUP_PARAM_SEQ.NEXTVAL, (SELECT l.ID FROM RULE_FLOW_LOOKUP l JOIN RULE_FLOW f ON f.ID = l.FLOW_ID WHERE f.FLOW_CODE = 'LOAN_APPLICATION' AND l.TARGET_NAME = 'loan'), 1, 'com.example.droolspoc.model.Loan', NULL);
-- LOAN_APPLICATION / customer = customer(GetCustomer)
INSERT INTO RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME) VALUES (RULE_FLOW_LOOKUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'LOAN_APPLICATION'), 'com.example.droolspoc.lookup.CustomerLookupService', 'customer', 'customer');
INSERT INTO RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (RULE_FLOW_LOOKUP_PARAM_SEQ.NEXTVAL, (SELECT l.ID FROM RULE_FLOW_LOOKUP l JOIN RULE_FLOW f ON f.ID = l.FLOW_ID WHERE f.FLOW_CODE = 'LOAN_APPLICATION' AND l.TARGET_NAME = 'customer'), 1, 'com.example.droolspoc.lookup.dto.GetCustomer', NULL);
-- LOAN_APPLICATION / user = user(GetUser)  -- the transfer flow's user lookup, registered again for this flow
INSERT INTO RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME) VALUES (RULE_FLOW_LOOKUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'LOAN_APPLICATION'), 'com.example.droolspoc.lookup.UserLookupService', 'user', 'user');
INSERT INTO RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (RULE_FLOW_LOOKUP_PARAM_SEQ.NEXTVAL, (SELECT l.ID FROM RULE_FLOW_LOOKUP l JOIN RULE_FLOW f ON f.ID = l.FLOW_ID WHERE f.FLOW_CODE = 'LOAN_APPLICATION' AND l.TARGET_NAME = 'user'), 1, 'com.example.droolspoc.lookup.dto.GetUser', NULL);
-- LOAN_APPLICATION / userBlock = userBlock(GetUser)  -- no active loan rule reads it -> skipped (skip-unused)
INSERT INTO RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME) VALUES (RULE_FLOW_LOOKUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'LOAN_APPLICATION'), 'com.example.droolspoc.lookup.UserLookupService', 'userBlock', 'userBlock');
INSERT INTO RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (RULE_FLOW_LOOKUP_PARAM_SEQ.NEXTVAL, (SELECT l.ID FROM RULE_FLOW_LOOKUP l JOIN RULE_FLOW f ON f.ID = l.FLOW_ID WHERE f.FLOW_CODE = 'LOAN_APPLICATION' AND l.TARGET_NAME = 'userBlock'), 1, 'com.example.droolspoc.lookup.dto.GetUser', NULL);
-- LOAN_APPLICATION / emi = emi(BigDecimal, Integer)  -- 4.2: single values only, no DTO; tenureMonths may be null (Integer)
INSERT INTO RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME) VALUES (RULE_FLOW_LOOKUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'LOAN_APPLICATION'), 'com.example.droolspoc.lookup.EmiLookupService', 'emi', 'emi');
INSERT INTO RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (RULE_FLOW_LOOKUP_PARAM_SEQ.NEXTVAL, (SELECT l.ID FROM RULE_FLOW_LOOKUP l JOIN RULE_FLOW f ON f.ID = l.FLOW_ID WHERE f.FLOW_CODE = 'LOAN_APPLICATION' AND l.TARGET_NAME = 'emi'), 1, 'java.math.BigDecimal', 'amount');
INSERT INTO RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (RULE_FLOW_LOOKUP_PARAM_SEQ.NEXTVAL, (SELECT l.ID FROM RULE_FLOW_LOOKUP l JOIN RULE_FLOW f ON f.ID = l.FLOW_ID WHERE f.FLOW_CODE = 'LOAN_APPLICATION' AND l.TARGET_NAME = 'emi'), 2, 'java.lang.Integer', 'tenureMonths');
-- ACCOUNT_CLOSURE / account = account(GetAccount)
INSERT INTO RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME) VALUES (RULE_FLOW_LOOKUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'ACCOUNT_CLOSURE'), 'com.example.droolspoc.lookup.AccountLookupService', 'account', 'account');
INSERT INTO RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (RULE_FLOW_LOOKUP_PARAM_SEQ.NEXTVAL, (SELECT l.ID FROM RULE_FLOW_LOOKUP l JOIN RULE_FLOW f ON f.ID = l.FLOW_ID WHERE f.FLOW_CODE = 'ACCOUNT_CLOSURE' AND l.TARGET_NAME = 'account'), 1, 'com.example.droolspoc.lookup.dto.GetAccount', NULL);
-- ACCOUNT_CLOSURE / user = user(String)  -- 4.2: overload user(String) - same method name as user(GetUser), told apart by PARAM_TYPE
INSERT INTO RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME) VALUES (RULE_FLOW_LOOKUP_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'ACCOUNT_CLOSURE'), 'com.example.droolspoc.lookup.UserLookupService', 'user', 'user');
INSERT INTO RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (RULE_FLOW_LOOKUP_PARAM_SEQ.NEXTVAL, (SELECT l.ID FROM RULE_FLOW_LOOKUP l JOIN RULE_FLOW f ON f.ID = l.FLOW_ID WHERE f.FLOW_CODE = 'ACCOUNT_CLOSURE' AND l.TARGET_NAME = 'user'), 1, 'java.lang.String', 'userId');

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
INSERT INTO RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES (RULE_FIELD_CATALOG_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'TRANSFER_TRANSACTION'), 'riskProfile.score', 'Risk Score', 'NUMBER', 'riskProfile.score', '> < >= <= ==', NULL);
INSERT INTO RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES (RULE_FIELD_CATALOG_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'TRANSFER_TRANSACTION'), 'fxRates.usdCapPerTxn', 'USD Cap per Transaction', 'NUMBER', 'fxRates.usdCapPerTxn', '> < >= <=', NULL);
INSERT INTO RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES (RULE_FIELD_CATALOG_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'TRANSFER_TRANSACTION'), 'transaction.remarks', 'Remarks', 'STRING', 'transaction.remarks', '== != LIKE NOT_LIKE', NULL);
INSERT INTO RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES (RULE_FIELD_CATALOG_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'LOAN_APPLICATION'), 'loan.amount', 'Loan Amount', 'NUMBER', 'loan.amount', '> < >= <=', NULL);
INSERT INTO RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES (RULE_FIELD_CATALOG_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'LOAN_APPLICATION'), 'customer.creditScore', 'Credit Score', 'NUMBER', 'customer.creditScore', '> < >= <=', NULL);
INSERT INTO RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES (RULE_FIELD_CATALOG_SEQ.NEXTVAL, (SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = 'LOAN_APPLICATION'), 'emi.monthlyInstallment', 'Monthly Installment (EMI)', 'NUMBER', 'emi.monthlyInstallment', '> < >= <=', NULL);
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
-- TRANSFER_TRANSACTION.VELOCITY: Block high-risk transfer
INSERT INTO RULE_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_TYPE, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT, RECORD_DT)
VALUES (RULE_DEFINITION_SEQ.NEXTVAL, (SELECT g.ID FROM RULE_GROUP g JOIN RULE_FLOW f ON f.ID = g.FLOW_ID WHERE f.FLOW_CODE = 'TRANSFER_TRANSACTION' AND g.GROUP_CODE = 'VELOCITY'), 'Block high-risk transfer', 'BUILDER',
  TO_CLOB('{"ruleName":"Block high-risk transfer","flow":"TRANSFER_TRANSACTION","agendaGroup":"VELOCITY","salience":30,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"riskProfile.score","operator":">=","value":90}]},"then":{"decision":"block","message":"Blocked: transfer risk score is HIGH"}}'),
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
-- TRANSFER_TRANSACTION.COMPLIANCE: Block USD above per-transaction cap
INSERT INTO RULE_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_TYPE, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT, RECORD_DT)
VALUES (RULE_DEFINITION_SEQ.NEXTVAL, (SELECT g.ID FROM RULE_GROUP g JOIN RULE_FLOW f ON f.ID = g.FLOW_ID WHERE f.FLOW_CODE = 'TRANSFER_TRANSACTION' AND g.GROUP_CODE = 'COMPLIANCE'), 'Block USD above per-transaction cap', 'BUILDER',
  TO_CLOB('{"ruleName":"Block USD above per-transaction cap","flow":"TRANSFER_TRANSACTION","agendaGroup":"COMPLIANCE","salience":30,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"transaction.currency","operator":"==","value":"USD"},{"type":"CONDITION","field":"transaction.amount","operator":">","valueField":"fxRates.usdCapPerTxn"}]},"then":{"decision":"block","message":"Blocked: USD amount above the per-transaction cap"}}'),
  TO_CLOB('// regenerated from SOURCE_JSON at startup'), 1, 'ACTIVE', 1, 'seed', SYSTIMESTAMP, SYSTIMESTAMP);
-- TRANSFER_TRANSACTION.COMPLIANCE: Block gift transfer
INSERT INTO RULE_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_TYPE, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT, RECORD_DT)
VALUES (RULE_DEFINITION_SEQ.NEXTVAL, (SELECT g.ID FROM RULE_GROUP g JOIN RULE_FLOW f ON f.ID = g.FLOW_ID WHERE f.FLOW_CODE = 'TRANSFER_TRANSACTION' AND g.GROUP_CODE = 'COMPLIANCE'), 'Block gift transfer', 'BUILDER',
  TO_CLOB('{"ruleName":"Block gift transfer","flow":"TRANSFER_TRANSACTION","agendaGroup":"COMPLIANCE","salience":15,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"transaction.remarks","operator":"LIKE","value":"gift"}]},"then":{"decision":"block","message":"Blocked: gift transfers need a compliance review"}}'),
  TO_CLOB('// regenerated from SOURCE_JSON at startup'), 1, 'ACTIVE', 1, 'seed', SYSTIMESTAMP, SYSTIMESTAMP);
-- TRANSFER_TRANSACTION.COMPLIANCE: Agent transfer needs an invoice number
INSERT INTO RULE_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_TYPE, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT, RECORD_DT)
VALUES (RULE_DEFINITION_SEQ.NEXTVAL, (SELECT g.ID FROM RULE_GROUP g JOIN RULE_FLOW f ON f.ID = g.FLOW_ID WHERE f.FLOW_CODE = 'TRANSFER_TRANSACTION' AND g.GROUP_CODE = 'COMPLIANCE'), 'Agent transfer needs an invoice number', 'BUILDER',
  TO_CLOB('{"ruleName":"Agent transfer needs an invoice number","flow":"TRANSFER_TRANSACTION","agendaGroup":"COMPLIANCE","salience":10,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"transaction.channel","operator":"==","value":"AGENT"},{"type":"CONDITION","field":"transaction.remarks","operator":"NOT_LIKE","value":"INV-"}]},"then":{"decision":"block","message":"Blocked: agent transfer remarks must contain an invoice number (INV-...)"}}'),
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
-- LOAN_APPLICATION.LOAN: Block EMI above 200,000
INSERT INTO RULE_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_TYPE, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT, RECORD_DT)
VALUES (RULE_DEFINITION_SEQ.NEXTVAL, (SELECT g.ID FROM RULE_GROUP g JOIN RULE_FLOW f ON f.ID = g.FLOW_ID WHERE f.FLOW_CODE = 'LOAN_APPLICATION' AND g.GROUP_CODE = 'LOAN'), 'Block EMI above 200,000', 'BUILDER',
  TO_CLOB('{"ruleName":"Block EMI above 200,000","flow":"LOAN_APPLICATION","agendaGroup":"LOAN","salience":30,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"emi.monthlyInstallment","operator":">","value":200000}]},"then":{"decision":"block","message":"Blocked: monthly installment above 200,000"}}'),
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
SELECT f.FLOW_CODE, l.TARGET_NAME, l.METHOD_NAME, p.PARAM_POSITION, p.PARAM_TYPE, NVL(p.SOURCE_PROPERTY, '(DTO)') AS SOURCE_PROPERTY
  FROM RULE_FLOW_LOOKUP l JOIN RULE_FLOW f ON f.ID = l.FLOW_ID
  LEFT JOIN RULE_FLOW_LOOKUP_PARAM p ON p.LOOKUP_ID = l.ID
 ORDER BY f.FLOW_CODE, l.TARGET_NAME, p.PARAM_POSITION;
SELECT f.FLOW_CODE, p.TARGET_NAME, p.PROVIDED_TYPE
  FROM RULE_FLOW_PROVIDED p JOIN RULE_FLOW f ON f.ID = p.FLOW_ID;

