# Agentic Debugging in Java with Claude Code: course prep kit

Tools for preparing the course; you don't need this to take the course. The course material (lessons, prompts,
solutions) is in **agentic-debugging-java-claude-intellij-course**, the applications in
**agentic-debugging-java-claude-intellij-demos**.

This kit runs the course prompts with Claude Code against the demo applications, checks every fix independently of
the agent, and checks that every scenario's problem is still in the applications.

## What's inside

| Folder or file | What it is |
|---|---|
| `run-round.cmd` | Runs the course prompts one after another with Claude Code and collects the answers, reports and costs |
| `run-lesson.cmd` | Runs one prompt (one lesson or exercise, debug or fix) and says at every step what it does: the prompt, the checks before the run, the cost, whether a program was left running or files changed, the timeline and the answer. It changes nothing on its own |
| `scenarios.txt` | Which check confirms each scenario's problem (one line per scenario), for the fix runs |
| `followup/` | The follow-up asking for the fix, for `run-round.cmd 1 twostep`: one per scenario where the fix needs more words, `default.txt` for the rest |
| `tools/ValidateFix.java` | Called by `run-round.cmd` after a fix run: checks the fix independently of the agent. Plain Java (JDK 21 or later), no PowerShell |
| `tools/CleanStaleClasses.java` | Called by `run-round.cmd` before and after every run: deletes compiled classes in `target` whose source file is gone (a test the agent wrote that the script put back), deletes the compiled classes of every module with files put back from the baseline (so the agent's fix is compiled away), and empties `target/surefire-reports` and `target/failsafe-reports`, so each run sees only its own test reports |
| `tools/RunTimeline.java` | Called by `run-round.cmd` after every run: copies Claude Code's session file for the run and writes `<prompt>-run<N>-timeline.md`, where the time went. Also runs on its own: `java tools\RunTimeline.java` in a project folder writes `agent-timeline.md` for the latest session there |
| `timeline-now.cmd` | The timeline of the latest Claude Code session in the demo application (or a folder you name), while the agent works or afterwards; written to `results\timeline-now\<date-time>\` and opened in the browser |
| `tools/LiveSteps.java` | Called by `run-lesson.cmd` during the run: prints one line per step from Claude Code's live output (`--output-format stream-json`), keeps the run's live page `run.html` up to date, and saves the final result as `result.json`. Also writes the page of `timeline-now.cmd` |
| `tools/RunSummary.java` | Called by `run-round.cmd` after every run: writes the answer as text and adds the run to the round's `summary.csv`, with Claude Code's cost estimate |
| `tools/CourseReadme.java` | Writes the "Lessons and exercises" section of the course repository's README.md from its COURSE.md and `prompts/lessons/` and `prompts/exercises/`, so the README and the prompt files never drift apart. Run it after changing a prompt or the order: `java tools\CourseReadme.java --course ..\agentic-debugging-java-claude-intellij-course` (`--check` only says whether it is up to date) |
| `checks/` | Tests that confirm each scenario's problem is still there: scenario checks and the browser tests of the symptoms, under the application's paths |
| `check-solutions.cmd` | Applies the course's solutions to a copy of the application and runs the normal tests and the fix checks there: all must pass |
| `tools/FixChecks.java` | Reads the fix checks' results for `check-scenarios.cmd` (each must fail on the code as it is) and `check-solutions.cmd` (all must pass with the solutions) |
| `check-scenarios.cmd` | Copies `checks/` into the application, runs them, and removes them again |
| `results/` | Created by `run-round.cmd`, one folder per round; by `run-lesson.cmd`, one folder per run under `results\lessons\` (and `results\lessons\current.html`, the latest run's page); by `timeline-now.cmd` under `results\timeline-now\` (in `.gitignore`) |

The results contain your project paths and Claude Code's answers: they stay on your computer and are not committed.

## Place the three repositories side by side

```
C:\agentic-lab\agentic-debugging-java-claude-intellij-demos
C:\agentic-lab\agentic-debugging-java-claude-intellij-course
C:\agentic-lab\agentic-debugging-java-claude-intellij-course-prep
```

`run-round.cmd` finds the application and the course next to this folder. If they are somewhere else, set `APP_DIR`
(the application) or `COURSE_DIR` (the course repository) first.

The Spring Petclinic prompts (`petclinic-*`) run only against the Petclinic copy:

```
set "APP_DIR=C:\agentic-lab\spring-petclinic-agentic-debugging-by-claude" & run-round.cmd 1 petclinic
```

Petclinic has no line in `scenarios.txt` yet, so its fix runs are not checked independently.

## Run one lesson

`run-lesson.cmd` runs one prompt and shows everything on the way. Use it for the course's lessons, one at a time;
use `run-round.cmd` for batches.

```
run-lesson.cmd regional-price                                       the debugging prompt, Haiku
run-lesson.cmd regional-price fix                                   the fix prompt: the agent may change code
set "AGENT_MODEL=claude-sonnet-5-5" && run-lesson.cmd regional-price   another model
set "RUN_LABEL=router" && run-lesson.cmd regional-price               a label at the end of the results folder
```

It takes `<scenario>-debug.txt` or `<scenario>-fix.txt` from the course repository's `prompts\lessons\` (or else
`prompts\exercises\`) and prints, in this order:

1. the demo application's folder, the prompt file, the model, the allowed tools and the results folder;
2. the prompt itself;
3. the checks before the run: Claude Code reaches IntelliJ IDEA's MCP server `idea`; ports 8080 (ShopFlow) and 8082
   (Back Office) are free; the demo application has no local changes (from git). A busy port or no IntelliJ IDEA
   stops the script; local changes ask whether to run anyway;
4. when the prompt was submitted, then every step as it happens (one line per tool call, the agent's text, and
   failed steps, from `tools\LiveSteps.java`), and when Claude Code finished;
5. how long it took, the turns, Claude Code's cost estimate and the session id;
6. the checks after the run: whether a program still listens on 8080 or 8082 (the agent left it running) and which
   files the run changed;
7. the agent's whole answer.

**The live page.** The same, and more, is in `run.html` in the run's folder: the settings, the prompt, the checks,
a table of the steps (time, how long, step, first line of the result; failed steps in red, the agent's text in blue),
then the result, the agent's answer and the full timeline. While the agent works the page reloads itself every 5
seconds; at the end it stops reloading. `results\lessons\current.html` is always a copy of the latest run's page, so
one browser tab can stay on it for every run.

**The timeline at any moment.** `timeline-now.cmd` writes the timeline of the latest Claude Code session in the demo
application, while the agent is still working or afterwards, to `results\timeline-now\<date-time>\` and opens it in
the browser. Useful for a run started by hand in Claude Code, outside `run-lesson.cmd`.

It changes nothing on its own: it stops no program, puts no file back and doesn't touch breakpoints. Delete the
breakpoints in IntelliJ IDEA yourself before the run (Run, View Breakpoints), and reset files the agent changed with
GitHub Desktop.

Each run gets its own folder, `results\lessons\<date-time>-<scenario>-<debug|fix>-<model>[-<label>]\`, with
`prompt.txt` (as sent), `answer.txt`, `result.json` (Claude Code's result: cost, turns, session id), `stream.jsonl`
(every step as Claude Code reported it), `run.html` (the live page) and the parts it is made of (`header.txt`,
`checks.txt`, `steps.html`, `after.txt`), `timeline.md` (where the time
went), `session.jsonl` (Claude Code's session file) and `errors.txt` (only when Claude Code printed errors).

## Run a round of prompts

1. Open the application in IntelliJ IDEA with Agent Debug Recorder, run **Set Up Agent Recording** once, and make
   sure no program of the application is running.
2. The first time, the script makes a baseline copy of the application next to it
   (`agentic-debugging-java-claude-intellij-demos-baseline`), so start from the application as it should be. Before
   every run it compares the application with the baseline. If they differ, it lists the files, keeps a copy of
   the application as it was in `results\<round>\demo-before-<prompt>-run<N>`, puts the baseline back and runs.
   No git is needed.
   It also stops at once, before the round, before every run and before a follow-up, when Claude Code cannot reach IntelliJ IDEA's MCP server `idea` (as `claude mcp list` shows it), so no run is spent
   without IntelliJ IDEA.
3. In a command prompt in this folder. Debugging only is the default; fix and verify runs only with `fix` or
   `twostep`:

```
run-round.cmd                           the debugging prompts once (no fix, no browser tests)
run-round.cmd 3                         the same, three times
run-round.cmd 1 failed-order            debugging only, the failed-order prompts
run-round.cmd 1 debug failed-order      the same, said explicitly
run-round.cmd 1 fix                     the fix prompts once: fix and verify in one prompt, each fix checked afterwards
run-round.cmd 1 fix failed-order        the same for failed-order only
run-round.cmd 1 twostep                 debugging, then the fix as a follow-up in the same conversation
run-round.cmd 1 twostep failed-order    the same for failed-order only
run-round.cmd 1 e2e                     the browser-test prompts (-playwright and -selenium in the name)
run-round.cmd 1 e2e-debug               the browser-test prompts, debugging only
run-round.cmd 1 fix lessons             the lessons' fix prompts (prompts\lessons\; not missing-order-playwright, a browser test)
run-round.cmd 1 e2e lessons             the lessons' browser-test prompts (missing-order-playwright)
run-round.cmd 1 fix exercises           the exercises' fix prompts
```

Runs use Haiku (`claude-haiku-5-5`) and stop after 120 turns per Claude Code call (`MAX_TURNS` changes it; the fix runs
so far took about 40 to 75). To run with another model, set `AGENT_MODEL` in the same line (with the quotes, so no
space ends up in the name):

```
set "AGENT_MODEL=claude-sonnet-5-5" & run-round.cmd 1 failed-order
```

Every `claude` call then gets `--model` with that name, and the round's folder ends in it
(`results\<date-time>-claude-sonnet-5-5`), so rounds with different models sit side by side. The setting stays in that
command prompt: clear it with `set "AGENT_MODEL="` or open a new one to go back to Haiku.

To keep a set of runs apart, for example runs made with IntelliJ's MCP server in router mode, set `RUN_LABEL`; it is
added to the end of the folder's name (`results\<date-time>-claude-haiku-5-5-router`):

```
set "RUN_LABEL=router" & run-round.cmd 1 fix regional-price
```

The browser tests (`e2e-playwright`, `e2e-selenium`) are only in IntelliJ IDEA when their Maven profile is ticked, so
their prompts run separately: tick the profile in the Maven tool window and reload first. The script reminds you and
waits for a key.

Each run writes Claude Code's answer to `results\<date-time>\<prompt>-run<N>.txt` and **moves** the HTML report the
recorder wrote during the run there, as `<prompt>-run<N>-<report>.html`, together with any report of the
investigation-report skill (`agent-reports`). Nothing stays in the application, so no later run's agent can read an
earlier answer.

Each run also starts clean:

- Anything still in the application's `debug-reports` or `agent-reports` (from a manual run, say) is moved to
  `results\<date-time>\earlier-reports\<prompt>-run<N>\` first, so it stays available for review.
- A program still listening on port 8080 (ShopFlow) or 8082 (Back Office) is stopped, so the agent starts and sets up
  the program itself.
- Claude Code's auto memory is off for the runs (`CLAUDE_CODE_DISABLE_AUTO_MEMORY=1`).
- Breakpoints left in IntelliJ IDEA are **not** removed by the script (they are part of IntelliJ IDEA's project state):
  remove them before a round (Run > View Breakpoints). The recorder's report lists the breakpoints there were at the
  start.

After every run the script puts the application
back to the baseline and lists the files it put back in `<prompt>-run<N>-restored.txt` (empty when the agent
changed nothing). Compiled classes whose source is gone (a test the agent wrote) are deleted from `target` too, so
the next run's `mvnw test` does not run them. To change the application on purpose, change the baseline too, or delete the baseline folder so
the next run makes a new one.

Every run adds a row to `results\<date-time>\summary.csv` (opens in Excel): prompt, run, start and end time, how
long it took, **Claude Code's cost estimate** (`cost_usd`; for a two-step run also `cost_debug_usd` and `cost_fix_usd`),
the number of turns and the agent's own time, the files it changed, and for a fix whether the problem is gone and the
other tests still pass. The cost comes from `claude -p --output-format json` (`total_cost_usd`); Claude Code calls it a
client-side estimate that can differ from the bill. A resumed conversation reports its whole total, so the fix step's
cost is its total minus the debugging step's. The raw JSON stays in `<prompt>-run<N>.json`, the answer in
`<prompt>-run<N>.txt`, and anything Claude Code printed as an error in `<prompt>-run<N>-errors.txt` (only when there was
some).

### Where the time went: `<prompt>-run<N>-timeline.md`

Without the recorder there is no Timeline, so every run also gets one from Claude Code itself. Claude Code keeps every
conversation as a session file (`%USERPROFILE%\.claude\projects\<project>\<session id>.jsonl`), one line per message,
tool call and result, each with a timestamp. After each run, `tools\RunTimeline.java` copies that file to
`<prompt>-run<N>-session.jsonl` and writes `<prompt>-run<N>-timeline.md`:

- the totals: start, end, how long, tokens, Claude Code's cost estimate;
- where the time went: IntelliJ IDEA (its MCP tools: debugger, run, build), shell commands, reading files, changing
  files, and the model itself (thinking and writing between steps);
- the 10 slowest steps;
- every step, with its clock time, how long it took and the first line of its result (an `ERROR` when it failed).
  When the agent asks for several steps at once, Claude Code may run them one after another, so a step counts from the
  result before it ("after #n"): no time is counted twice and the shares add up to 100%;
- the prompt and the agent's last answer, or a note when the session file ends before the answer (the run was stopped,
  or it went on in another session file).

Two steps of one run (twostep) are one session, so they share one timeline. The session file is Claude Code's own, not
a documented format: a later Claude Code version may change it, and then the tool needs an update.

The tool also runs on its own, without the script, for example after a manual run: in the folder where Claude Code was
started, `java <prep>\tools\RunTimeline.java` writes `agent-timeline.md` for the latest session there
(`--session <id>` for another one, `--out <file>` for another file).

## Fix and validate

A prompt whose name ends in `-fix` asks the agent to find the cause, fix it and show that it works. After the run,
`tools/ValidateFix.java` checks the fix without relying on the agent's own words, before the code is put back. It is
plain Java (run by the JDK's source launcher, `java tools/ValidateFix.java ...`) and uses the application's Maven
wrapper (`mvnw.cmd` on Windows, `mvnw` elsewhere); tested on Windows 11:

1. The scenario's check (from `scenarios.txt`) runs. It passes while the problem is there, so after a working fix at
   least one of its tests must fail: "Problem gone: YES". If all still pass, the fix did not work; if the check could
   not run (a compile error), it says so.
2. The scenario's **fix check** runs, when it has one (`<Name>FixCheckTest` next to `<Name>ScenarioCheckTest`, tag
   `fix-check`; the lessons' six scenarios have one). It describes the **complete** correct behaviour, so every one of
   its tests must pass: "Fix complete: YES". A fix that removes only part of the problem (an order no longer saved but
   the stock still changed; only one of two ways into checkout fixed) passes step 1 but fails here.
3. The normal tests run (`mvnw verify`, without the tests tagged `flaky`). They must still pass.
4. For a scenario with a browser test (missing-order-playwright, missing-order-selenium, regional-price-selenium), that test runs in its module with the profile of the same name
   (`e2e-playwright`, or `e2e-selenium` when `scenarios.txt` says so) and must pass.

The result is in `<prompt>-run<N>-verified.txt`, with the Maven output in `-check.log`, `-fixcheck.log`, `-tests.log`
and `-browser.log`; `summary.csv` has a `fix_complete` column.

The fix checks are checked themselves, both ways:

- `check-scenarios.cmd` runs them on the application as it is: each one must have at least one failing test, so it
  really tests the problem.
- `check-solutions.cmd` copies the application to `%TEMP%\agentic-debugging-solutions-check`, applies the course
  repository's `solutions\`, and runs the normal tests and the fix checks there: all must pass, so the fix checks can
  be met and the solutions are complete. The application itself is not touched. The check is removed again afterwards, and the application is put back to the baseline.

To add a scenario: its prompts in the course repository's `prompts\lessons\` or `prompts\exercises\`, its check in `checks\` under the application's
path (a scenario check and, if you can, a fix check), and one line in `scenarios.txt`.

## Two steps: debug, then fix in the same conversation

`run-round.cmd 1 twostep` runs each debugging prompt (not the browser-test ones) and then, in the same Claude Code
conversation, the follow-up from `followup\<scenario>.txt` (or `default.txt`): "Now fix it and show me that it
works." The first step is read-only; the follow-up may change code. The session gets a known ID (`--session-id`) and
the follow-up resumes it (`--resume`; `--continue` skips sessions started with `-p`), so the recorder writes one
report for both answers, as when you reply in the same conversation. The fix is then checked as after a `-fix`
prompt. The answers are in `<prompt>-run<N>.txt` and `<prompt>-run<N>-followup.txt`.

Requires Claude Code 2.1.259 or later (`claude --version`).

## Check that every scenario's problem is still there

After changing the application, check that the scenarios still reproduce. Stop ShopFlow first.

```
check-scenarios.cmd            the scenario checks: all should pass; the fix checks: each should fail
check-solutions.cmd            the course's solutions on a copy: normal tests and fix checks should all pass
check-scenarios.cmd browser    also the symptoms in the browser (Playwright): all should fail
```

The checks are copied into the application only while they run, and removed afterwards.

## Licence

[Apache License 2.0](LICENSE)
