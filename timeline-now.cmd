@echo off
rem Where the agent's time went, at any moment: writes the timeline of the latest Claude Code session in a folder,
rem while the agent is still working or after it has finished, and opens it in the browser.
rem
rem   timeline-now.cmd                      the latest session in the demo application's folder
rem   timeline-now.cmd C:\some\project      the latest session in that folder
rem
rem The demo application is ..\agentic-debugging-java-claude-intellij-demos (or APP_DIR). Results:
rem results\timeline-now\<date-time>\ with timeline.md, timeline.html and session.jsonl (Claude Code's session file).
rem Run it as often as you like; each run gets its own folder.

setlocal EnableExtensions
chcp 65001 >nul
set "HERE=%~dp0"
set "PROJ=%~1"
if not defined PROJ if defined APP_DIR set "PROJ=%APP_DIR%"
if not defined PROJ set "PROJ=%HERE%..\agentic-debugging-java-claude-intellij-demos"
for %%a in ("%PROJ%") do set "PROJ=%%~fa"
for %%a in ("%PROJ%") do set "PROJNAME=%%~nxa"
if defined JAVA_HOME (set "JAVA=%JAVA_HOME%\bin\java") else (set "JAVA=java")
for /f %%t in ('powershell -NoProfile -Command "Get-Date -Format yyyyMMdd-HHmmss"') do set "STAMP=%%t"
set "OUT=%HERE%results\timeline-now\%STAMP%"
for %%a in ("%OUT%") do set "OUT=%%~fa"
mkdir "%OUT%" 2>nul

echo Project  : %PROJ%
"%JAVA%" "%HERE%tools\RunTimeline.java" --project "%PROJ%" --out "%OUT%\timeline.md" --copy "%OUT%\session.jsonl"
if errorlevel 1 (
  echo STOPPED: no timeline, see above.
  exit /b 1
)
"%JAVA%" "%HERE%tools\LiveSteps.java" --render --dir "%OUT%" --page timeline.html --title "Timeline now: %PROJNAME%"
echo Timeline : %OUT%\timeline.md
echo Page     : %OUT%\timeline.html
start "" "%OUT%\timeline.html"
exit /b 0
