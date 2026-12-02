@echo off
rem Runs one SQL script of this folder against the sentinel Oracle DB:  run_sql.bat 04_upgrade_to_4_0_0.sql
if "%~1"=="" ( echo usage: run_sql.bat ^<script.sql^> & exit /b 2 )
set OJDBC=
for /f "delims=" %%F in ('dir /s /b "%USERPROFILE%\.m2\repository\com\oracle\database\jdbc\ojdbc11\ojdbc11-*.jar" 2^>nul') do set "OJDBC=%%F"
if "%OJDBC%"=="" ( echo ojdbc11 jar not found in %USERPROFILE%\.m2 & exit /b 1 )
set "JAVA=java"
if defined JAVA_HOME set "JAVA=%JAVA_HOME%\bin\java"
pushd "%~dp0"
"%JAVA%" -cp "%OJDBC%" RunSql.java "%~1" > "%~n1.log" 2>&1
set RC=%ERRORLEVEL%
popd
type "%~dp0%~n1.log"
echo.
echo Log: %~dp0%~n1.log  (exit code %RC%)
