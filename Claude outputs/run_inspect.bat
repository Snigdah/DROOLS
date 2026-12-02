@echo off
rem Read-only dump of the rule-engine tables. Needs Java 11+ on PATH and ojdbc11 in the local Maven repo.
set OJDBC=
for /f "delims=" %%F in ('dir /s /b "%USERPROFILE%\.m2\repository\com\oracle\database\jdbc\ojdbc11\ojdbc11-*.jar" 2^>nul') do set "OJDBC=%%F"
if "%OJDBC%"=="" (
  echo ojdbc11 jar not found in %USERPROFILE%\.m2. Build POC 1 DRL once with mvn so Maven downloads it.
  exit /b 1
)
set "JAVA=java"
if defined JAVA_HOME set "JAVA=%JAVA_HOME%\bin\java"
echo Using %OJDBC%
echo Using %JAVA%
"%JAVA%" -cp "%OJDBC%" "%~dp0InspectRuleTables.java" > "%~dp0rule_tables_output.txt" 2>&1
echo Done. Output: %~dp0rule_tables_output.txt
