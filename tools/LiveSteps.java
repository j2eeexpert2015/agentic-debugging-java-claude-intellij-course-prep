import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Shows what Claude Code is doing while it runs, in the console and on a page that updates itself.
 *
 * <p>Live: reads Claude Code's live output ({@code claude -p ... --output-format stream-json --verbose}, one JSON
 * event per line) from standard input and prints one line per step: the tools the agent calls (named as in
 * {@code RunTimeline}'s timeline), the text it writes, and failed steps. After every event it writes the run's page,
 * {@code run.html} in the run's folder, which reloads itself every 5 seconds. The final result event (cost, turns,
 * session id, answer) is saved as {@code result.json}, as {@code --output-format json} would have written it, and
 * every line as {@code stream.jsonl}.
 * <pre>
 *   claude -p "..." --output-format stream-json --verbose ... | java LiveSteps.java --dir &lt;run folder&gt; [--current &lt;file&gt;]
 * </pre>
 *
 * <p>Page only: {@code java LiveSteps.java --render --dir <folder> [--live] [--page <name>] [--title <text>]
 * [--current <file>]} writes the page from the files in the folder, without reading standard input. Without
 * {@code --live} the page is final and stops reloading.
 *
 * <p>The page is made of what is in the folder: {@code header.txt} and {@code checks.txt} (the console's text before
 * the run), {@code steps.html} (the steps, written live), {@code after.txt} (the console's text after the run),
 * {@code answer.txt} and {@code timeline.md}. A missing file is left out. {@code --current} also copies the page there.
 *
 * <p>The events are Claude Code's own and not a documented format: a line this tool does not understand is skipped.
 *
 * @author Ayan Dutta
 */
public final class LiveSteps {

    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss");

    /** One row of the steps table: a tool call, or text the agent wrote. */
    static final class Row {
        String at;
        long arrived;
        String what;
        String result = "";
        long ms = -1;
        boolean error;
        boolean text;
    }

    public static void main(String[] args) throws IOException {
        Map<String, String> opt = new HashMap<>();
        for (int i = 0; i < args.length; i++) {
            String k = args[i].replaceFirst("^--", "");
            if (k.equals("render") || k.equals("live")) opt.put(k, "true");
            else if (i + 1 < args.length) opt.put(k, args[++i]);
        }
        Path dir = Path.of(opt.getOrDefault("dir", "."));
        String page = opt.getOrDefault("page", "run.html");
        String title = opt.getOrDefault("title", "Agent run");
        Path current = opt.containsKey("current") ? Path.of(opt.get("current")) : null;
        if (opt.containsKey("render")) {
            render(dir, page, title, opt.containsKey("live"), "", current);
            return;
        }
        live(dir, page, title, current);
    }

    private static void live(Path dir, String page, String title, Path current) throws IOException {
        PrintStream out = new PrintStream(System.out, true, System.out.charset()) {
            @Override
            public void println(String x) {
                // plain characters, so every console code page shows them
                super.println(x.replace(" \u00b7 ", " - ").replace("\u2026", "..."));
            }
        };
        Files.createDirectories(dir);
        Writer stream = Files.newBufferedWriter(dir.resolve("stream.jsonl"), StandardCharsets.UTF_8);
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        List<Row> rows = new ArrayList<>();
        Map<String, Row> pending = new HashMap<>();
        String started = CLOCK.format(LocalTime.now());
        boolean result = false;
        String line;
        render(dir, page, title, true, "Running since " + started + ".", current);
        while ((line = in.readLine()) != null) {
            stream.write(line);
            stream.write('\n');
            stream.flush();
            if (line.isBlank()) continue;
            Object o = Json.parseOrNull(line);
            if (!(o instanceof Map<?, ?> e)) {
                out.println("          " + clip(line, 160));
                continue;
            }
            String now = CLOCK.format(LocalTime.now());
            long nowMs = System.currentTimeMillis();
            Object type = e.get("type");
            boolean sub = e.get("parent_tool_use_id") instanceof String;
            if ("system".equals(type) && "init".equals(e.get("subtype"))) {
                out.println(now + "  Claude Code started: model " + e.get("model") + ", session " + e.get("session_id"));
            } else if ("assistant".equals(type) && e.get("message") instanceof Map<?, ?> msg) {
                for (Map<?, ?> c : items(msg.get("content"))) {
                    Row r = new Row();
                    r.at = now;
                    r.arrived = nowMs;
                    if ("tool_use".equals(c.get("type"))) {
                        Map<?, ?> input = c.get("input") instanceof Map<?, ?> m ? m : Map.of();
                        r.what = describe(String.valueOf(c.get("name")), input, sub);
                        pending.put(String.valueOf(c.get("id")), r);
                    } else if ("text".equals(c.get("type")) && c.get("text") instanceof String t && !t.isBlank()) {
                        r.what = (sub ? "(subagent) " : "") + t.strip();
                        r.text = true;
                    } else continue;
                    rows.add(r);
                    out.println(now + "  " + (r.text ? "Agent: " + clip(r.what, 160) : r.what));
                }
            } else if ("user".equals(type) && e.get("message") instanceof Map<?, ?> msg) {
                for (Map<?, ?> c : items(msg.get("content"))) {
                    if (!"tool_result".equals(c.get("type"))) continue;
                    Row r = pending.remove(String.valueOf(c.get("tool_use_id")));
                    if (r == null) continue;
                    r.ms = nowMs - r.arrived;
                    r.error = Boolean.TRUE.equals(c.get("is_error"));
                    r.result = firstLine(text(c.get("content")));
                    if (r.error) out.println(now + "    ERROR in " + clip(r.what, 60) + ": " + r.result);
                }
            } else if ("result".equals(type)) {
                result = true;
                Files.writeString(dir.resolve("result.json"), line, StandardCharsets.UTF_8);
            }
            writeAtomically(dir.resolve("steps.html"), stepsTable(rows));
            render(dir, page, title, true, "Running since " + started + ". Last update " + now + ".", current);
        }
        stream.close();
        // steps that never got a result (the run ended or was stopped first)
        for (Row r : pending.values()) r.ms = -2;
        writeAtomically(dir.resolve("steps.html"), stepsTable(rows));
        if (!result) out.println("          (Claude Code ended without a result line)");
    }

    // ---- the page ----

    private static String stepsTable(List<Row> rows) {
        StringBuilder b = new StringBuilder("<table class=\"steps\"><tr><th>#</th><th>Time</th><th>Took</th>"
                + "<th>Step</th><th>Result</th></tr>\n");
        int n = 0;
        for (Row r : rows) {
            if (r.text) {
                b.append("<tr class=\"agent\"><td></td><td>").append(r.at).append("</td><td></td><td colspan=\"2\">")
                        .append(markdown(r.what)).append("</td></tr>\n");
                continue;
            }
            String took = r.ms == -2 ? "no result" : r.ms < 0 ? "<span class=\"run\">running\u2026</span>" : dur(r.ms);
            b.append("<tr").append(r.error ? " class=\"err\"" : "").append("><td>").append(++n).append("</td><td>")
                    .append(r.at).append("</td><td>").append(took).append("</td><td>").append(esc(r.what))
                    .append("</td><td>").append(r.error ? "ERROR " : "").append(esc(r.result)).append("</td></tr>\n");
        }
        return b.append("</table>\n").toString();
    }

    static void render(Path dir, String page, String title, boolean live, String status, Path current)
            throws IOException {
        StringBuilder b = new StringBuilder("<!DOCTYPE html>\n<html lang=\"en\"><head><meta charset=\"utf-8\">\n");
        if (live) b.append("<meta http-equiv=\"refresh\" content=\"5\">\n");
        b.append("<title>").append(esc(title)).append(live ? " (running)" : "").append("</title>\n<style>")
                .append(CSS).append("</style></head><body>\n<h1>").append(esc(title)).append("</h1>\n");
        b.append("<p class=\"status ").append(live ? "live" : "done").append("\">")
                .append(live ? "&#9679; " + esc(status) + " This page reloads every 5 seconds."
                        : "Finished. Written " + CLOCK.format(LocalTime.now()) + ".")
                .append("</p>\n");
        String header = read(dir.resolve("header.txt"));
        if (!header.isEmpty()) b.append("<h2>Run</h2>\n<pre>").append(esc(header.strip())).append("</pre>\n");
        String checks = read(dir.resolve("checks.txt"));
        if (!checks.isEmpty()) b.append("<h2>Checks before the run</h2>\n<pre>").append(esc(checks.strip())).append("</pre>\n");
        String steps = read(dir.resolve("steps.html"));
        if (!steps.isEmpty()) b.append("<h2>Steps</h2>\n").append(steps);
        else if (live) b.append("<h2>Steps</h2>\n<p>Waiting for the first step\u2026</p>\n");
        String after = read(dir.resolve("after.txt"));
        if (!after.isEmpty()) b.append("<h2>Result</h2>\n<pre>").append(esc(after.strip())).append("</pre>\n");
        String answer = read(dir.resolve("answer.txt"));
        if (!answer.isEmpty()) b.append("<h2>The agent's answer</h2>\n<div class=\"md\">").append(markdown(answer)).append("</div>\n");
        String timeline = read(dir.resolve("timeline.md"));
        if (!timeline.isEmpty()) b.append("<div class=\"md timeline\">").append(markdown(timeline.replaceFirst("^# Agent timeline", "# Timeline"))).append("</div>\n");
        b.append("</body></html>\n");
        Path target = dir.resolve(page);
        writeAtomically(target, b.toString());
        if (current != null) {
            Files.createDirectories(current.toAbsolutePath().getParent());
            writeAtomically(current, b.toString());
        }
    }

    /** Written to a temporary file first, so a browser reloading the page never sees half of it. */
    private static void writeAtomically(Path target, String content) throws IOException {
        Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
        Files.writeString(tmp, content, StandardCharsets.UTF_8);
        try {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            // a browser may hold the file open on Windows for a moment: try once more without the atomic move
            try {
                Thread.sleep(200);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static String read(Path p) {
        try {
            if (!Files.isRegularFile(p)) return "";
            String s = Files.readString(p, StandardCharsets.UTF_8);
            return s.startsWith("\ufeff") ? s.substring(1) : s;
        } catch (IOException | RuntimeException e) {
            return "";
        }
    }

    private static final String CSS = """
            body{font:14px/1.5 system-ui,Segoe UI,sans-serif;margin:24px auto;max-width:1200px;padding:0 16px;
            color:#1d2330;background:#fff}h1{font-size:22px;margin:0 0 4px}h2{font-size:17px;margin:24px 0 8px;
            border-bottom:1px solid #d8dde6;padding-bottom:4px}h3{font-size:15px}pre{background:#f4f6f9;padding:10px 12px;
            border-radius:6px;overflow-x:auto;white-space:pre-wrap;font:13px/1.45 Consolas,monospace}code{font:13px Consolas,
            monospace;background:#f0f2f5;padding:1px 4px;border-radius:3px}table{border-collapse:collapse;width:100%;
            margin:6px 0 14px}th,td{border:1px solid #d8dde6;padding:4px 8px;text-align:left;vertical-align:top}
            th{background:#eef1f5}tr.err td{background:#fdecec;color:#9b1c1c}tr.agent td{background:#f3f8ff;
            color:#334}.status{padding:6px 10px;border-radius:6px;display:inline-block}.status.live{background:#fff4d6}
            .status.done{background:#e3f6e8}.run{color:#b26b00}blockquote{margin:6px 0;padding:4px 12px;
            border-left:3px solid #c5cbd6;color:#444}
            @media (prefers-color-scheme:dark){body{color:#dde3ec;background:#161a21}pre,code{background:#222833}
            th{background:#232a35}th,td{border-color:#363e4b}h2{border-color:#363e4b}tr.err td{background:#3a1f22;
            color:#f3b0b0}tr.agent td{background:#1d2633;color:#c9d6e8}.status.live{background:#4a3a12}
            .status.done{background:#183a24}blockquote{border-color:#4a5263;color:#b8c0cc}}
            """;

    // ---- a small Markdown renderer: the parts the timeline and the agent's answers use ----

    static String markdown(String md) {
        StringBuilder b = new StringBuilder();
        String[] lines = md.replace("\r", "").split("\n", -1);
        boolean table = false, header = false, code = false, ul = false, ol = false, hardBreak = false;
        StringBuilder para = new StringBuilder();
        for (String raw : lines) {
            String l = raw.stripTrailing();
            if (code) {
                if (l.strip().startsWith("```")) {
                    b.append("</pre>\n");
                    code = false;
                } else b.append(esc(raw)).append('\n');
                continue;
            }
            boolean isRow = l.strip().startsWith("|") && l.strip().endsWith("|") && l.strip().length() > 1;
            boolean isUl = l.matches("\\s*[-*] .*");
            boolean isOl = l.matches("\\s*\\d+\\. .*");
            if (!isRow && table) {
                b.append("</table>\n");
                table = false;
            }
            if (!isUl && ul && !l.startsWith("  ")) {
                b.append("</ul>\n");
                ul = false;
            }
            if (!isOl && ol && !l.startsWith("  ")) {
                b.append("</ol>\n");
                ol = false;
            }
            if (para.length() > 0 && (l.isBlank() || isRow || isUl || isOl || l.startsWith("#") || l.startsWith(">")
                    || l.strip().startsWith("```"))) {
                b.append("<p>").append(para).append("</p>\n");
                para.setLength(0);
            }
            if (l.strip().startsWith("```")) {
                b.append("<pre>");
                code = true;
            } else if (isRow) {
                List<String> cells = cells(l.strip());
                if (cells.stream().allMatch(c -> c.matches(":?-{3,}:?"))) continue;
                if (!table) {
                    b.append("<table>\n");
                    table = true;
                    header = true;
                }
                b.append("<tr>");
                for (String c : cells) b.append(header ? "<th>" : "<td>").append(inline(c)).append(header ? "</th>" : "</td>");
                b.append("</tr>\n");
                header = false;
            } else if (l.matches("#{1,6} .*")) {
                int h = l.indexOf(' ');
                b.append("<h").append(Math.min(h + 1, 6)).append('>').append(inline(l.substring(h + 1)))
                        .append("</h").append(Math.min(h + 1, 6)).append(">\n");
            } else if (l.startsWith(">")) {
                b.append("<blockquote>").append(inline(l.replaceFirst("^>\\s?", ""))).append("</blockquote>\n");
            } else if (isUl) {
                if (!ul) b.append("<ul>\n");
                ul = true;
                b.append("<li>").append(inline(l.replaceFirst("^\\s*[-*] ", ""))).append("</li>\n");
            } else if (isOl) {
                if (!ol) b.append("<ol>\n");
                ol = true;
                b.append("<li>").append(inline(l.replaceFirst("^\\s*\\d+\\. ", ""))).append("</li>\n");
            } else if (!l.isBlank()) {
                if ((ul || ol) && raw.startsWith("  ")) {
                    b.append("<div>").append(inline(l.strip())).append("</div>\n");
                    continue;
                }
                if (para.length() > 0) para.append(hardBreak ? "<br>" : " ");
                para.append(inline(l));
                hardBreak = raw.endsWith("  ");
            }
        }
        if (para.length() > 0) b.append("<p>").append(para).append("</p>\n");
        if (table) b.append("</table>\n");
        if (ul) b.append("</ul>\n");
        if (ol) b.append("</ol>\n");
        if (code) b.append("</pre>\n");
        return b.toString();
    }

    /** The cells of a table row; "\|" inside a cell is a pipe, not a border. */
    private static List<String> cells(String row) {
        List<String> out = new ArrayList<>();
        StringBuilder c = new StringBuilder();
        String r = row.substring(1, row.length() - 1);
        for (int i = 0; i < r.length(); i++) {
            char ch = r.charAt(i);
            if (ch == '\\' && i + 1 < r.length() && r.charAt(i + 1) == '|') {
                c.append('|');
                i++;
            } else if (ch == '|') {
                out.add(c.toString().strip());
                c.setLength(0);
            } else c.append(ch);
        }
        out.add(c.toString().strip());
        return out;
    }

    /** `code` and **bold**, after escaping. */
    private static String inline(String s) {
        StringBuilder b = new StringBuilder();
        String[] parts = s.split("`", -1);
        for (int i = 0; i < parts.length; i++) {
            String p = esc(parts[i]);
            if (i % 2 == 1 && i < parts.length - 1) b.append("<code>").append(p).append("</code>");
            else {
                if (i % 2 == 1) b.append('`');
                b.append(p.replaceAll("\\*\\*(.+?)\\*\\*", "<strong>$1</strong>"));
            }
        }
        return b.toString();
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static String dur(long ms) {
        if (ms < 1_000) return ms + " ms";
        long s = Math.round(ms / 1000.0);
        return s < 60 ? s + " s" : s / 60 + " min " + s % 60 + " s";
    }

    @SuppressWarnings("unchecked")
    private static List<Map<?, ?>> items(Object content) {
        List<Map<?, ?>> out = new ArrayList<>();
        if (content instanceof List<?> l) for (Object x : l) if (x instanceof Map<?, ?> m) out.add(m);
        return out;
    }

    private static String text(Object content) {
        if (content instanceof String s) return s;
        StringBuilder b = new StringBuilder();
        for (Map<?, ?> m : items(content)) if (m.get("text") instanceof String t) b.append(t).append('\n');
        return b.toString();
    }

    /** "IntelliJ IDEA: xdebug_set_breakpoints \u00b7 PriceKey.java:31", "Shell: wait until localhost:8080 answers", \u2026 */
    static String describe(String name, Map<?, ?> in, boolean subagent) {
        String what;
        if (name.startsWith("mcp__")) {
            String[] p = name.split("__", 3);
            String server = p.length > 1 ? p[1] : "";
            String tool = p.length > 2 ? p[2] : name;
            String plain = "idea".equals(server) ? ideaTitle(tool, in) : null;
            what = plain != null ? plain : ("idea".equals(server) ? "IntelliJ IDEA" : "MCP " + server) + ": " + tool + args(in);
        } else {
            what = switch (name) {
                case "Bash" -> "Shell: " + str(in, "description", str(in, "command", ""));
                case "Read" -> "Read " + fileName(str(in, "file_path", ""));
                case "Edit", "MultiEdit" -> "Edit " + fileName(str(in, "file_path", ""));
                case "Write" -> "Write " + fileName(str(in, "file_path", ""));
                case "Grep" -> "Search for " + str(in, "pattern", "") + inPath(in);
                case "Glob" -> "Find files " + str(in, "pattern", "") + inPath(in);
                case "Skill" -> "Load skill " + str(in, "skill", str(in, "name", ""));
                case "Task", "Agent" -> "Subagent: " + str(in, "description", "");
                case "TodoWrite" -> "Update the task list";
                case "WebFetch" -> "Fetch " + str(in, "url", "");
                case "WebSearch" -> "Web search: " + str(in, "query", "");
                case "BashOutput" -> "Read a background command's output";
                case "KillShell", "KillBash" -> "Stop a background command";
                default -> name + args(in);
            };
        }
        if (subagent) what = "(subagent) " + what;
        return clip(what, 140);
    }

    /**
     * An IntelliJ IDEA call in the same plain words as the Agent Debug Recorder's report ("Read the program's console
     * output", "Set 3 logpoints: PriceKey.java:31, ... (don't pause)", "Debug session: drain events"), so the run page
     * and the report read the same; null for a tool not listed here (it keeps its name and arguments).
     */
    static String ideaTitle(String tool, Map<?, ?> in) {
        String file = in.get("filePath") instanceof String f ? fileName(f) : in.get("file_path") instanceof String f2 ? fileName(f2) : null;
        String where = file == null ? null : in.get("line") == null ? file : file + ":" + lineNo(in.get("line"));
        return switch (tool) {
            case "xdebug_set_breakpoint" -> "Set breakpoint" + (where == null ? "" : " " + where) + condition(in);
            case "xdebug_set_breakpoints" -> {
                List<Map<?, ?>> list = entries(in.get("breakpoints"));
                if (list.isEmpty()) yield "Set breakpoint" + (where == null ? "" : " " + where) + condition(in);
                List<String> at = new ArrayList<>();
                int logpoints = 0;
                for (Map<?, ?> e : list) {
                    if ("NONE".equalsIgnoreCase(String.valueOf(e.get("suspendPolicy")))) logpoints++;
                    if (e.get("filePath") instanceof String f) at.add(fileName(f) + (e.get("line") == null ? "" : ":" + lineNo(e.get("line"))));
                }
                int pausing = list.size() - logpoints;
                String what = logpoints == 0 ? "Set " + plural(pausing, "breakpoint")
                        : pausing == 0 ? "Set " + plural(logpoints, "logpoint")
                        : "Set " + plural(pausing, "breakpoint") + ", " + plural(logpoints, "logpoint");
                yield what + (at.isEmpty() ? "" : ": " + String.join(", ", at)) + (pausing == 0 ? " (don't pause)" : "");
            }
            case "xdebug_remove_breakpoint", "xdebug_remove_breakpoints" -> {
                List<String> ids = new ArrayList<>();
                for (Map<?, ?> e : entries(in.get("breakpoints"))) if (e.get("breakpointId") != null) ids.add(String.valueOf(e.get("breakpointId")));
                if (in.get("breakpointIds") instanceof List<?> l) for (Object id : l) ids.add(String.valueOf(id));
                if (in.get("breakpointId") != null) ids.add(String.valueOf(in.get("breakpointId")));
                yield ids.isEmpty() ? (where == null ? "Remove breakpoints" : "Remove breakpoint " + where)
                        : "Remove breakpoint" + (ids.size() == 1 ? " " : "s ") + String.join(", ", ids);
            }
            case "xdebug_list_breakpoints" -> "List breakpoints";
            case "jvm_debug_set_exception_breakpoint" -> {
                String ex = in.get("exceptionClass") instanceof String s ? s.substring(s.lastIndexOf('.') + 1) : "";
                yield "Set exception breakpoint" + (ex.isEmpty() ? "" : " " + ex);
            }
            case "jvm_debug_list_exception_breakpoints" -> "List exception breakpoints";
            case "xdebug_start_debugger_session" -> "Start debugging " + str(in, "configurationName", where == null ? "" : where);
            case "xdebug_control_session" -> switch (str(in, "action", "").toUpperCase(Locale.ROOT)) {
                case "WAIT_FOR_PAUSE" -> "Wait for the program to pause";
                case "RESUME" -> "Resume the program";
                case "STEP_OVER" -> "Step over";
                case "STEP_INTO" -> "Step into";
                case "FORCE_STEP_INTO" -> "Force step into";
                case "STEP_OUT" -> "Step out";
                case "PAUSE" -> "Pause the program";
                case "STOP" -> "Stop the debug session";
                case "" -> "Control the debug session";
                default -> "Debug session: " + str(in, "action", "").toLowerCase(Locale.ROOT).replace('_', ' ');
            };
            case "xdebug_evaluate_expression" -> "Evaluate " + clip(str(in, "expression", ""), 60);
            case "xdebug_get_debugger_status" -> "Check the debugger status";
            case "xdebug_get_frame_values" -> "Read the variables";
            case "xdebug_get_stack" -> "Read the call stack";
            case "xdebug_get_threads" -> "List threads";
            case "xdebug_get_value_by_path" -> "Read a value";
            case "xdebug_run_to_line" -> "Run to " + (where == null ? "a line" : where);
            case "xdebug_set_variable" -> "Set a variable";
            case "xdebug_get_process_output" -> "Read the program's console output";
            case "get_run_configurations" -> "List run configurations";
            case "build_project" -> "Build the project";
            default -> null;
        };
    }

    /** A list of breakpoint entries: a JSON list, or JSON text of one (router mode). */
    private static List<Map<?, ?>> entries(Object v) {
        if (v instanceof String s) v = Json.parseOrNull(s.strip());
        List<Map<?, ?>> out = new ArrayList<>();
        if (v instanceof List<?> l) for (Object o : l) if (o instanceof Map<?, ?> m) out.add(m);
        return out;
    }

    private static String condition(Map<?, ?> in) {
        String c = str(in, "condition", "");
        return c.isEmpty() ? "" : " if " + clip(c, 60);
    }

    private static String lineNo(Object v) {
        return v instanceof Number n ? String.valueOf(n.longValue()) : String.valueOf(v);
    }

    private static String plural(int n, String word) {
        return n + " " + word + (n == 1 ? "" : "s");
    }

    /** The short arguments of a tool call, for example " \u00b7 PriceKey.java:31 \u00b7 key.region". */
    private static String args(Map<?, ?> in) {
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (Map.Entry<?, ?> e : in.entrySet()) {
            String k = String.valueOf(e.getKey());
            if (k.equals("projectPath") || k.equals("project_path")) continue;
            Object v = e.getValue();
            String s = v instanceof String str ? (k.toLowerCase(Locale.ROOT).contains("path") || k.contains("file")
                    ? fileName(str) : str) : v instanceof Number || v instanceof Boolean ? String.valueOf(v) : null;
            if (s == null || s.isBlank() || s.length() > 60) continue;
            b.append(" \u00b7 ").append(k).append('=').append(s);
            if (++n == 3) break;
        }
        return b.toString();
    }

    private static String inPath(Map<?, ?> in) {
        String p = str(in, "path", "");
        return p.isEmpty() ? "" : " in " + fileName(p);
    }

    private static String str(Map<?, ?> in, String key, String fallback) {
        return in.get(key) instanceof String s && !s.isBlank() ? s : fallback;
    }

    private static String fileName(String path) {
        String p = path.replace('\\', '/');
        int i = p.lastIndexOf('/');
        return i >= 0 && i < p.length() - 1 ? p.substring(i + 1) : p;
    }

    private static String firstLine(String s) {
        for (String l : s.split("\\R")) if (!l.isBlank()) return clip(l.strip(), 100);
        return "";
    }

    private static String clip(String s, int max) {
        String one = s.replaceAll("\\s+", " ").strip();
        return one.length() <= max ? one : one.substring(0, max - 1) + "\u2026";
    }

    // ---- a small JSON reader (no library: the prep kit's tools run as single files) ----

    static final class Json {
        private final String s;
        private int i;

        private Json(String s) {
            this.s = s;
        }

        static Object parseOrNull(String text) {
            try {
                Json j = new Json(text);
                Object v = j.value();
                j.ws();
                return j.i == text.length() ? v : null;
            } catch (RuntimeException e) {
                return null;
            }
        }

        private void ws() {
            while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
        }

        private Object value() {
            ws();
            char c = s.charAt(i);
            switch (c) {
                case '{': {
                    Map<String, Object> m = new LinkedHashMap<>();
                    i++;
                    ws();
                    if (s.charAt(i) == '}') {
                        i++;
                        return m;
                    }
                    while (true) {
                        ws();
                        String k = string();
                        ws();
                        expect(':');
                        m.put(k, value());
                        ws();
                        if (s.charAt(i) == ',') {
                            i++;
                            continue;
                        }
                        expect('}');
                        return m;
                    }
                }
                case '[': {
                    List<Object> l = new ArrayList<>();
                    i++;
                    ws();
                    if (s.charAt(i) == ']') {
                        i++;
                        return l;
                    }
                    while (true) {
                        l.add(value());
                        ws();
                        if (s.charAt(i) == ',') {
                            i++;
                            continue;
                        }
                        expect(']');
                        return l;
                    }
                }
                case '"':
                    return string();
                case 't':
                    i += 4;
                    return Boolean.TRUE;
                case 'f':
                    i += 5;
                    return Boolean.FALSE;
                case 'n':
                    i += 4;
                    return null;
                default:
                    int start = i;
                    while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
                    String num = s.substring(start, i);
                    if (num.isEmpty()) throw new IllegalArgumentException("bad JSON at " + start);
                    return num.contains(".") || num.contains("e") || num.contains("E") ? (Object) Double.parseDouble(num)
                            : (Object) Long.parseLong(num);
            }
        }

        private void expect(char c) {
            if (s.charAt(i) != c) throw new IllegalArgumentException("expected " + c + " at " + i);
            i++;
        }

        private String string() {
            expect('"');
            StringBuilder b = new StringBuilder();
            while (true) {
                char c = s.charAt(i++);
                if (c == '"') return b.toString();
                if (c != '\\') {
                    b.append(c);
                    continue;
                }
                char e = s.charAt(i++);
                switch (e) {
                    case 'n' -> b.append('\n');
                    case 't' -> b.append('\t');
                    case 'r' -> b.append('\r');
                    case 'b' -> b.append('\b');
                    case 'f' -> b.append('\f');
                    case 'u' -> {
                        b.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                        i += 4;
                    }
                    default -> b.append(e);
                }
            }
        }
    }
}
