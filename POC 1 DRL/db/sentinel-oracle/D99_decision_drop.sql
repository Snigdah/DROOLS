-- =============================================================================
--  Rule Engine POC - REMOVE everything the decision setup created (Oracle, SENTINEL schema)
-- =============================================================================
--  Undoes D01 to D04: the eight decision engine tables and sequences, the accounts ACC-910..912,
--  the selector row of function 101027 and the approval records of function 101027.
--  The rule engine (META_RULE_* / DEFN_RULE_*), the other RE_* rows and Sentinel's own rows are not touched.
--  Safe to re-run: missing objects are skipped.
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
 WHERE ROOT_TABLE_NM IN ('DEFN_DECISION_GROUP', 'DEFN_DECISION_DEFINITION');
DELETE FROM TREG_APPROVAL WHERE FUNCTION_ID = 101027;

DELETE FROM META_FUNCTION_SELECTOR_MAP WHERE FUNCTION_ID = 101027;
DELETE FROM RE_ACCOUNT WHERE ACCOUNT_NO IN ('ACC-910', 'ACC-911', 'ACC-912');
COMMIT;

BEGIN
    FOR t IN (SELECT column_value AS name FROM TABLE(sys.odcivarchar2list(
                  'META_DECISION_FLOW_PROVIDED', 'META_DECISION_FLOW_LOOKUP_PARAM', 'META_DECISION_FLOW_LOOKUP', 'DEFN_DECISION_DEFINITION',
                  'META_DECISION_FLOW_RESULT', 'META_DECISION_FIELD_CATALOG', 'DEFN_DECISION_GROUP', 'META_DECISION_FLOW')))   -- children first (FKs)
    LOOP
        BEGIN
            EXECUTE IMMEDIATE 'DROP TABLE ' || t.name || ' PURGE';
            DBMS_OUTPUT.PUT_LINE('dropped table ' || t.name);
        EXCEPTION WHEN OTHERS THEN
            IF SQLCODE != -942 THEN RAISE; END IF;   -- ORA-00942: already gone
        END;
    END LOOP;

    FOR s IN (SELECT column_value AS name FROM TABLE(sys.odcivarchar2list(
                  'META_DECISION_FLOW_SEQ', 'DEFN_DECISION_GROUP_SEQ', 'DEFN_DECISION_DEFINITION_SEQ', 'META_DECISION_FIELD_CATALOG_SEQ',
                  'META_DECISION_FLOW_LOOKUP_SEQ', 'META_DECISION_FLOW_LOOKUP_PARAM_SEQ', 'META_DECISION_FLOW_PROVIDED_SEQ',
                  'META_DECISION_FLOW_RESULT_SEQ')))
    LOOP
        BEGIN
            EXECUTE IMMEDIATE 'DROP SEQUENCE ' || s.name;
            DBMS_OUTPUT.PUT_LINE('dropped sequence ' || s.name);
        EXCEPTION WHEN OTHERS THEN
            IF SQLCODE != -2289 THEN RAISE; END IF;  -- ORA-02289: already gone
        END;
    END LOOP;
END;
/
