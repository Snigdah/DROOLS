-- =============================================================================
--  Rule Engine POC - empty the META_RULE_* / DEFN_RULE_* tables (Oracle, SENTINEL) so 05_seed_rules.sql can run again
-- =============================================================================
--  Use it when the rule data got messy while testing (rules edited in the UI, approvals half done)
--  and you want the POC's original rule set back:
--      run_sql.bat 90_clear_rules.sql
--      run_sql.bat 05_seed_rules.sql
--  then restart the POC (or POST /admin/flows/reload).
--
--  Deletes ROWS only - tables, sequences and the RE_* business data stay. Also removes the
--  approval records of function 101022 (rule engine), which would otherwise point at deleted rows.
-- =============================================================================

-- approval records of the rule engine only (function 101022)
DELETE FROM TREG_APPROVAL_TABLES_CLOB
 WHERE SET_ID IN (SELECT SET_ID FROM TREG_APPROVAL WHERE FUNCTION_ID = 101022);
DELETE FROM TREG_APPROVAL_TABLES_VAL
 WHERE SET_ID IN (SELECT SET_ID FROM TREG_APPROVAL WHERE FUNCTION_ID = 101022);
DELETE FROM TREG_APPROVAL_TABLES
 WHERE SET_ID IN (SELECT SET_ID FROM TREG_APPROVAL WHERE FUNCTION_ID = 101022);
DELETE FROM TREG_APPROVAL_QUEUE
 WHERE SET_ID IN (SELECT SET_ID FROM TREG_APPROVAL WHERE FUNCTION_ID = 101022);
DELETE FROM TREG_APPROVAL_DELETE_LOG
 WHERE ROOT_TABLE_NM IN ('DEFN_RULE_GROUP', 'DEFN_RULE_DEFINITION');
DELETE FROM TREG_APPROVAL WHERE FUNCTION_ID = 101022;

-- rule rows, children first
DELETE FROM DEFN_RULE_DEFINITION;
DELETE FROM META_RULE_FIELD_CATALOG;
DELETE FROM META_RULE_FLOW_LOOKUP_PARAM;
DELETE FROM META_RULE_FLOW_LOOKUP;
DELETE FROM META_RULE_FLOW_PROVIDED;
DELETE FROM DEFN_RULE_GROUP;
DELETE FROM META_RULE_FLOW;
COMMIT;

SELECT 'META_RULE_FLOW' AS T, COUNT(*) AS N FROM META_RULE_FLOW
UNION ALL SELECT 'DEFN_RULE_GROUP', COUNT(*) FROM DEFN_RULE_GROUP
UNION ALL SELECT 'DEFN_RULE_DEFINITION', COUNT(*) FROM DEFN_RULE_DEFINITION
UNION ALL SELECT 'META_RULE_FLOW_LOOKUP', COUNT(*) FROM META_RULE_FLOW_LOOKUP
UNION ALL SELECT 'META_RULE_FLOW_LOOKUP_PARAM', COUNT(*) FROM META_RULE_FLOW_LOOKUP_PARAM;
