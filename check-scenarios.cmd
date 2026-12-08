@echo off
rem Checks that every scenario's problem is still there in the demo application.
rem
rem   check-scenarios.cmd            the scenario checks (tag scenario-check): all should PASS
rem   check-scenarios.cmd browser    also the browser tests of the scenarios' symptoms with Playwright: all should FAIL
rem
rem It also runs the fix checks (tag fix-check, the complete correct behaviour): on the code as it is, each one must
rem have at least one failing test, which shows it tests the problem. check-solutions.cmd shows that they pass with
rem the course's solutions.
rem
rem The tests in checks\ are copied into the application only while they run, and removed afterwards, so
rem Claude Code never finds them there. Stop ShopFlow before running this.

setlocal EnableExtensions EnableDelayedExpansion
set "HERE=%~dp0"
if defined APP_DIR (set "APP=%APP_DIR%") else (set "APP=%HERE%..\agentic-debugging-java-claude-intellij-demos")
if not exist "%APP%\pom.xml" (
  echo The demo application was not found in "%APP%".
  echo Set APP_DIR to its folder, for example: set APP_DIR=C:\agentic-lab\agentic-debugging-java-claude-intellij-demos
  exit /b 1
)
set "CHECKS=%HERE%checks"
if defined JAVA_HOME (set "JAVA=%JAVA_HOME%\bin\java") else (set "JAVA=java")

echo Copying the checks into the application...
xcopy "%CHECKS%" "%APP%" /E /I /Y /Q >nul

pushd "%APP%"
echo.
echo === Scenario checks (expected: all pass) ===
rem clean first: classes compiled from an earlier change (a fix run) would otherwise run instead of the code as it is
call mvnw.cmd -q -pl shopflow,debugging-lab,backoffice clean verify -Dgroups=scenario-check
set "UNIT=!errorlevel!"

echo.
echo === Fix checks on the code as it is (expected: each one has a failing test) ===
call mvnw.cmd -q -pl shopflow,debugging-lab,backoffice verify -Dgroups=fix-check -Dmaven.test.failure.ignore=true -Dsurefire.failIfNoSpecifiedTests=false
"%JAVA%" "%HERE%tools\FixChecks.java" --app "%APP%" --modules shopflow,debugging-lab,backoffice --expect fail
set "FIXC=!errorlevel!"

set "BROWSER=skipped"
if /i "%~1"=="browser" (
  echo.
  echo === Lesson symptoms in the browser, Playwright ^(expected: all fail^) ===
  call mvnw.cmd -pl e2e-playwright -am clean verify -Pe2e-playwright -De2e.areas=lesson-symptoms -Dmaven.test.failure.ignore=true
  set "BROWSER=see the e2e-playwright Tests run line above: Failures plus Errors should equal Tests run"
)
popd

echo.
echo Removing the checks from the application...
for /r "%CHECKS%" %%F in (*) do (
  set "F=%%F"
  set "R=!F:%CHECKS%\=!"
  if exist "%APP%\!R!" del /q "%APP%\!R!"
  rem and its compiled classes, so a later build does not run a check whose source is gone
  set "C=!R:\src\test\java\=\target\test-classes\!"
  set "C=!C:.java=*.class!"
  del /q "%APP%\!C!" 2>nul
)
set "LEFT=0"
for /r "%CHECKS%" %%F in (*) do (
  set "F=%%F"
  set "R=!F:%CHECKS%\=!"
  if exist "%APP%\!R!" (echo Still in the application: !R!& set "LEFT=1")
)
if "!LEFT!"=="0" echo All checks removed from the application.

echo.
if "!UNIT!"=="0" (echo Scenario checks: all passed, every problem reproduces.) else (echo Scenario checks: FAILED, a scenario's problem no longer reproduces. See the failures above.)
if "!FIXC!"=="0" (echo Fix checks: each one fails on the code as it is, as expected.) else (echo Fix checks: NOT AS EXPECTED, see the list above.)
echo Browser: !BROWSER!
if not "!UNIT!"=="0" exit /b !UNIT!
exit /b !FIXC!
