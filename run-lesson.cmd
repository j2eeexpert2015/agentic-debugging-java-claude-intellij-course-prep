@echo off
rem Runs ONE course prompt against the demo application with Claude Code, and says at every step what it does:
rem where the prompt comes from, the prompt itself, the checks before the run, when it was submitted and finished,
rem the cost, whether the agent left a program running or changed files, the timeline, and the agent's answer.
rem For batches of prompts (several scenarios, several runs each, fixes checked independently) use run-round.cmd.
rem
rem   run-lesson.cmd regional-price              the debugging prompt (regional-price-debug.txt), Haiku
rem   run-lesson.cmd regional-price fix          the fix prompt (regional-price-fix.txt): the agent may change code
rem   set "AGENT_MODEL=claude-sonnet-5-5" && run-lesson.cmd regional-price
rem   set "RUN_LABEL=router" && run-lesson.cmd regional-price      a label at the end of the results folder's name
rem
rem The prompt is <scenario>-debug.txt or <scenario>-fix.txt in the course repository next to this folder
rem (..\agentic-debugging-java-claude-intellij-course, or COURSE_DIR), in prompts\lessons\ or else prompts\exercises\.
rem The demo application is ..\agentic-debugging-java-claude-intellij-demos (or APP_DIR).
rem
rem Unlike run-round.cmd, this script changes nothing on its own (Ayan, 10 Dec 08:58):
rem   - a program still listening on port 8080 (ShopFlow) or 8082 (Back Office) stops the script: you close it;
rem   - files the agent changed stay as they are and are listed: you look at them, then reset with GitHub Desktop;
rem   - breakpoints in IntelliJ IDEA are not touched: delete them yourself before the run (Run, View Breakpoints).
rem
rem Results: results\lessons\<date-time>-<scenario>-<debug|fix>-<model>[-<label>]\ with
rem   prompt.txt      the prompt as sent          answer.txt      the agent's answer
rem   result.json     Claude Code's result (cost, turns, session id)   stream.jsonl   every step as Claude Code reported it
rem   timeline.md     where the time went (tools\RunTimeline.java)    session.jsonl   Claude Code's session file
rem   errors.txt      what Claude Code printed as errors (only when there was something)
rem   run.html        the live page: the window's text, every step as it happens, the result, the answer and the
rem                   timeline; it reloads itself every 5 seconds while the agent works. results\lessons\current.html
rem                   is a copy that is always the latest run's, so one browser tab can stay on it.
rem   header.txt, checks.txt, steps.html, after.txt   the parts the page is made of

setlocal EnableExtensions
chcp 65001 >nul
set "HERE=%~dp0"
if defined APP_DIR (set "APP=%APP_DIR%") else (set "APP=%HERE%..\agentic-debugging-java-claude-intellij-demos")
if defined COURSE_DIR (set "COURSE=%COURSE_DIR%") else (set "COURSE=%HERE%..\agentic-debugging-java-claude-intellij-course")
for %%a in ("%APP%") do set "APP=%%~fa"
for %%a in ("%COURSE%") do set "COURSE=%%~fa"

set "SCENARIO=%~1"
set "MODE=%~2"
if "%MODE%"=="" set "MODE=debug"
if "%SCENARIO%"=="" goto :usage
if /i not "%MODE%"=="debug" if /i not "%MODE%"=="fix" goto :usage

set "FILE=%COURSE%\prompts\lessons\%SCENARIO%-%MODE%.txt"
if not exist "%FILE%" set "FILE=%COURSE%\prompts\exercises\%SCENARIO%-%MODE%.txt"
if not exist "%FILE%" (
  echo STOPPED: no prompt %SCENARIO%-%MODE%.txt in "%COURSE%\prompts\lessons" or "%COURSE%\prompts\exercises".
  exit /b 1
)
if not exist "%APP%\pom.xml" (
  echo STOPPED: the demo application was not found in "%APP%". Set APP_DIR to its folder.
  exit /b 1
)
if not defined AGENT_MODEL set "AGENT_MODEL=claude-haiku-5-5"
if not defined MAX_TURNS set "MAX_TURNS=120"
if defined JAVA_HOME (set "JAVA=%JAVA_HOME%\bin\java") else (set "JAVA=java")
rem Debugging only: no file-editing tools. A fix prompt may change code.
if /i "%MODE%"=="fix" (set "TOOLS=Bash,Read,Grep,Glob,Edit,Write,MultiEdit,mcp__idea") else (set "TOOLS=Bash,Read,Grep,Glob,mcp__idea")
for /f %%t in ('powershell -NoProfile -Command "Get-Date -Format yyyyMMdd-HHmm"') do set "STAMP=%%t"
set "OUT=%HERE%results\lessons\%STAMP%-%SCENARIO%-%MODE%-%AGENT_MODEL%"
if defined RUN_LABEL set "OUT=%OUT%-%RUN_LABEL%"
for %%a in ("%OUT%") do set "OUT=%%~fa"

mkdir "%OUT%" 2>nul
rem The live page: run.html in the run's folder, and a copy that is always the latest run's
set "CUR=%HERE%results\lessons\current.html"
set "PAGE="%JAVA%" "%HERE%tools\LiveSteps.java" --dir "%OUT%" --title "%SCENARIO% (%MODE%), %AGENT_MODEL%" --current "%CUR%""

rem What the window shows is also written to files in the run's folder, for the page: header.txt, checks.txt, after.txt
> "%OUT%\header.txt" (
  echo === run-lesson: %SCENARIO% ^(%MODE%^) ===
  echo Demo application : %APP%
  echo Prompt file      : %FILE%
  echo Model            : %AGENT_MODEL%   ^(at most %MAX_TURNS% turns^)
  echo Tools allowed    : %TOOLS%
  echo Results          : %OUT%
  echo Live page        : %OUT%\run.html
  echo                    ^(the latest run is also in %CUR%^)
  echo.
  echo --- The prompt ---
  type "%FILE%"
)
echo.
type "%OUT%\header.txt"
echo.
echo.
echo --- Checks before the run ---
set "STOP="
call :checks > "%OUT%\checks.txt"
type "%OUT%\checks.txt"
if defined STOP (
  > "%OUT%\after.txt" echo STOPPED before the run: see the checks. Nothing was started.
  %PAGE% --render
  echo.
  type "%OUT%\after.txt"
  exit /b 1
)
if defined CHANGED (
  echo.
  choice /c YN /m "The demo application has local changes (listed above). Run anyway"
  if errorlevel 2 (
    > "%OUT%\after.txt" echo Stopped: the demo application had local changes. Nothing was started.
    %PAGE% --render
    echo Stopped. Nothing was started.
    exit /b 1
  )
)

rem The prompt file may be wrapped over several lines: they are joined with spaces into one prompt.
set "PROMPT="
rem The joined prompt is also saved as prompt.txt, written by PowerShell so that any character in it is safe.
for /f "usebackq delims=" %%p in (`powershell -NoProfile -Command "$p = (((Get-Content -Encoding UTF8 -LiteralPath '%FILE%') -join ' ') -replace '\s+',' ').Trim(); [IO.File]::WriteAllText('%OUT%\prompt.txt', $p); $p"`) do set "PROMPT=%%p"
rem No run may learn from an earlier one: Claude Code's auto memory off (official setting)
set "CLAUDE_CODE_DISABLE_AUTO_MEMORY=1"

echo.
echo --- Running ---
set "T=%TIME: =0%"
echo %T:~0,8%  Prompt submitted to Claude Code in "%APP%".
echo           Every step is shown below and on the live page: %OUT%\run.html
pushd "%APP%"
rem Claude Code reports every step as it happens (stream-json). tools\LiveSteps.java prints one line per step, updates
rem the live page after each one, and saves the final result as result.json, as --output-format json would have
rem written it; stream.jsonl keeps every line.
claude -p "%PROMPT%" --output-format stream-json --verbose --allowedTools "%TOOLS%" --model %AGENT_MODEL% --max-turns %MAX_TURNS% --permission-prompts none 2> "%OUT%\errors.txt" | %PAGE%
popd
set "T=%TIME: =0%"
echo %T:~0,8%  Claude Code has finished.

echo.
echo --- Result ---
call :result > "%OUT%\after.txt"
type "%OUT%\after.txt"
%PAGE% --render
echo.
echo --- The agent's answer ---
if exist "%OUT%\answer.txt" type "%OUT%\answer.txt"
echo.
echo === Done: %SCENARIO% (%MODE%), results in %OUT% ===
echo     Page: %OUT%\run.html
exit /b 0

:usage
echo Usage: run-lesson.cmd ^<scenario^> [debug^|fix]
echo   for example: run-lesson.cmd regional-price
echo   The scenarios are the prompt names in the course repository's prompts\lessons and prompts\exercises,
echo   without -debug.txt or -fix.txt.
exit /b 1

:checks
rem The checks before the run. Sets STOP when the run can't start, CHANGED when the demo application has local changes.
call :ideacheck
rem Not in a ( ) block: the line from claude mcp list holds brackets, which would end such a block
if defined MCP_OK echo IntelliJ IDEA MCP server "idea"    : connected
if not defined MCP_OK echo IntelliJ IDEA MCP server "idea"    : NOT reachable
if not defined MCP_OK if defined MCP_LINE echo   claude mcp list says: "%MCP_LINE%"
if not defined MCP_OK echo   Open the demo application in IntelliJ IDEA with its MCP server on, then run this again.
if not defined MCP_OK set "STOP=1"
call :ports "before"
if defined PORTS_BUSY set "STOP=1"
call :changes "before"
echo Reminder: delete all breakpoints in IntelliJ IDEA first (Run, View Breakpoints); this script can't see them.
exit /b 0

:result
rem What the run gave: time, turns, cost, the checks after the run, and where its files are.
for %%z in ("%OUT%\errors.txt") do if %%~zz==0 del "%OUT%\errors.txt"
if exist "%OUT%\errors.txt" echo Claude Code printed errors: see %OUT%\errors.txt
set "SID="
for /f "usebackq delims=" %%l in (`powershell -NoProfile -Command "try { $j = Get-Content -Raw -Encoding UTF8 -LiteralPath '%OUT%\result.json' | ConvertFrom-Json; [IO.File]::WriteAllText('%OUT%\answer.txt', [string]$j.result); $s = [int]($j.duration_ms / 1000); $m = [math]::Floor($s / 60); 'Took ' + $m + ' min ' + ($s - 60 * $m) + ' s - turns ' + $j.num_turns + ' - cost $' + ('{0:N4}' -f $j.total_cost_usd) + ' - session ' + $j.session_id } catch { 'Claude Code gave no readable result: see result.json and errors.txt' }"`) do echo %%l
for /f "usebackq delims=" %%s in (`powershell -NoProfile -Command "try { (Get-Content -Raw -Encoding UTF8 -LiteralPath '%OUT%\result.json' | ConvertFrom-Json).session_id } catch { '' }"`) do set "SID=%%s"
call :ports "after"
if defined PORTS_BUSY echo   The agent left a program running: stop it before the next run.
call :changes "after"
if defined SID "%JAVA%" "%HERE%tools\RunTimeline.java" --session %SID% --project "%APP%" --result "%OUT%\result.json" --out "%OUT%\timeline.md" --copy "%OUT%\session.jsonl" >nul
if not defined SID echo No session id in result.json, so no timeline.
echo Answer   : %OUT%\answer.txt
if exist "%OUT%\timeline.md" echo Timeline : %OUT%\timeline.md
if exist "%OUT%\session.jsonl" echo Session  : %OUT%\session.jsonl
exit /b 0

:ideacheck
rem Claude Code must reach IntelliJ IDEA's MCP server "idea" from the demo application's folder.
rem One line per server, "idea: http://127.0.0.1:64343/stream (HTTP) - ... Connected" when it is reachable; the line
rem is looked at without a pipe or a ( ) block, because its brackets would break either.
set "MCP_OK="
set "MCP_LINE="
pushd "%APP%"
for /f "usebackq delims=" %%m in (`claude mcp list 2^>nul ^| findstr /b /i /c:"idea:"`) do set "MCP_LINE=%%m"
popd
if defined MCP_LINE set "MCP_REST=%MCP_LINE:Connected=%"
if defined MCP_LINE if not "%MCP_REST%"=="%MCP_LINE%" set "MCP_OK=1"
exit /b 0

:ports
rem Which program listens on ShopFlow's (8080) or the Back Office's (8082) port. Nothing is stopped.
set "PORTS_BUSY="
for /f "usebackq tokens=1,2,3" %%p in (`powershell -NoProfile -Command "Get-NetTCPConnection -State Listen -LocalPort 8080,8082 -ErrorAction SilentlyContinue | ForEach-Object { '' + $_.LocalPort + ' ' + $_.OwningProcess + ' ' + (Get-Process -Id $_.OwningProcess -ErrorAction SilentlyContinue).ProcessName }"`) do (
  echo Port %%p %~1 the run           : IN USE by %%r ^(process %%q^)
  set "PORTS_BUSY=1"
)
if not defined PORTS_BUSY echo Ports 8080 and 8082 %~1 the run : free
exit /b 0

:changes
rem Files changed in the demo application, from git (local changes against its last commit).
set "CHANGED="
where git >nul 2>nul
if errorlevel 1 (
  echo Files changed %~1 the run       : not checked ^(git is not on the PATH^)
  exit /b 0
)
for /f "usebackq delims=" %%c in (`git -C "%APP%" status --short 2^>nul`) do set "CHANGED=1"
if not defined CHANGED (
  echo Files changed %~1 the run       : none
  exit /b 0
)
echo Files changed %~1 the run       :
git -C "%APP%" status --short
exit /b 0
