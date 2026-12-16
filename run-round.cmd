@echo off
rem Runs the course prompts against the demo application with Claude Code, one after another, without typing.
rem
rem The prompts are in the course repository next to this folder (..\agentic-debugging-java-claude-intellij-course;
rem COURSE_DIR changes it): prompts\lessons\ for the lessons, prompts\exercises\ for the exercises. Names:
rem <scenario>-debug.txt (debugging only) and <scenario>-fix.txt (fix and verify).
rem Prompts with -playwright or -selenium in the name need the browser tests.
rem
rem Debugging only is the default; fix and verify runs only when asked for (Ayan, 7 Dec 18:11).
rem
rem   run-round.cmd                              the debugging prompts once (-debug, not browser tests)
rem   run-round.cmd 3                            the same, 3 times each
rem   run-round.cmd 1 failed-order               debugging only, the prompts whose name starts with failed-order
rem   run-round.cmd 1 debug failed-order         the same, said explicitly
rem   run-round.cmd 1 fix                        the fix prompts (-fix): fix and verify in one prompt, each fix checked
rem   run-round.cmd 1 fix failed-order           the same for failed-order only
rem   run-round.cmd 1 twostep                    debugging first, then in the same conversation a follow-up asking for the fix
rem   run-round.cmd 1 twostep failed-order       the same for failed-order only
rem   run-round.cmd 1 e2e                        the browser-test prompts, debugging and fix
rem   run-round.cmd 1 e2e-debug                  the browser-test prompts, debugging only
rem
rem The word lessons or exercises in place of a scenario takes only that folder's prompts, for example
rem   run-round.cmd 1 fix lessons                the lessons' fix prompts (lesson 7 is a browser test: see the next line)
rem   run-round.cmd 1 e2e lessons                the lessons' browser-test prompts (lesson 7)
rem Without it, both folders are used.
rem
rem Prompts whose name starts with petclinic- need the Spring Petclinic copy, not the ShopFlow demos: they run only
rem when APP_DIR points to a folder with "petclinic" in its name, for example
rem   set "APP_DIR=C:\All_GitHub_Desktop\spring-petclinic-agentic-debugging-by-claude" & run-round.cmd 1 petclinic
rem
rem The model is Haiku (claude-haiku-5-5). Another model: set AGENT_MODEL first, in the same line, with quotes so no
rem space is added, for example
rem   set "AGENT_MODEL=claude-sonnet-5-5" & run-round.cmd 1 failed-order
rem Every claude call gets --model with that name and --max-turns 120 (MAX_TURNS changes it), and the results folder
rem ends in the model's name.
rem
rem Browser-test prompts need the browser test modules in IntelliJ IDEA: tick the e2e-playwright (or
rem e2e-selenium) profile in the Maven tool window and reload before they run. The script reminds you and waits.
rem
rem Before it starts:
rem   - IntelliJ IDEA (with Agent Debug Recorder) is open on the demo application, Set Up is done,
rem     and no program of the demo application is running.
rem   - A baseline copy of the demo application sits next to it (...-demos-baseline). The first run of this
rem     script makes it from the application as it is then. Before every run the application is compared with
rem     the baseline; if they differ, the application as it was is copied to the results and the baseline put
rem     back, so every run starts from the same code (no git needed).
rem
rem Each run: Claude Code's answer goes to results\<date-time>\<prompt>-run<N>.txt, and the HTML report the
rem recorder wrote during the run is moved there (named <prompt>-run<N>-<report>.html), out of the application, so no
rem later run can read it. Before each run, anything still in the application's debug-reports and agent-reports
rem folders is moved to results\<date-time>\earlier-reports, and a program still listening on port 8080 or 8082 is
rem stopped, so every run starts clean.
rem A prompt whose file name ends in -fix may change code (Edit, Write). After its run, tools\ValidateFix.java checks
rem the fix independently of the agent (the scenario's check from scenarios.txt, the normal tests, and its browser test
rem if it has one) and writes <prompt>-run<N>-verified.txt. After every run the application is put
rem back to the baseline, and the files that were put back are listed in <prompt>-run<N>-restored.txt (empty
rem when the agent changed nothing), so the next run starts from the same code.
rem
rem Every run adds a row to results\<date-time>\summary.csv (tools\RunSummary.java): times, Claude Code's cost
rem estimate (for two steps also per step) and turns, files changed, and for a fix whether the problem is gone and the
rem other tests still pass. Claude Code prints its answer as JSON (--output-format json, <prompt>-run<N>.json); the
rem answer itself is written to <prompt>-run<N>.txt as before.
rem Where the time went (tools\RunTimeline.java): Claude Code's own session file for the run (every step with a
rem timestamp) is copied to <prompt>-run<N>-session.jsonl, and <prompt>-run<N>-timeline.md lists every step with how
rem long it took, the slowest steps and the totals. It needs no recorder, so it works for IntelliJ-only runs too.
rem
rem Two steps (twostep): the debugging prompt runs first, read-only, in a new session with a known ID; then the
rem follow-up from the course repository's prompts\lessons\followup\<scenario>.txt if there is one, else from
rem followup\<scenario>.txt (or followup\default.txt) here, runs in the same session
rem (--resume with that ID; --continue would skip sessions started with -p) and may change code. Both answers go into
rem one report, as when you reply in the same conversation; the fix is checked as after a -fix prompt. Browser-test
rem prompts are left out of this mode.
rem
rem Before the round and before every run (and, for two steps, before the follow-up) the script checks that Claude Code
rem reaches IntelliJ IDEA's MCP server "idea"; if not, it says so and stops at once,
rem so no run is spent without IntelliJ IDEA (Ayan, 7 Dec 17:10).
rem
rem Every run starts from nothing: a new Claude Code session, and auto memory switched off
rem (CLAUDE_CODE_DISABLE_AUTO_MEMORY=1), so notes Claude Code keeps per project are neither read nor written.
rem
rem To change the demo application on purpose: change it in the baseline folder too, or delete the baseline
rem folder so that the next run makes a new one.

setlocal EnableExtensions
set "HERE=%~dp0"
if defined APP_DIR (set "APP=%APP_DIR%") else (set "APP=%HERE%..\agentic-debugging-java-claude-intellij-demos")
if defined COURSE_DIR (set "COURSE=%COURSE_DIR%") else (set "COURSE=%HERE%..\agentic-debugging-java-claude-intellij-course")
if not exist "%COURSE%\prompts\lessons\*.txt" (
  echo The course prompts were not found in "%COURSE%\prompts\lessons".
  echo Set COURSE_DIR to the course repository's folder, for example: set COURSE_DIR=C:\agentic-lab\agentic-debugging-java-claude-intellij-course
  exit /b 1
)
set "PETCLINIC="
echo %APP%| findstr /i /c:"petclinic" >nul && set "PETCLINIC=1"
if not exist "%APP%\pom.xml" (
  echo The demo application was not found in "%APP%".
  echo Set APP_DIR to its folder, for example: set APP_DIR=C:\agentic-lab\agentic-debugging-java-claude-intellij-demos
  exit /b 1
)
rem Left out of the comparison: IDE and build files, the recorder's reports, the reports the agent writes with the
rem course's investigation-report skill, and Claude Code's settings and skills
set "BASE=%APP%-baseline"
set "SKIP=/XD .idea .claude .git target out debug-reports agent-reports node_modules /XF *.iml"
if not exist "%BASE%\pom.xml" (
  echo Making the baseline copy of the demo application in "%BASE%" ...
  robocopy "%APP%" "%BASE%" /MIR %SKIP% /NJH /NJS /NDL /NFL /NP >nul
  if errorlevel 8 (echo Could not make the baseline copy.& exit /b 1)
)
rem No run may learn from an earlier one: switch off Claude Code's auto memory (official setting)
set "CLAUDE_CODE_DISABLE_AUTO_MEMORY=1"
rem Notes earlier sessions may have left for this project: they are not read now, but say so
if exist "%USERPROFILE%\.claude\projects\*intellij-demos" (
  for /d %%d in ("%USERPROFILE%\.claude\projects\*intellij-demos") do if exist "%%d\memory\*.md" (
    echo Note: Claude Code has auto memory notes from earlier sessions for this project in "%%d\memory".
    echo       They are not used in these runs. Delete that memory folder if you want them gone.
  )
)
set "RUNS=%~1"
if "%RUNS%"=="" set "RUNS=1"
set "FILTER=%~2"
set "MODE=debug"
set "E2E_DEBUG="
set "TWOSTEP="
rem The second word picks the kind of run, a third word the scenarios; a second word that is neither is a filter for
rem debugging only. Fix and verify runs only when "fix" or "twostep" is given.
if /i "%FILTER%"=="twostep" (set "MODE=twostep" & set "TWOSTEP=1" & set "FILTER=%~3")
if /i "%FILTER%"=="e2e-debug" (set "MODE=e2e" & set "E2E_DEBUG=1" & set "FILTER=%~3")
if /i "%FILTER%"=="e2e" (set "MODE=e2e" & set "FILTER=%~3")
if /i "%FILTER%"=="fix" (set "MODE=fix" & set "FILTER=%~3")
if /i "%FILTER%"=="debug" (set "MODE=debug" & set "FILTER=%~3")
rem lessons or exercises: only that folder of prompts; otherwise both, with FILTER as the start of the scenario's name
set "SETS=lessons exercises"
if /i "%FILTER%"=="lessons" (set "SETS=lessons" & set "FILTER=")
if /i "%FILTER%"=="exercises" (set "SETS=exercises" & set "FILTER=")
rem The JDK that runs tools\ValidateFix.java: JAVA_HOME's when set, else java on the PATH
rem The model: Haiku unless AGENT_MODEL names another (Ayan, 7 Dec 22:20: test runs with Haiku only from now on)
if not defined AGENT_MODEL set "AGENT_MODEL=claude-haiku-5-5"
set "MODELARG=--model %AGENT_MODEL%"
rem A run going round in circles stops: at most MAX_TURNS turns per claude call (fix runs so far: about 40 to 75)
if not defined MAX_TURNS set "MAX_TURNS=120"
set "MODELARG=%MODELARG% --max-turns %MAX_TURNS%"
echo Model: %AGENT_MODEL%, at most %MAX_TURNS% turns per run
if defined JAVA_HOME (set "JAVA=%JAVA_HOME%\bin\java") else (set "JAVA=java")
set "E2E_OK="
call :ideacheck || exit /b 1
for /f %%t in ('powershell -NoProfile -Command "Get-Date -Format yyyyMMdd-HHmm"') do set "STAMP=%%t"
set "OUT=%HERE%results\%STAMP%"
if defined AGENT_MODEL set "OUT=%HERE%results\%STAMP%-%AGENT_MODEL%"
rem An optional label at the end of the results folder's name, to keep a set of runs apart, for example
rem   set "RUN_LABEL=router" & run-round.cmd 1 fix regional-price
if defined RUN_LABEL set "OUT=%OUT%-%RUN_LABEL%"
mkdir "%OUT%" 2>nul
set "ABORT="

for %%s in (%SETS%) do for %%f in ("%COURSE%\prompts\%%s\%FILTER%*.txt") do if not defined ABORT call :lesson "%%~ff" "%%~nf"

if defined ABORT (echo Stopped. Results so far are in %OUT%& exit /b 1)
echo Done. Results are in %OUT%
exit /b 0

:lesson
set "FILE=%~1"
set "NAME=%~2"
set "FIX="
echo %NAME%| findstr /e /i /c:"-fix" >nul && set "FIX=1"
rem Prompt names (Ayan, 8 Dec): <scenario>-debug.txt for debugging only, -fix.txt to fix and verify;
rem KEY is the scenario without the ending, for scenarios.txt and followup
set "KEY=%NAME%"
if /i "%NAME:~-6%"=="-debug" set "KEY=%NAME:~0,-6%"
if /i "%NAME:~-4%"=="-fix" set "KEY=%NAME:~0,-4%"
set "E2E="
echo %NAME%| findstr /i /c:"-playwright" /c:"-selenium" >nul && set "E2E=1"
if "%MODE%"=="e2e" if not defined E2E exit /b 0
if defined E2E_DEBUG if defined FIX exit /b 0
if "%MODE%"=="debug" if defined FIX if not defined E2E exit /b 0
if "%MODE%"=="fix" if not defined FIX exit /b 0
if defined TWOSTEP if defined FIX exit /b 0
if defined TWOSTEP if defined E2E exit /b 0
rem Petclinic prompts run only against the Petclinic copy, and ShopFlow prompts only against ShopFlow
set "PCNAME="
if /i "%NAME:~0,10%"=="petclinic-" set "PCNAME=1"
if defined PCNAME if not defined PETCLINIC (
  echo Skipped %NAME%: it needs Spring Petclinic. Set APP_DIR to the Petclinic folder and run with the filter petclinic.
  exit /b 0
)
if defined PETCLINIC if not defined PCNAME exit /b 0
if "%MODE%"=="debug" if defined E2E (
  echo Skipped %NAME%: it needs the browser tests. Run it on its own with: run-round.cmd %RUNS% e2e-debug
  exit /b 0
)
if "%MODE%"=="fix" if defined E2E (
  echo Skipped %NAME%: it needs the browser tests. Run it on its own with: run-round.cmd %RUNS% e2e
  exit /b 0
)
if defined E2E if not defined E2E_OK (
  echo.
  echo %NAME% needs the browser tests: in IntelliJ IDEA, Maven tool window, Profiles, tick e2e-playwright and
  echo e2e-selenium, and reload. Prompts with "selenium" in the name use the Selenium tests, the others Playwright.
  pause
  set "E2E_OK=1"
)
if defined FIX (set "TOOLS=Bash,Read,Grep,Glob,Edit,Write,MultiEdit,mcp__idea") else (set "TOOLS=Bash,Read,Grep,Glob,mcp__idea")
rem The prompt file may be wrapped over several lines: they are joined with spaces into one prompt.
set "PROMPT="
for /f "usebackq delims=" %%p in (`powershell -NoProfile -Command "(((Get-Content -LiteralPath '%FILE%') -join ' ') -replace '\s+',' ').Trim()"`) do set "PROMPT=%%p"
set "FOLLOWUP="
if defined TWOSTEP (
  set "FUFILE=%HERE%followup\%KEY%.txt"
  if not exist "%HERE%followup\%KEY%.txt" set "FUFILE=%HERE%followup\default.txt"
  if exist "%COURSE%\prompts\lessons\followup\%KEY%.txt" set "FUFILE=%COURSE%\prompts\lessons\followup\%KEY%.txt"
)
if defined TWOSTEP for /f "usebackq delims=" %%p in (`powershell -NoProfile -Command "(((Get-Content -LiteralPath '%FUFILE%') -join ' ') -replace '\s+',' ').Trim()"`) do set "FOLLOWUP=%%p"
for /l %%i in (1,1,%RUNS%) do if not defined ABORT call :one %%i
exit /b 0

:one
call :ideacheck || (set "ABORT=1" & exit /b 1)
rem The demo application must match the baseline before a run. If it does not (a file changed, added or deleted
rem outside a run), the script keeps a copy of the application as it was in results\<round>\demo-before-<prompt>-run<N>
rem and puts the baseline back, then runs: no stop, nothing lost (Ayan, 7 Dec 19:38).
call :clean
if errorlevel 1 (
  echo   The demo application differed from its baseline. These files are put back from the baseline:
  robocopy "%BASE%" "%APP%" /MIR /L %SKIP% /NJH /NJS /NDL /NP /NS /NC /FP > "%OUT%\demo-before-%NAME%-run%1-restored.txt"
  type "%OUT%\demo-before-%NAME%-run%1-restored.txt"
  robocopy "%APP%" "%OUT%\demo-before-%NAME%-run%1" /E %SKIP% /NJH /NJS /NDL /NFL /NP >nul
  echo   A copy of the application as it was is in %OUT%\demo-before-%NAME%-run%1
  robocopy "%BASE%" "%APP%" /MIR %SKIP% /NJH /NJS /NDL /NFL /NP >nul
  "%JAVA%" "%HERE%tools\CleanStaleClasses.java" --app "%APP%" --restored "%OUT%\demo-before-%NAME%-run%1-restored.txt"
  call :clean
)
if errorlevel 1 (
  echo STOPPED before %NAME% run %1: the demo application could not be put back to its baseline in "%BASE%".
  echo Close any program that holds its files open, then run this again.
  set "ABORT=1"
  exit /b 1
)
rem Compiled classes left from earlier runs whose source is gone (also after an interrupted round)
"%JAVA%" "%HERE%tools\CleanStaleClasses.java" --app "%APP%"
rem No run may read an earlier run's report (it names the cause and the fix): reports still in the application are
rem moved out to the results first, so they stay available for review
call :moveold "%NAME%-run%1"
rem No run may start with a program left running (it would find it already started, and its state): a program still
rem listening on ShopFlow's or the Back Office's port is stopped
call :freeports
set "STARTED=%TIME%"
echo [%STARTED%] %NAME%, run %1 of %RUNS% ...
pushd "%APP%"
if defined TWOSTEP (
  for /f %%g in ('powershell -NoProfile -Command "[guid]::NewGuid().ToString()"') do set "SID=%%g"
) else (
  set "SID="
)
if defined TWOSTEP (
  claude -p "%PROMPT%" --session-id %SID% --output-format json --allowedTools "%TOOLS%" %MODELARG% --permission-prompts none > "%OUT%\%NAME%-run%1.json" 2> "%OUT%\%NAME%-run%1-errors.txt"
  call :ideacheck
  if errorlevel 1 set "ABORT=1"
  if not defined ABORT echo   Follow-up in the same conversation: %FOLLOWUP%
  if not defined ABORT claude -p "%FOLLOWUP%" --resume %SID% --output-format json --allowedTools "Bash,Read,Grep,Glob,Edit,Write,MultiEdit,mcp__idea" %MODELARG% --permission-prompts none > "%OUT%\%NAME%-run%1-followup.json" 2> "%OUT%\%NAME%-run%1-followup-errors.txt"
) else (
  claude -p "%PROMPT%" --output-format json --allowedTools "%TOOLS%" %MODELARG% --permission-prompts none > "%OUT%\%NAME%-run%1.json" 2> "%OUT%\%NAME%-run%1-errors.txt"
)
popd
set "FINISHED=%TIME%"
if defined ABORT (
  echo STOPPED before the follow-up of %NAME% run %1. The first answer is in %OUT%.
  call :report "%NAME%-run%1"
  call :restore "%NAME%-run%1"
  exit /b 1
)
rem Give the recorder a moment to write the report again after Claude Code's session has ended
timeout /t 5 /nobreak >nul
call :report "%NAME%-run%1"
if defined FIX (
  echo   Checking the fix independently ...
  "%JAVA%" "%HERE%tools\ValidateFix.java" --app "%APP%" --here "%HERE:~0,-1%" --key "%KEY%" --out "%OUT%\%NAME%-run%1"
)
if defined TWOSTEP (
  echo   Checking the fix independently ...
  "%JAVA%" "%HERE%tools\ValidateFix.java" --app "%APP%" --here "%HERE:~0,-1%" --key "%KEY%" --out "%OUT%\%NAME%-run%1"
)
call :restore "%NAME%-run%1"
"%JAVA%" "%HERE%tools\RunSummary.java" --out "%OUT%" --name "%NAME%" --run "%1" --started "%STARTED%" --finished "%FINISHED%"
rem Where the time went: the session's id is in Claude Code's JSON answer (a two-step run has its own, SID)
set "RUNSID=%SID%"
if not defined RUNSID for /f "usebackq delims=" %%s in (`powershell -NoProfile -Command "try { (Get-Content -Raw '%OUT%\%NAME%-run%1.json' | ConvertFrom-Json).session_id } catch { '' }"`) do set "RUNSID=%%s"
if defined RUNSID if defined TWOSTEP "%JAVA%" "%HERE%tools\RunTimeline.java" --session %RUNSID% --project "%APP%" --out "%OUT%\%NAME%-run%1-timeline.md" --copy "%OUT%\%NAME%-run%1-session.jsonl"
if defined RUNSID if not defined TWOSTEP "%JAVA%" "%HERE%tools\RunTimeline.java" --session %RUNSID% --project "%APP%" --result "%OUT%\%NAME%-run%1.json" --out "%OUT%\%NAME%-run%1-timeline.md" --copy "%OUT%\%NAME%-run%1-session.jsonl"
if not defined RUNSID echo   No session id in %NAME%-run%1.json, so no timeline for this run.
for %%e in ("%OUT%\%NAME%-run%1-errors.txt" "%OUT%\%NAME%-run%1-followup-errors.txt") do if exist %%e for %%z in (%%e) do if %%~zz==0 del %%e
echo [%TIME%] %NAME%, run %1 finished
exit /b 0

:ideacheck
rem No run without IntelliJ IDEA: Claude Code must reach its MCP server "idea" from the demo application's folder
rem (claude mcp list checks every server it knows). Any IntelliJ IDEA with the demo application open will do: the
rem installed one, or a test IDE started with gradlew runIde.
set "MCP_OK="
set "MCP_LINE="
pushd "%APP%"
rem One line per server, "idea: http://127.0.0.1:64343/stream (HTTP) - ... Connected" when it is reachable. The line
rem is taken whole and looked at without a pipe or a ( ) block: its brackets would break either (17:27 run).
for /f "usebackq delims=" %%m in (`claude mcp list 2^>nul ^| findstr /b /i /c:"idea:"`) do set "MCP_LINE=%%m"
popd
if defined MCP_LINE set "MCP_REST=%MCP_LINE:Connected=%"
if defined MCP_LINE if not "%MCP_REST%"=="%MCP_LINE%" set "MCP_OK=1"
if defined MCP_OK exit /b 0
rem Not in a ( ) block: the line from claude mcp list can hold brackets, which would end such a block
echo STOPPED: Claude Code cannot reach IntelliJ IDEA's MCP server "idea" from "%APP%".
if defined MCP_LINE echo   claude mcp list says: "%MCP_LINE%"
if not defined MCP_LINE echo   claude mcp list shows no server named idea.
echo   Check that IntelliJ IDEA has the demo application open and its MCP server is on, then run this again.
exit /b 1

:clean
rem Any file that differs from the baseline, or is missing or extra, counts. robocopy /L only lists; folders alone
rem (for example the left-out .idea or .claude) are not counted, because its exit code also counts those.
set "DIRTY="
for /f "delims=" %%l in ('robocopy "%BASE%" "%APP%" /MIR /L %SKIP% /NJH /NJS /NDL /NP /NS /NC /FP') do set "DIRTY=1"
if defined DIRTY exit /b 1
exit /b 0

:restore
rem Puts the application back to the baseline and lists what was put back (changed, added or deleted by the run).
robocopy "%BASE%" "%APP%" /MIR %SKIP% /NJH /NJS /NDL /NP /NS /NC /FP > "%OUT%\%~1-restored.txt"
rem robocopy writes blank lines even when nothing was put back, so only a line with letters (a file path) counts
set "PUTBACK="
findstr /r "[a-zA-Z]" "%OUT%\%~1-restored.txt" >nul && set "PUTBACK=1"
if defined PUTBACK (echo   Files changed by this run were put back: see %~1-restored.txt) else (echo   No files changed by this run.)
rem Compiled classes whose source was put back (a test the agent wrote) would still run in the next mvnw test, and
rem classes compiled from the agent's change would stay, because the files put back keep their older date
"%JAVA%" "%HERE%tools\CleanStaleClasses.java" --app "%APP%" --restored "%OUT%\%~1-restored.txt"
exit /b 0

:report
rem The reports written during this run are moved to the results, named after the prompt and run, so the next run
rem can't read them: the recorder's (debug-reports) and those of the investigation-report skill (agent-reports).
rem The folders are emptied before each run, so everything in them now is from this run. Two-step runs write one
rem report for both answers.
for %%d in (debug-reports agent-reports) do if exist "%APP%\%%d\*.html" (
  for /f "delims=" %%r in ('dir /b "%APP%\%%d\*.html"') do move /y "%APP%\%%d\%%r" "%OUT%\%~1-%%r" >nul
)
exit /b 0

:moveold
rem Anything left in debug-reports or agent-reports (an earlier round, a manual run) goes to results\<round>\earlier-reports
for %%d in (debug-reports agent-reports) do (
  dir /b "%APP%\%%d" 2>nul | findstr "." >nul && (
    robocopy "%APP%\%%d" "%OUT%\earlier-reports\%~1\%%d" /E /MOVE /NJH /NJS /NDL /NFL /NP >nul
    mkdir "%APP%\%%d" 2>nul
    echo   Moved earlier files out of %%d to %OUT%\earlier-reports\%~1\%%d, so this run can't read them.
  )
)
exit /b 0

:freeports
rem ShopFlow 8080, Back Office 8082
for /f "usebackq tokens=1,2" %%p in (`powershell -NoProfile -Command "Get-NetTCPConnection -State Listen -LocalPort 8080,8082 -ErrorAction SilentlyContinue | ForEach-Object { '' + $_.LocalPort + ' ' + $_.OwningProcess }"`) do (
  echo   Port %%p was still in use ^(process %%q, left from before^): stopping it so this run starts clean.
  powershell -NoProfile -Command "Stop-Process -Id %%q -Force -ErrorAction SilentlyContinue"
)
exit /b 0
exit /b 0
