@echo off
rem ============================================================================
rem  Decision engine - drop everything the decision setup created, then set it up again:
rem      cd /d "D:\RULE_ENGINE_UPDATE\POC 1 DRL\db\sentinel-oracle" && decision_reset.bat
rem  WARNING: deletes every META_DECISION_* / DEFN_DECISION_* row (also rules authored in the UI). META_RULE_* / DEFN_RULE_* is not touched.
rem ============================================================================
setlocal
cd /d "%~dp0"
echo ==================== D99_decision_drop.sql ====================
call run_sql.bat D99_decision_drop.sql >nul
findstr /b /c:"DONE" "D99_decision_drop.log" >nul || (
    type "D99_decision_drop.log"
    echo *** D99_decision_drop.sql FAILED. Log: %~dp0D99_decision_drop.log
    exit /b 1
)
echo D99_decision_drop.sql OK
call "%~dp0decision_setup.bat"
exit /b %ERRORLEVEL%
