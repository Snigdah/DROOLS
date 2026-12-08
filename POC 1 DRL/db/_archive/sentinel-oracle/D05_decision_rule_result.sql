-- =============================================================================
--  Rule Engine POC - decision rules return values (rule-engine 4.5.0 / 4.5.2) - Oracle, SENTINEL schema
-- =============================================================================
--  One column for return-based decision rules:
--    DEFN_DECISION_DEFINITION.RESULT_ID - the ONE result key a rule returns its value into.
--                                    FK -> META_DECISION_FLOW_RESULT, indexed (IX_DEFN_DEC_DEFINITION_RESULT).
--  4.5.2: a key may have several rules (older versions, alternatives) but only ONE active rule - the library
--  checks that on save, on activation, on approval and at startup. So there is no UNIQUE any more: this script
--  drops UK_DEFN_DEC_DEFINITION_RESULT when a 4.5.0 / 4.5.1 run created it.
--  A key no active rule gives a value to is null in the result (no default value).
--
--  Run from CMD (after D04):
--      cd /d "D:\RULE_ENGINE_UPDATE\POC 1 DRL\db\sentinel-oracle" && run_sql.bat D05_decision_rule_result.sql
--  decision_setup.bat runs it too. Safe to re-run: the column, FK and index are added only when missing, and the
--  old UNIQUE is dropped only when present.
--  Rule-engine 4.4.1 ignores the column (unmapped columns are not read), so it can run before the library
--  update.
-- =============================================================================

DECLARE
    v_count NUMBER;

    PROCEDURE run_if(p_missing BOOLEAN, p_sql VARCHAR2) IS
    BEGIN
        IF p_missing THEN
            EXECUTE IMMEDIATE p_sql;
        END IF;
    END;

    FUNCTION no_column(p_table VARCHAR2, p_column VARCHAR2) RETURN BOOLEAN IS
        n NUMBER;
    BEGIN
        SELECT COUNT(*) INTO n FROM user_tab_columns WHERE table_name = p_table AND column_name = p_column;
        RETURN n = 0;
    END;

    FUNCTION no_constraint(p_name VARCHAR2) RETURN BOOLEAN IS
        n NUMBER;
    BEGIN
        SELECT COUNT(*) INTO n FROM user_constraints WHERE constraint_name = p_name;
        RETURN n = 0;
    END;

    FUNCTION no_index(p_name VARCHAR2) RETURN BOOLEAN IS
        n NUMBER;
    BEGIN
        SELECT COUNT(*) INTO n FROM user_indexes WHERE index_name = p_name;
        RETURN n = 0;
    END;
BEGIN
    SELECT COUNT(*) INTO v_count FROM user_tables WHERE table_name = 'META_DECISION_FLOW_RESULT';
    IF v_count = 0 THEN
        RAISE_APPLICATION_ERROR(-20013, 'META_DECISION_FLOW_RESULT does not exist. Run D04_decision_flow_result.sql first.');
    END IF;

    run_if(no_column('DEFN_DECISION_DEFINITION', 'RESULT_ID'),
           'ALTER TABLE DEFN_DECISION_DEFINITION ADD (RESULT_ID NUMBER(19))');
    run_if(no_constraint('FK_DEFN_DEC_DEFINITION_RESULT'),
           'ALTER TABLE DEFN_DECISION_DEFINITION ADD CONSTRAINT FK_DEFN_DEC_DEFINITION_RESULT '
           || 'FOREIGN KEY (RESULT_ID) REFERENCES META_DECISION_FLOW_RESULT (ID)');
    -- 4.5.2: several rules per key (one active) - the old one-rule-per-key UNIQUE goes, with its index
    run_if(NOT no_constraint('UK_DEFN_DEC_DEFINITION_RESULT'),
           'ALTER TABLE DEFN_DECISION_DEFINITION DROP CONSTRAINT UK_DEFN_DEC_DEFINITION_RESULT DROP INDEX');
    run_if(no_index('UK_DEFN_DEC_DEFINITION_RESULT') AND no_index('IX_DEFN_DEC_DEFINITION_RESULT'),
           'CREATE INDEX IX_DEFN_DEC_DEFINITION_RESULT ON DEFN_DECISION_DEFINITION (RESULT_ID)');
END;
/

SELECT TABLE_NAME, COLUMN_NAME, DATA_TYPE, DATA_LENGTH, NULLABLE
  FROM USER_TAB_COLUMNS
 WHERE TABLE_NAME = 'DEFN_DECISION_DEFINITION' AND COLUMN_NAME = 'RESULT_ID';

SELECT CONSTRAINT_NAME, CONSTRAINT_TYPE, TABLE_NAME
  FROM USER_CONSTRAINTS
 WHERE CONSTRAINT_NAME IN ('FK_DEFN_DEC_DEFINITION_RESULT', 'UK_DEFN_DEC_DEFINITION_RESULT');   -- 4.5.2: only the FK

SELECT INDEX_NAME, UNIQUENESS
  FROM USER_INDEXES
 WHERE TABLE_NAME = 'DEFN_DECISION_DEFINITION' AND INDEX_NAME IN ('IX_DEFN_DEC_DEFINITION_RESULT', 'UK_DEFN_DEC_DEFINITION_RESULT');
