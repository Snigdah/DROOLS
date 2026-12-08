--  ARCHIVED one-time script for a pre-5.0.0 database (KMF's own sentinel DB). Not part of a fresh setup.
--  Run from db\sentinel-oracle:  run_sql.bat ..\_archive\sentinel-oracle\10_upgrade_to_5_0_0.sql
-- =============================================================================
--  Rule Engine library 5.0.0 - rename the rule-engine and decision-engine tables (Oracle)
-- =============================================================================
--  5.0.0 naming:
--    META_  tables the developer fills with a seed script (flows, field catalog, lookups,
--           lookup parameters, provided values, decision result keys)
--    DEFN_  tables filled at runtime by rule admins through the builder / approval (groups, rules)
--  Sequences, constraints and indexes get the same prefix, e.g.
--    RULE_FLOW -> META_RULE_FLOW, RULE_FLOW_SEQ -> META_RULE_FLOW_SEQ, PK_RULE_FLOW -> PK_META_RULE_FLOW
--    RULE_GROUP -> DEFN_RULE_GROUP, FK_RULE_DEF_GROUP -> FK_DEFN_RULE_DEF_GROUP
--
--  WHEN: once per service schema, with the service STOPPED, before it starts on rule-engine 5.0.0.
--        (A 5.0.0 service started on the old names fails at startup with ddl-auto none/validate -
--        and with ddl-auto update it would create NEW EMPTY tables: run this script first.)
--  NEEDS: a 4.2.x - 4.5.x schema, Oracle 12.2 or later
--        (some names are longer than 30 characters). The first block checks this and changes nothing
--        if the database cannot take long names.
--  DATA: kept. ALTER TABLE ... RENAME keeps every row, id, foreign key and grant; sequences keep
--        their current value. Views or synonyms of your own that name the old tables must be
--        recreated.
--  SAFE TO RE-RUN: an object is renamed only when the old name exists and the new one does not;
--        if both exist the script stops before renaming anything.
--  APPROVALS: changeboard stores table names in TREG_APPROVAL_TABLES.TABLE_NM (and
--        TREG_APPROVAL_DELETE_LOG.ROOT_TABLE_NM). Block 3 renames those values too, so pending and
--        past approval sets of rules and groups keep working. If the TREG_* tables live in another
--        schema, run block 3 there.
--  Block 4 drops SOURCE_TYPE and FACT_TYPE (columns only, rows kept).
--  Decision engine: renamed only if its tables exist (services that never enabled it skip it).
-- =============================================================================

-- ---- 1. Oracle can take names longer than 30 characters? ------------------------------
DECLARE
    v_name CONSTANT VARCHAR2(40) := 'RE5_LONG_IDENTIFIER_PROBE_SEQ_00000';   -- 35 characters
BEGIN
    IF DBMS_DB_VERSION.VERSION < 12 OR (DBMS_DB_VERSION.VERSION = 12 AND DBMS_DB_VERSION.RELEASE < 2) THEN
        RAISE_APPLICATION_ERROR(-20501, 'Oracle ' || DBMS_DB_VERSION.VERSION || '.' || DBMS_DB_VERSION.RELEASE
            || ': rule-engine 5.0.0 needs Oracle 12.2 or later (table and sequence names longer than 30 characters). Nothing was changed.');
    END IF;
    BEGIN
        EXECUTE IMMEDIATE 'CREATE SEQUENCE ' || v_name;
    EXCEPTION
        WHEN OTHERS THEN
            IF SQLCODE = -972 THEN
                RAISE_APPLICATION_ERROR(-20502, 'This database does not accept names longer than 30 characters '
                    || '(parameter COMPATIBLE is below 12.2). Ask the DBA to raise COMPATIBLE, then run again. Nothing was changed.');
            ELSIF SQLCODE <> -955 THEN
                RAISE;
            END IF;
    END;
    EXECUTE IMMEDIATE 'DROP SEQUENCE ' || v_name;
END;
/

-- ---- 2. Rename tables, sequences, constraints and indexes ------------------------------
DECLARE
    v_tables    SYS.ODCIVARCHAR2LIST := SYS.ODCIVARCHAR2LIST('RULE_FLOW', 'META_RULE_FLOW',
        'RULE_GROUP', 'DEFN_RULE_GROUP',
        'RULE_DEFINITION', 'DEFN_RULE_DEFINITION',
        'RULE_FIELD_CATALOG', 'META_RULE_FIELD_CATALOG',
        'RULE_FLOW_LOOKUP', 'META_RULE_FLOW_LOOKUP',
        'RULE_FLOW_LOOKUP_PARAM', 'META_RULE_FLOW_LOOKUP_PARAM',
        'RULE_FLOW_PROVIDED', 'META_RULE_FLOW_PROVIDED',
        'DECISION_FLOW', 'META_DECISION_FLOW',
        'DECISION_GROUP', 'DEFN_DECISION_GROUP',
        'DECISION_DEFINITION', 'DEFN_DECISION_DEFINITION',
        'DECISION_FIELD_CATALOG', 'META_DECISION_FIELD_CATALOG',
        'DECISION_FLOW_LOOKUP', 'META_DECISION_FLOW_LOOKUP',
        'DECISION_FLOW_LOOKUP_PARAM', 'META_DECISION_FLOW_LOOKUP_PARAM',
        'DECISION_FLOW_PROVIDED', 'META_DECISION_FLOW_PROVIDED',
        'DECISION_FLOW_RESULT', 'META_DECISION_FLOW_RESULT') ;
    v_sequences SYS.ODCIVARCHAR2LIST := SYS.ODCIVARCHAR2LIST('RULE_FLOW_SEQ', 'META_RULE_FLOW_SEQ',
        'RULE_GROUP_SEQ', 'DEFN_RULE_GROUP_SEQ',
        'RULE_DEFINITION_SEQ', 'DEFN_RULE_DEFINITION_SEQ',
        'RULE_FIELD_CATALOG_SEQ', 'META_RULE_FIELD_CATALOG_SEQ',
        'RULE_FLOW_LOOKUP_SEQ', 'META_RULE_FLOW_LOOKUP_SEQ',
        'RULE_FLOW_LOOKUP_PARAM_SEQ', 'META_RULE_FLOW_LOOKUP_PARAM_SEQ',
        'RULE_FLOW_PROVIDED_SEQ', 'META_RULE_FLOW_PROVIDED_SEQ',
        'DECISION_FLOW_SEQ', 'META_DECISION_FLOW_SEQ',
        'DECISION_GROUP_SEQ', 'DEFN_DECISION_GROUP_SEQ',
        'DECISION_DEFINITION_SEQ', 'DEFN_DECISION_DEFINITION_SEQ',
        'DECISION_FIELD_CATALOG_SEQ', 'META_DECISION_FIELD_CATALOG_SEQ',
        'DECISION_FLOW_LOOKUP_SEQ', 'META_DECISION_FLOW_LOOKUP_SEQ',
        'DECISION_FLOW_LOOKUP_PARAM_SEQ', 'META_DECISION_FLOW_LOOKUP_PARAM_SEQ',
        'DECISION_FLOW_PROVIDED_SEQ', 'META_DECISION_FLOW_PROVIDED_SEQ',
        'DECISION_FLOW_RESULT_SEQ', 'META_DECISION_FLOW_RESULT_SEQ') ;
    v_names     SYS.ODCIVARCHAR2LIST := SYS.ODCIVARCHAR2LIST('CK_DEC_DEFINITION_ACTIVE', 'CK_DEFN_DEC_DEFINITION_ACTIVE',
        'CK_DEC_DEFINITION_SRC', 'CK_DEFN_DEC_DEFINITION_SRC',
        'CK_DEC_FIELD_TYPE', 'CK_META_DEC_FIELD_TYPE',
        'CK_DEC_FLOW_ACTIVE', 'CK_META_DEC_FLOW_ACTIVE',
        'CK_DEC_FLOW_LOOKUP_PARAM_POS', 'CK_META_DEC_FLOW_LOOKUP_PARAM_POS',
        'CK_DEC_FLOW_RESULT_TYPE', 'CK_META_DEC_FLOW_RESULT_TYPE',
        'CK_DEC_GROUP_ACTIVE', 'CK_DEFN_DEC_GROUP_ACTIVE',
        'CK_RULE_DEFINITION_ACTIVE', 'CK_DEFN_RULE_DEFINITION_ACTIVE',
        'CK_RULE_DEFINITION_SRC', 'CK_DEFN_RULE_DEFINITION_SRC',
        'CK_RULE_FIELD_TYPE', 'CK_META_RULE_FIELD_TYPE',
        'CK_RULE_FLOW_ACTIVE', 'CK_META_RULE_FLOW_ACTIVE',
        'CK_RULE_FLOW_LOOKUP_PARAM_POS', 'CK_META_RULE_FLOW_LOOKUP_PARAM_POS',
        'CK_RULE_GROUP_ACTIVE', 'CK_DEFN_RULE_GROUP_ACTIVE',
        'FK_DEC_DEFINITION_RESULT', 'FK_DEFN_DEC_DEFINITION_RESULT',
        'FK_DEC_DEF_GROUP', 'FK_DEFN_DEC_DEF_GROUP',
        'FK_DEC_FIELD_FLOW', 'FK_META_DEC_FIELD_FLOW',
        'FK_DEC_FLOW_LOOKUP_FLOW', 'FK_META_DEC_FLOW_LOOKUP_FLOW',
        'FK_DEC_FLOW_LOOKUP_PARAM', 'FK_META_DEC_FLOW_LOOKUP_PARAM',
        'FK_DEC_FLOW_PROVIDED_FLOW', 'FK_META_DEC_FLOW_PROVIDED_FLOW',
        'FK_DEC_FLOW_RESULT_FLOW', 'FK_META_DEC_FLOW_RESULT_FLOW',
        'FK_DEC_GROUP_FLOW', 'FK_DEFN_DEC_GROUP_FLOW',
        'FK_RULE_DEF_GROUP', 'FK_DEFN_RULE_DEF_GROUP',
        'FK_RULE_FIELD_FLOW', 'FK_META_RULE_FIELD_FLOW',
        'FK_RULE_FLOW_LOOKUP_FLOW', 'FK_META_RULE_FLOW_LOOKUP_FLOW',
        'FK_RULE_FLOW_LOOKUP_PARAM', 'FK_META_RULE_FLOW_LOOKUP_PARAM',
        'FK_RULE_FLOW_PROVIDED_FLOW', 'FK_META_RULE_FLOW_PROVIDED_FLOW',
        'FK_RULE_GROUP_FLOW', 'FK_DEFN_RULE_GROUP_FLOW',
        'IX_DEC_DEFINITION_GROUP', 'IX_DEFN_DEC_DEFINITION_GROUP',
        'IX_DEC_DEFINITION_RESULT', 'IX_DEFN_DEC_DEFINITION_RESULT',
        'IX_DEC_FIELD_FLOW', 'IX_META_DEC_FIELD_FLOW',
        'IX_DEC_FLOW_LOOKUP_FLOW', 'IX_META_DEC_FLOW_LOOKUP_FLOW',
        'IX_DEC_FLOW_PROVIDED_FLOW', 'IX_META_DEC_FLOW_PROVIDED_FLOW',
        'IX_DEC_GROUP_FLOW', 'IX_DEFN_DEC_GROUP_FLOW',
        'IX_RULE_DEFINITION_GROUP', 'IX_DEFN_RULE_DEFINITION_GROUP',
        'IX_RULE_FIELD_FLOW', 'IX_META_RULE_FIELD_FLOW',
        'IX_RULE_FLOW_LOOKUP_FLOW', 'IX_META_RULE_FLOW_LOOKUP_FLOW',
        'IX_RULE_FLOW_PROVIDED_FLOW', 'IX_META_RULE_FLOW_PROVIDED_FLOW',
        'IX_RULE_GROUP_FLOW', 'IX_DEFN_RULE_GROUP_FLOW',
        'PK_DEC_DEFINITION', 'PK_DEFN_DEC_DEFINITION',
        'PK_DEC_FIELD_CATALOG', 'PK_META_DEC_FIELD_CATALOG',
        'PK_DEC_FLOW', 'PK_META_DEC_FLOW',
        'PK_DEC_FLOW_LOOKUP', 'PK_META_DEC_FLOW_LOOKUP',
        'PK_DEC_FLOW_LOOKUP_PARAM', 'PK_META_DEC_FLOW_LOOKUP_PARAM',
        'PK_DEC_FLOW_PROVIDED', 'PK_META_DEC_FLOW_PROVIDED',
        'PK_DEC_FLOW_RESULT', 'PK_META_DEC_FLOW_RESULT',
        'PK_DEC_GROUP', 'PK_DEFN_DEC_GROUP',
        'PK_RULE_DEFINITION', 'PK_DEFN_RULE_DEFINITION',
        'PK_RULE_FIELD_CATALOG', 'PK_META_RULE_FIELD_CATALOG',
        'PK_RULE_FLOW', 'PK_META_RULE_FLOW',
        'PK_RULE_FLOW_LOOKUP', 'PK_META_RULE_FLOW_LOOKUP',
        'PK_RULE_FLOW_LOOKUP_PARAM', 'PK_META_RULE_FLOW_LOOKUP_PARAM',
        'PK_RULE_FLOW_PROVIDED', 'PK_META_RULE_FLOW_PROVIDED',
        'PK_RULE_GROUP', 'PK_DEFN_RULE_GROUP',
        'UK_DEC_DEFINITION_NAME', 'UK_DEFN_DEC_DEFINITION_NAME',
        'UK_DEC_DEFINITION_RESULT', 'UK_DEFN_DEC_DEFINITION_RESULT',
        'UK_DEC_FIELD', 'UK_META_DEC_FIELD',
        'UK_DEC_FLOW_CODE', 'UK_META_DEC_FLOW_CODE',
        'UK_DEC_FLOW_LOOKUP_PARAM_POS', 'UK_META_DEC_FLOW_LOOKUP_PARAM_POS',
        'UK_DEC_FLOW_LOOKUP_TARGET', 'UK_META_DEC_FLOW_LOOKUP_TARGET',
        'UK_DEC_FLOW_PROVIDED_TARGET', 'UK_META_DEC_FLOW_PROVIDED_TARGET',
        'UK_DEC_FLOW_REQUEST', 'UK_META_DEC_FLOW_REQUEST',
        'UK_DEC_FLOW_RESULT_KEY', 'UK_META_DEC_FLOW_RESULT_KEY',
        'UK_DEC_GROUP', 'UK_DEFN_DEC_GROUP',
        'UK_RULE_DEFINITION_NAME', 'UK_DEFN_RULE_DEFINITION_NAME',
        'UK_RULE_FIELD', 'UK_META_RULE_FIELD',
        'UK_RULE_FLOW_CODE', 'UK_META_RULE_FLOW_CODE',
        'UK_RULE_FLOW_LOOKUP_PARAM_POS', 'UK_META_RULE_FLOW_LOOKUP_PARAM_POS',
        'UK_RULE_FLOW_LOOKUP_TARGET', 'UK_META_RULE_FLOW_LOOKUP_TARGET',
        'UK_RULE_FLOW_PROVIDED_TARGET', 'UK_META_RULE_FLOW_PROVIDED_TARGET',
        'UK_RULE_FLOW_REQUEST', 'UK_META_RULE_FLOW_REQUEST',
        'UK_RULE_GROUP', 'UK_DEFN_RULE_GROUP') ;
    v_old NUMBER;
    v_new NUMBER;
    v_tab VARCHAR2(128);
BEGIN
    -- 2a. stop before any change if an old name and its new name both exist
    FOR i IN 1 .. v_tables.COUNT / 2 LOOP
        SELECT COUNT(*) INTO v_old FROM user_tables WHERE table_name = v_tables(2 * i - 1);
        SELECT COUNT(*) INTO v_new FROM user_tables WHERE table_name = v_tables(2 * i);
        IF v_old = 1 AND v_new = 1 THEN
            RAISE_APPLICATION_ERROR(-20503, 'Both ' || v_tables(2 * i - 1) || ' and ' || v_tables(2 * i)
                || ' exist (was a 5.0.0 service started with ddl-auto update before this script?). '
                || 'Keep the one with the data, drop the other, then run again. Nothing was changed.');
        END IF;
    END LOOP;
    FOR i IN 1 .. v_sequences.COUNT / 2 LOOP
        SELECT COUNT(*) INTO v_old FROM user_sequences WHERE sequence_name = v_sequences(2 * i - 1);
        SELECT COUNT(*) INTO v_new FROM user_sequences WHERE sequence_name = v_sequences(2 * i);
        IF v_old = 1 AND v_new = 1 THEN
            RAISE_APPLICATION_ERROR(-20504, 'Both sequences ' || v_sequences(2 * i - 1) || ' and ' || v_sequences(2 * i)
                || ' exist. Drop the unused one, then run again. Nothing was changed.');
        END IF;
    END LOOP;

    -- 2b. tables (rows, ids, foreign keys and grants move with the table)
    FOR i IN 1 .. v_tables.COUNT / 2 LOOP
        SELECT COUNT(*) INTO v_old FROM user_tables WHERE table_name = v_tables(2 * i - 1);
        IF v_old = 1 THEN
            EXECUTE IMMEDIATE 'ALTER TABLE ' || v_tables(2 * i - 1) || ' RENAME TO ' || v_tables(2 * i);
        END IF;
    END LOOP;

    -- 2c. sequences (keep their current value)
    FOR i IN 1 .. v_sequences.COUNT / 2 LOOP
        SELECT COUNT(*) INTO v_old FROM user_sequences WHERE sequence_name = v_sequences(2 * i - 1);
        IF v_old = 1 THEN
            EXECUTE IMMEDIATE 'RENAME ' || v_sequences(2 * i - 1) || ' TO ' || v_sequences(2 * i);
        END IF;
    END LOOP;

    -- 2d. named constraints (PK, FK, UK, CK) and indexes (IX, and the indexes behind PK / UK)
    FOR i IN 1 .. v_names.COUNT / 2 LOOP
        BEGIN
            SELECT table_name INTO v_tab FROM user_constraints WHERE constraint_name = v_names(2 * i - 1);
            EXECUTE IMMEDIATE 'ALTER TABLE ' || v_tab || ' RENAME CONSTRAINT ' || v_names(2 * i - 1) || ' TO ' || v_names(2 * i);
        EXCEPTION
            WHEN NO_DATA_FOUND THEN NULL;           -- not there (other name, or already renamed)
        END;
        SELECT COUNT(*) INTO v_old FROM user_indexes WHERE index_name = v_names(2 * i - 1);
        IF v_old = 1 THEN
            EXECUTE IMMEDIATE 'ALTER INDEX ' || v_names(2 * i - 1) || ' RENAME TO ' || v_names(2 * i);
        END IF;
    END LOOP;
END;
/

-- ---- 3. Table names stored by changeboard (approval sets of rules and groups) -----------
DECLARE
    v_tables SYS.ODCIVARCHAR2LIST := SYS.ODCIVARCHAR2LIST('RULE_FLOW', 'META_RULE_FLOW',
        'RULE_GROUP', 'DEFN_RULE_GROUP',
        'RULE_DEFINITION', 'DEFN_RULE_DEFINITION',
        'RULE_FIELD_CATALOG', 'META_RULE_FIELD_CATALOG',
        'RULE_FLOW_LOOKUP', 'META_RULE_FLOW_LOOKUP',
        'RULE_FLOW_LOOKUP_PARAM', 'META_RULE_FLOW_LOOKUP_PARAM',
        'RULE_FLOW_PROVIDED', 'META_RULE_FLOW_PROVIDED',
        'DECISION_FLOW', 'META_DECISION_FLOW',
        'DECISION_GROUP', 'DEFN_DECISION_GROUP',
        'DECISION_DEFINITION', 'DEFN_DECISION_DEFINITION',
        'DECISION_FIELD_CATALOG', 'META_DECISION_FIELD_CATALOG',
        'DECISION_FLOW_LOOKUP', 'META_DECISION_FLOW_LOOKUP',
        'DECISION_FLOW_LOOKUP_PARAM', 'META_DECISION_FLOW_LOOKUP_PARAM',
        'DECISION_FLOW_PROVIDED', 'META_DECISION_FLOW_PROVIDED',
        'DECISION_FLOW_RESULT', 'META_DECISION_FLOW_RESULT') ;
    PROCEDURE rename_values(p_table VARCHAR2, p_column VARCHAR2) IS
        v_count NUMBER;
    BEGIN
        SELECT COUNT(*) INTO v_count FROM user_tab_columns WHERE table_name = p_table AND column_name = p_column;
        IF v_count = 0 THEN
            RETURN;                                 -- table or column not in this schema
        END IF;
        FOR i IN 1 .. v_tables.COUNT / 2 LOOP
            EXECUTE IMMEDIATE 'UPDATE ' || p_table || ' SET ' || p_column || ' = :n WHERE ' || p_column || ' = :o'
                USING v_tables(2 * i), v_tables(2 * i - 1);
        END LOOP;
    END;
BEGIN
    rename_values('TREG_APPROVAL_TABLES', 'TABLE_NM');
    rename_values('TREG_APPROVAL_TABLES_VAL', 'TABLE_NM');
    rename_values('TREG_APPROVAL_TABLES_CLOB', 'TABLE_NM');
    rename_values('TREG_APPROVAL_DELETE_LOG', 'ROOT_TABLE_NM');
    rename_values('TREG_APPROVAL_DELETE_LOG', 'TABLE_NM');
END;
/

-- ---- 4. Drop the columns 5.0.0 no longer has (SOURCE_TYPE, FACT_TYPE) ------------------
--  5.0.0 rules are always builder rules (SOURCE_JSON), and a flow has no FACT_TYPE. Only the columns
--  are dropped (CASCADE CONSTRAINTS also drops CK_*_SRC); no row is deleted. Skipped when not there.
BEGIN
    FOR c IN (SELECT table_name, column_name FROM user_tab_columns
               WHERE (table_name IN ('DEFN_RULE_DEFINITION', 'DEFN_DECISION_DEFINITION') AND column_name = 'SOURCE_TYPE')
                  OR (table_name IN ('META_RULE_FLOW', 'META_DECISION_FLOW') AND column_name = 'FACT_TYPE'))
    LOOP
        EXECUTE IMMEDIATE 'ALTER TABLE ' || c.table_name || ' DROP COLUMN ' || c.column_name || ' CASCADE CONSTRAINTS';
        DBMS_OUTPUT.PUT_LINE('dropped column ' || c.table_name || '.' || c.column_name);
    END LOOP;
END;
/

COMMIT;

-- ---- check: every rule-engine / decision-engine table now has its 5.0.0 name ------------
SELECT table_name, num_rows FROM user_tables
 WHERE table_name LIKE 'META\_RULE\_%' ESCAPE '\' OR table_name LIKE 'DEFN\_RULE\_%' ESCAPE '\'
    OR table_name LIKE 'META\_DECISION\_%' ESCAPE '\' OR table_name LIKE 'DEFN\_DECISION\_%' ESCAPE '\'
 ORDER BY table_name;
SELECT table_name AS old_name_still_there FROM user_tables
 WHERE table_name IN ('RULE_FLOW', 'RULE_GROUP', 'RULE_DEFINITION', 'RULE_FIELD_CATALOG', 'RULE_FLOW_LOOKUP', 'RULE_FLOW_LOOKUP_PARAM', 'RULE_FLOW_PROVIDED', 'DECISION_FLOW', 'DECISION_GROUP', 'DECISION_DEFINITION', 'DECISION_FIELD_CATALOG', 'DECISION_FLOW_LOOKUP', 'DECISION_FLOW_LOOKUP_PARAM', 'DECISION_FLOW_PROVIDED', 'DECISION_FLOW_RESULT');
