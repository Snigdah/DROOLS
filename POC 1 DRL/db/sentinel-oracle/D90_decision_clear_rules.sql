-- =============================================================================
--  Rule Engine POC - empty the DECISION_* tables (Oracle, SENTINEL) so D03_decision_seed_rules.sql can run again
-- =============================================================================
--  Use it when the decision rule data got messy while testing:
--      run_sql.bat D90_decision_clear_rules.sql
--      run_sql.bat D03_decision_seed_rules.sql
--      run_sql.bat D04_decision_flow_result.sql
--  then restart the POC (or POST /admin/decision/flows/reload).
--
--  Deletes ROWS only - tables, sequences, RULE_* and RE_* data stay. Also removes the approval records of
--  function 101027 (decision engine), which would otherwise point at deleted rows.
-- =============================================================================

DELETE FROM TREG_APPROVAL_TABLES_CLOB
 WHERE SET_ID IN (SELECT SET_ID FROM TREG_APPROVAL WHERE FUNCTION_ID = 101027);
DELETE FROM TREG_APPROVAL_TABLES_VAL
 WHERE SET_ID IN (SELECT SET_ID FROM TREG_APPROVAL WHERE FUNCTION_ID = 101027);
DELETE FROM TREG_APPROVAL_TABLES
 WHERE SET_ID IN (SELECT SET_ID FROM TREG_APPROVAL WHERE FUNCTION_ID = 101027);
DELETE FROM TREG_APPROVAL_QUEUE
 WHERE SET_ID IN (SELECT SET_ID FROM TREG_APPROVAL WHERE FUNCTION_ID = 101027);
DELETE FROM TREG_APPROVAL_DELETE_LOG
 WHERE ROOT_TABLE_NM IN ('DECISION_GROUP', 'DECISION_DEFINITION');
DELETE FROM TREG_APPROVAL WHERE FUNCTION_ID = 101027;

DELETE FROM DECISION_DEFINITION;
DELETE FROM DECISION_FIELD_CATALOG;
DELETE FROM DECISION_FLOW_LOOKUP_PARAM;
DELETE FROM DECISION_FLOW_LOOKUP;
DELETE FROM DECISION_FLOW_PROVIDED;
DELETE FROM DECISION_GROUP;
COMMIT;

-- DECISION_FLOW_RESULT (4.4.1) points at DECISION_FLOW: empty it first (skipped when the table is not there yet)
BEGIN
    EXECUTE IMMEDIATE 'DELETE FROM DECISION_FLOW_RESULT';
EXCEPTION WHEN OTHERS THEN
    IF SQLCODE != -942 THEN RAISE; END IF;   -- ORA-00942: table not created yet
END;
/

DELETE FROM DECISION_FLOW;
COMMIT;

SELECT 'DECISION_FLOW' AS T, COUNT(*) AS N FROM DECISION_FLOW
UNION ALL SELECT 'DECISION_GROUP', COUNT(*) FROM DECISION_GROUP
UNION ALL SELECT 'DECISION_DEFINITION', COUNT(*) FROM DECISION_DEFINITION
UNION ALL SELECT 'DECISION_FLOW_LOOKUP', COUNT(*) FROM DECISION_FLOW_LOOKUP
UNION ALL SELECT 'DECISION_FLOW_LOOKUP_PARAM', COUNT(*) FROM DECISION_FLOW_LOOKUP_PARAM;
