@echo off
rem ============================================================================
rem  Decision engine (rule-engine 4.3.0) - create the DECISION_* tables and load all data, in one go:
rem      cd /d "D:\RULE_ENGINE_UPDATE\POC 1 DRL\db\sentinel-oracle" && decision_setup.bat
rem  Runs D01 (tables), D02 (business rows), D03 (flows, lookups, fields, rules), D04 (DECISION_FLOW_RESULT
rem  table + result keys, 4.4.1), D05 (DECISION_DEFINITION.RESULT_ID column) through run_sql.bat and
rem  stops at the first script that fails. Another DB: set DB_URL / DB_USERNAME / DB_PASSWORD first.
rem  Already set up? Use decision_reset.bat instead (drops the decision objects, then runs this).
rem ============================================================================
setlocal
cd /d "%~dp0"
for %%S in (D01_decision_create.sql D02_decision_business_data.sql D03_decision_seed_rules.sql D04_decision_flow_result.sql D05_decision_rule_result.sql) do (
    echo.
    echo ==================== %%S ====================
    call run_sql.bat %%S >nul
    findstr /b /c:"DONE" "%%~nS.log" >nul || (
        type "%%~nS.log"
        echo.
        echo *** %%S FAILED - nothing after it was run. Log: %~dp0%%~nS.log
        exit /b 1
    )
    echo %%S OK  ^(log: %%~nS.log^)
)
echo.
echo Decision engine tables created and seeded: 3 flows, 10 groups, 17 lookups, 1 provided value, 25 fields, 18 rules, 18 result keys.
echo Start the POC (decision-engine.enabled: true), then run the 27 decision scenarios:
echo     cd /d "%~dp0..\.." ^&^& powershell -ExecutionPolicy Bypass -File .\decision-test.ps1
exit /b 0
