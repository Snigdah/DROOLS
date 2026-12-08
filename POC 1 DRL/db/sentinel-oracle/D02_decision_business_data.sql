-- =============================================================================
--  Rule Engine POC - business rows for the decision flows (Oracle, SENTINEL schema)
-- =============================================================================
--  Adds to the existing RE_* data of 02_seed.sql (users USER-001..004, accounts ACC-900..903):
--    ACC-910  balance   250,000  ACTIVE   - everyday account (withdrawals, deposits)
--    ACC-911  balance 5,000,000  ACTIVE   - large balance (large cash, large deposit)
--    ACC-912  balance   500,000  DORMANT  - dormant source account (deposit compliance)
--  and the changeboard selector row of the decision engine's approval function 101027.
--
--  Safe to re-run: MERGE inserts only what is missing. Removed again by D99_decision_drop.sql.
--  Terminal cash, channel limits, today's withdrawals and the deposit products live in the POC's Java
--  services (VaultService, ChannelLimitLookupService, WithdrawalUsageLookupService, DepositQuoteLookupService).
-- =============================================================================

MERGE INTO RE_ACCOUNT a
USING (SELECT 'ACC-910' AS ACCOUNT_NO, 250000 AS BALANCE, 'ACTIVE' AS STATUS FROM DUAL) s
   ON (a.ACCOUNT_NO = s.ACCOUNT_NO)
 WHEN NOT MATCHED THEN INSERT (ID, ACCOUNT_NO, BALANCE, STATUS) VALUES (RE_ACCOUNT_SEQ.NEXTVAL, s.ACCOUNT_NO, s.BALANCE, s.STATUS);

MERGE INTO RE_ACCOUNT a
USING (SELECT 'ACC-911' AS ACCOUNT_NO, 5000000 AS BALANCE, 'ACTIVE' AS STATUS FROM DUAL) s
   ON (a.ACCOUNT_NO = s.ACCOUNT_NO)
 WHEN NOT MATCHED THEN INSERT (ID, ACCOUNT_NO, BALANCE, STATUS) VALUES (RE_ACCOUNT_SEQ.NEXTVAL, s.ACCOUNT_NO, s.BALANCE, s.STATUS);

MERGE INTO RE_ACCOUNT a
USING (SELECT 'ACC-912' AS ACCOUNT_NO, 500000 AS BALANCE, 'DORMANT' AS STATUS FROM DUAL) s
   ON (a.ACCOUNT_NO = s.ACCOUNT_NO)
 WHEN NOT MATCHED THEN INSERT (ID, ACCOUNT_NO, BALANCE, STATUS) VALUES (RE_ACCOUNT_SEQ.NEXTVAL, s.ACCOUNT_NO, s.BALANCE, s.STATUS);

-- approval behaviour for function 101027 (decision engine), same as 101022 for the rule engine:
--   EXECUTE_STATUS = 1            -> final approval applies the change to the DEFN_DECISION_* tables
--   IS_ASYNC_POST_APP_PROCESS = 0 -> no inbox messages
MERGE INTO META_FUNCTION_SELECTOR_MAP m
USING (SELECT 101027 AS FUNCTION_ID FROM DUAL) s
   ON (m.FUNCTION_ID = s.FUNCTION_ID)
 WHEN NOT MATCHED THEN INSERT (FUNCTION_ID, FUNCTION_NAME, SELECTOR, EXECUTE_STATUS, IS_ASYNC_POST_APP_PROCESS)
      VALUES (101027, 'Decision Engine Changes', 'decision-engine', 1, 0);

COMMIT;

SELECT ACCOUNT_NO, BALANCE, STATUS FROM RE_ACCOUNT ORDER BY ACCOUNT_NO;
