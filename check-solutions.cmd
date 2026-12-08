@echo off
rem Checks the course's solutions and the fix checks against each other, without touching the demo application:
rem
rem   check-solutions.cmd
rem
rem 1. A copy of the demo application is made in %TEMP%\agentic-debugging-solutions-check (replaced on every run).
rem 2. The course repository's solutions\ are copied over it, so every scenario is fixed the intended way.
rem 3. The normal tests run (mvnw verify, without the tests tagged flaky): they must pass with the solutions.
rem 4. The checks are copied in, and the fix checks run (tag fix-check): every test of every fix check must pass. That shows the fix checks can be
rem    met, and that the solutions are complete.
rem
rem APP_DIR and COURSE_DIR change where the demo application and the course repository are.

setlocal EnableExtensions EnableDelayedExpansion
set "HERE=%~dp0"
if defined APP_DIR (set "APP=%APP_DIR%") else (set "APP=%HERE%..\agentic-debugging-java-claude-intellij-demos")
if defined COURSE_DIR (set "COURSE=%COURSE_DIR%") else (set "COURSE=%HERE%..\agentic-debugging-java-claude-intellij-course")
if not exist "%APP%\pom.xml" (echo The demo application was not found in "%APP%".& exit /b 1)
if not exist "%COURSE%\solutions" (echo The course solutions were not found in "%COURSE%\solutions".& exit /b 1)
if defined JAVA_HOME (set "JAVA=%JAVA_HOME%\bin\java") else (set "JAVA=java")
set "COPY=%TEMP%\agentic-debugging-solutions-check"

echo Copying the demo application to %COPY% ...
robocopy "%APP%" "%COPY%" /MIR /XD .idea .claude .git target out debug-reports agent-reports node_modules /XF *.iml /NJH /NJS /NDL /NFL /NP >nul
if errorlevel 8 (echo Could not copy the demo application.& exit /b 1)
echo Applying the course's solutions ...
for /d %%M in ("%COURSE%\solutions\*") do if exist "%COPY%\%%~nxM\pom.xml" xcopy "%%M" "%COPY%\%%~nxM" /E /I /Y /Q >nul

pushd "%COPY%"
echo.
echo === Normal tests with the solutions (expected: all pass) ===
call mvnw.cmd -q clean verify
set "TESTS=!errorlevel!"
popd
rem The checks only now: the normal build would otherwise run them too
echo Copying the fix checks in ...
for /d %%M in ("%HERE%checks\*") do if exist "%COPY%\%%~nxM\pom.xml" xcopy "%%M" "%COPY%\%%~nxM" /E /I /Y /Q >nul
pushd "%COPY%"
echo.
echo === Fix checks with the solutions (expected: all pass) ===
call mvnw.cmd -q -pl shopflow,debugging-lab,backoffice verify -Dgroups=fix-check -Dmaven.test.failure.ignore=true -Dsurefire.failIfNoSpecifiedTests=false
popd
"%JAVA%" "%HERE%tools\FixChecks.java" --app "%COPY%" --modules shopflow,debugging-lab,backoffice --expect pass
set "FIXC=!errorlevel!"

echo.
if "!TESTS!"=="0" (echo Normal tests: all passed with the solutions.) else (echo Normal tests: FAILED with the solutions, see above.)
if "!FIXC!"=="0" (echo Fix checks: all passed with the solutions.) else (echo Fix checks: NOT ALL PASSED with the solutions, see the list above.)
echo The copy stays in %COPY% for a look; the next run replaces it.
if not "!TESTS!"=="0" exit /b !TESTS!
exit /b !FIXC!
