import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Where did the agent's time go? Reads the session file Claude Code keeps for every conversation
 * ({@code ~/.claude/projects/<project>/<session id>.jsonl}, one JSON object per line, each with a timestamp) and writes
 * a readable timeline: every step with its clock time and how long it took, the time the model spent between steps,
 * the slowest steps, and the totals. Needs no recorder and no /export.
 *
 * <p>Run it after Claude Code has answered, in the project's folder (Java 17 or later, no build needed):
 * <pre>
 *   java RunTimeline.java                      the latest session of this folder, written to agent-timeline.md
 *   java RunTimeline.java --session &lt;id&gt;       a given session (its id, or the path of its .jsonl file)
 * </pre>
 * Other options: {@code --project <folder>} (instead of the current folder), {@code --out <file>}, {@code --copy <file>}
 * (also copies the session file there), {@code --result <file>} (Claude Code's {@code -p --output-format json} answer,
 * for the cost).
 *
 * <p>The session file is Claude Code's own and not a documented format: a later Claude Code version may change it.
 * Fields this tool does not know are left out; an unreadable line is skipped and counted.
 *
 * @author Ayan Dutta
 */
public final class RunTimeline {

    /** A gap of at least this long before the model's next step is shown as its own row. */
    private static final long MODEL_ROW_MS = 2_000;
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss");

    public static void main(String[] args) throws IOException {
        Map<String, String> opt = options(args);
        Path project = Path.of(opt.getOrDefault("project", System.getProperty("user.dir"))).toAbsolutePath().normalize();
        Path session = findSession(opt.get("session"), project);
        if (session == null) {
            System.err.println("No Claude Code session found for " + project + " in " + projectsDir()
                    + ". Run this in the folder where you started Claude Code, or pass --session <id>.");
            System.exit(1);
        }
        Path out = Path.of(opt.getOrDefault("out", project.resolve("agent-timeline.md").toString()));
        Double cost = opt.containsKey("result") ? cost(Path.of(opt.get("result"))) : null;
        String md = new RunTimeline(session).render(cost);
        if (out.getParent() != null) Files.createDirectories(out.getParent());
        Files.writeString(out, md, StandardCharsets.UTF_8);
        if (opt.containsKey("copy")) {
            Path copy = Path.of(opt.get("copy"));
            if (copy.getParent() != null) Files.createDirectories(copy.getParent());
            Files.copy(session, copy, StandardCopyOption.REPLACE_EXISTING);
        }
        System.out.println("Timeline of session " + stem(session) + " written to " + out);
    }

    // ---- finding the session ----

    private static Map<String, String> options(String[] args) {
        Map<String, String> m = new HashMap<>();
        for (int i = 0; i < args.length; i++) {
            if (args[i].startsWith("--") && i + 1 < args.length) m.put(args[i].substring(2), args[++i]);
            else {
                System.err.println("Unknown argument: " + args[i]);
                System.exit(2);
            }
        }
        return m;
    }

    /** {@code ~/.claude/projects}, or {@code $CLAUDE_CONFIG_DIR/projects} when Claude Code's folder is moved. */
    static Path projectsDir() {
        String dir = System.getenv("CLAUDE_CONFIG_DIR");
        Path base = dir != null && !dir.isBlank() ? Path.of(dir) : Path.of(System.getProperty("user.home"), ".claude");
        return base.resolve("projects");
    }

    /** Claude Code's folder name for a project: every character but letters and digits becomes '-'. */
    static String folderName(Path project) {
        return project.toString().replaceAll("[^A-Za-z0-9]", "-");
    }

    static Path findSession(String wanted, Path project) throws IOException {
        Path projects = projectsDir();
        if (wanted != null) {
            Path given = Path.of(wanted);
            if (wanted.endsWith(".jsonl") && Files.isRegularFile(given)) return given;
            if (!Files.isDirectory(projects)) return null;
            try (Stream<Path> s = Files.walk(projects, 2)) {
                return s.filter(p -> p.getFileName().toString().equals(wanted + ".jsonl")).findFirst().orElse(null);
            }
        }
        if (!Files.isDirectory(projects)) return null;
        Path own = projects.resolve(folderName(project));
        if (Files.isDirectory(own)) {
            Optional<Path> newest = newest(own);
            if (newest.isPresent()) return newest.get();
        }
        // another naming: look for sessions that say they ran in this folder
        String cwd = project.toString().replace('\\', '/').toLowerCase(Locale.ROOT);
        List<Path> all = new ArrayList<>();
        try (Stream<Path> s = Files.walk(projects, 2)) {
            s.filter(p -> p.toString().endsWith(".jsonl")).forEach(all::add);
        }
        all.sort(Comparator.comparingLong(RunTimeline::modified).reversed());
        for (Path p : all) if (ranIn(p, cwd)) return p;
        return null;
    }

    private static Optional<Path> newest(Path dir) throws IOException {
        try (Stream<Path> s = Files.list(dir)) {
            return s.filter(p -> p.toString().endsWith(".jsonl")).max(Comparator.comparingLong(RunTimeline::modified));
        }
    }

    private static long modified(Path p) {
        try {
            return Files.getLastModifiedTime(p).toMillis();
        } catch (IOException e) {
            return 0;
        }
    }

    private static boolean ranIn(Path session, String cwd) {
        try (Stream<String> lines = Files.lines(session, StandardCharsets.UTF_8)) {
            return lines.limit(20).anyMatch(l -> {
                Object o = Json.parseOrNull(l);
                return o instanceof Map<?, ?> m && m.get("cwd") instanceof String c
                        && c.replace('\\', '/').toLowerCase(Locale.ROOT).equals(cwd);
            });
        } catch (IOException | java.io.UncheckedIOException e) {
            return false;
        }
    }

    private static Double cost(Path result) {
        try {
            Object o = Json.parseOrNull(Files.readString(result, StandardCharsets.UTF_8).trim());
            return o instanceof Map<?, ?> m && m.get("total_cost_usd") instanceof Number n ? n.doubleValue() : null;
        } catch (IOException e) {
            return null;
        }
    }

    private static String stem(Path p) {
        String n = p.getFileName().toString();
        return n.endsWith(".jsonl") ? n.substring(0, n.length() - 6) : n;
    }

    // ---- reading the session ----

    /** One tool call: when the model asked for it, when its result came back. */
    static final class Step {
        String id;
        String tool;
        Map<?, ?> input;
        Instant start;
        Instant end;
        boolean error;
        String result = "";
        boolean subagent;
        String message = "";
        /** When this step's own time starts: later than start when it waited for another step of the same request. */
        Instant from;
        Step after;

        long ms() {
            return end == null ? -1 : Duration.between(from == null ? start : from, end).toMillis();
        }
    }

    /** A row of the timeline: a tool step, or the model working between steps. */
    record Row(Instant at, long ms, String what, String result, Step step) { }

    private final Path file;
    private final List<Step> steps = new ArrayList<>();
    private final Map<String, Step> byId = new HashMap<>();
    private final List<Instant> modelTimes = new ArrayList<>();
    private final Set<String> seenMessages = new java.util.HashSet<>();
    private final List<String> prompts = new ArrayList<>();
    private final Set<String> models = new LinkedHashSet<>();
    private final Map<String, long[]> usageByMessage = new LinkedHashMap<>();
    private final List<Instant> allTimes = new ArrayList<>();
    private String lastAnswer = "";
    private boolean endsInTheWork;
    private Instant lastStepAt;
    private String cwd = "";
    private String version = "";
    private String sessionId = "";
    private int skipped;

    RunTimeline(Path file) throws IOException {
        this.file = file;
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            if (line.isBlank()) continue;
            Object o = Json.parseOrNull(line);
            if (!(o instanceof Map<?, ?> e)) {
                skipped++;
                continue;
            }
            read(e);
        }
    }

    private void read(Map<?, ?> e) {
        Instant at = time(e.get("timestamp"));
        if (at != null) allTimes.add(at);
        if (e.get("cwd") instanceof String c && cwd.isEmpty()) cwd = c;
        if (e.get("version") instanceof String v && version.isEmpty()) version = v;
        if (e.get("sessionId") instanceof String s && sessionId.isEmpty()) sessionId = s;
        boolean side = Boolean.TRUE.equals(e.get("isSidechain"));
        Object type = e.get("type");
        if (!(e.get("message") instanceof Map<?, ?> msg) || at == null) return;
        Object content = msg.get("content");
        if ("assistant".equals(type)) {
            if (msg.get("model") instanceof String m && !m.startsWith("<")) models.add(m);
            usage(msg);
            // a message can be written over several lines (one per part): its time counts once
            String mid = msg.get("id") instanceof String id ? id : null;
            if (!side && (mid == null || seenMessages.add(mid))) modelTimes.add(at);
            for (Map<?, ?> c : items(content)) {
                if (!side && "tool_use".equals(c.get("type"))) endsInTheWork = true;
                if (!side && "text".equals(c.get("type"))) endsInTheWork = false;
                if ("tool_use".equals(c.get("type"))) {
                    Step s = new Step();
                    s.id = String.valueOf(c.get("id"));
                    s.tool = String.valueOf(c.get("name"));
                    s.input = c.get("input") instanceof Map<?, ?> in ? in : Map.of();
                    s.start = at;
                    s.subagent = side;
                    s.message = mid == null ? s.id : mid;
                    steps.add(s);
                    if (!side) lastStepAt = at;
                    byId.put(s.id, s);
                } else if ("text".equals(c.get("type")) && !side && c.get("text") instanceof String t && !t.isBlank()) {
                    lastAnswer = t;
                }
            }
        } else if ("user".equals(type)) {
            // the text of a skill or a command that Claude Code adds to the conversation is not a prompt
            boolean meta = Boolean.TRUE.equals(e.get("isMeta"));
            if (content instanceof String text) {
                if (!side && !meta && isPrompt(text)) prompts.add(text);
                return;
            }
            for (Map<?, ?> c : items(content)) {
                if ("tool_result".equals(c.get("type"))) {
                    Step s = byId.get(String.valueOf(c.get("tool_use_id")));
                    if (s == null || s.end != null) continue;
                    s.end = at;
                    s.error = Boolean.TRUE.equals(c.get("is_error"));
                    s.result = firstLine(text(c.get("content")));
                } else if ("text".equals(c.get("type")) && !side && !meta && c.get("text") instanceof String t
                        && isPrompt(t)) {
                    prompts.add(t);
                }
            }
        }
    }

    private static boolean isPrompt(String t) {
        return !t.startsWith("<") && !t.startsWith("[Request interrupted") && !t.startsWith("Base directory for this skill");
    }

    /**
     * Steps the agent asked for in one request can run at the same time or one after another; Claude Code gives
     * only when each was asked for and when its result came. So that no time is counted twice, a step's own time
     * starts when the result before it in the same request came.
     */
    private void splitSharedTime() {
        Map<String, List<Step>> byMessage = new LinkedHashMap<>();
        for (Step s : steps) if (s.end != null) byMessage.computeIfAbsent(s.message, k -> new ArrayList<>()).add(s);
        for (List<Step> same : byMessage.values()) {
            same.sort(Comparator.comparing((Step s) -> s.end));
            Step before = null;
            for (Step s : same) {
                if (before != null && before.end.isAfter(s.start)) {
                    s.from = before.end;
                    s.after = before;
                }
                before = s;
            }
        }
    }

    private void usage(Map<?, ?> msg) {
        if (!(msg.get("usage") instanceof Map<?, ?> u)) return;
        String key = msg.get("id") instanceof String id ? id : "m" + usageByMessage.size();
        usageByMessage.put(key, new long[] {num(u.get("input_tokens")), num(u.get("output_tokens")),
                num(u.get("cache_read_input_tokens")), num(u.get("cache_creation_input_tokens"))});
    }

    private static long num(Object o) {
        return o instanceof Number n ? n.longValue() : 0;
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

    private static Instant time(Object o) {
        if (!(o instanceof String s)) return null;
        try {
            return Instant.parse(s);
        } catch (RuntimeException e) {
            return null;
        }
    }

    // ---- naming the steps ----

    /** "IntelliJ IDEA: xdebug_set_breakpoints \u00b7 PriceKey.java:31", "Shell: wait until localhost:8080 answers", \u2026 */
    static String describe(Step s) {
        Map<?, ?> in = s.input;
        String name = s.tool;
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
        if (s.subagent) what = "(subagent) " + what;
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

    /** Markdown table cells: no pipes or line breaks. */
    private static String cell(String s) {
        return s.replace("|", "\\|").replace("\n", " ");
    }

    // ---- the timeline ----

    String render(Double cost) {
        ZoneId zone = ZoneId.systemDefault();
        if (allTimes.isEmpty()) return "# Agent timeline\n\nThe session file has no timed entries: " + file + "\n";
        Instant first = allTimes.stream().min(Comparator.naturalOrder()).get();
        Instant last = allTimes.stream().max(Comparator.naturalOrder()).get();
        long total = Duration.between(first, last).toMillis();

        splitSharedTime();
        steps.sort(Comparator.comparing(s -> s.start));
        Map<Step, Integer> number = new HashMap<>();
        List<long[]> busy = new ArrayList<>();
        for (Step s : steps) if (s.end != null && !s.subagent) busy.add(new long[] {s.start.toEpochMilli(), s.end.toEpochMilli()});
        List<Row> rows = new ArrayList<>();
        // the model's own time: from the last thing that happened to its next message, when no tool was running
        long modelMs = 0;
        List<Instant> events = new ArrayList<>(allTimes);
        events.sort(Comparator.naturalOrder());
        for (Instant m : modelTimes) {
            Instant before = null;
            for (Instant t : events) {
                if (!t.isBefore(m)) break;
                before = t;
            }
            if (before == null || running(busy, before.toEpochMilli(), m.toEpochMilli())) continue;
            long gap = Duration.between(before, m).toMillis();
            if (gap >= MODEL_ROW_MS) {
                rows.add(new Row(before, gap, "Model: thinking and writing", "", null));
                modelMs += gap;
            }
        }
        for (Step s : steps) rows.add(new Row(s.start, s.ms(), describe(s), s.error ? "ERROR " + s.result : s.result, s));
        rows.sort(Comparator.comparing(Row::at));

        StringBuilder b = new StringBuilder();
        b.append("# Agent timeline\n\n");
        b.append("Session `").append(sessionId.isEmpty() ? stem(file) : sessionId).append('`');
        if (!version.isEmpty()) b.append(" \u00b7 Claude Code ").append(version);
        if (!models.isEmpty()) b.append(" \u00b7 ").append(String.join(", ", models));
        b.append("  \n");
        if (!cwd.isEmpty()) b.append("Folder: `").append(cwd).append("`  \n");
        b.append("Started ").append(CLOCK.format(first.atZone(zone))).append(" \u00b7 finished ")
                .append(CLOCK.format(last.atZone(zone))).append(" \u00b7 **").append(dur(total)).append("**  \n");
        long[] tok = new long[4];
        for (long[] u : usageByMessage.values()) for (int i = 0; i < 4; i++) tok[i] += u[i];
        b.append("Tokens: ").append(String.format(Locale.ROOT, "%,d", tok[0])).append(" input, ")
                .append(String.format(Locale.ROOT, "%,d", tok[1])).append(" output, ")
                .append(String.format(Locale.ROOT, "%,d", tok[2])).append(" read from cache, ")
                .append(String.format(Locale.ROOT, "%,d", tok[3])).append(" written to cache");
        if (cost != null) b.append(" \u00b7 **cost $").append(String.format(Locale.ROOT, "%.4f", cost)).append("**");
        else b.append(" \u00b7 cost: type /cost in Claude Code");
        b.append("\n\n");

        b.append("## Where the time went\n\n| Part | Steps | Time | Share |\n|---|---|---|---|\n");
        Map<String, List<Step>> groups = new LinkedHashMap<>();
        Set<String> otherTools = new java.util.TreeSet<>();
        for (Step s : steps) {
            if (s.subagent) continue;
            String g = group(s.tool);
            if (g.equals(OTHER)) otherTools.add(s.tool);
            groups.computeIfAbsent(g, k -> new ArrayList<>()).add(s);
        }
        Map<String, Long> timeOf = new HashMap<>();
        for (Map.Entry<String, List<Step>> g : groups.entrySet()) {
            List<long[]> iv = new ArrayList<>();
            for (Step s : g.getValue()) if (s.end != null) iv.add(new long[] {(s.from == null ? s.start : s.from).toEpochMilli(), s.end.toEpochMilli()});
            timeOf.put(g.getKey(), union(iv));
        }
        List<String> order = new ArrayList<>(groups.keySet());
        order.sort(Comparator.comparingLong((String k) -> timeOf.get(k)).reversed());
        long toolSum = 0;
        for (String k : order) {
            long ms = timeOf.get(k);
            toolSum += ms;
            String label = k.equals(OTHER) ? OTHER + " (" + String.join(", ", otherTools) + ")" : k;
            b.append("| ").append(label).append(" | ").append(groups.get(k).size()).append(" | ")
                    .append(dur(ms)).append(" | ").append(pct(ms, total)).append(" |\n");
        }
        b.append("| Model: thinking and writing (gaps of ").append(MODEL_ROW_MS / 1000).append(" s or more) | | ")
                .append(dur(modelMs)).append(" | ").append(pct(modelMs, total)).append(" |\n");
        long rest = Math.max(0, total - toolSum - modelMs);
        b.append("| Everything else (gaps under ").append(MODEL_ROW_MS / 1000).append(" s) | | ").append(dur(rest)).append(" | ").append(pct(rest, total))
                .append(" |\n\n");
        if (steps.stream().anyMatch(s -> s.after != null))
            b.append("When the agent asked for several steps at once, each step counts from the result before it, "
                    + "so no time is counted twice; such steps say \"after #n\" below.\n\n");
        long errors = steps.stream().filter(s -> s.error).count();
        long open = steps.stream().filter(s -> s.end == null).count();
        if (errors > 0 || open > 0 || skipped > 0) {
            b.append(errors).append(" step(s) ended with an error");
            if (open > 0) b.append(", ").append(open).append(" got no result");
            if (skipped > 0) b.append(", ").append(skipped).append(" line(s) of the session file could not be read");
            b.append(".\n\n");
        }

        b.append("## The 10 slowest steps\n\n| Start | Took | Step | Result |\n|---|---|---|---|\n");
        rows.stream().filter(r -> r.ms() > 0).sorted(Comparator.comparingLong(Row::ms).reversed()).limit(10)
                .forEach(r -> b.append("| ").append(CLOCK.format(r.at().atZone(zone))).append(" | ").append(dur(r.ms()))
                        .append(" | ").append(cell(r.what())).append(" | ").append(cell(r.result())).append(" |\n"));

        b.append("\n## Every step\n\n| # | Start | Took | Step | Result |\n|---|---|---|---|---|\n");
        int n = 0;
        for (Row r : rows) if (r.step() != null) number.put(r.step(), ++n);
        for (Row r : rows) {
            Step s = r.step();
            String took = r.ms() < 0 ? "no result" : dur(r.ms());
            if (s != null && s.after != null && number.containsKey(s.after)) took += " (after #" + number.get(s.after) + ")";
            b.append("| ").append(s == null ? "" : String.valueOf(number.get(s))).append(" | ")
                    .append(CLOCK.format(r.at().atZone(zone))).append(" | ").append(took)
                    .append(" | ").append(cell(r.what())).append(" | ").append(cell(r.result())).append(" |\n");
        }

        if (!prompts.isEmpty()) {
            b.append("\n## The prompt").append(prompts.size() > 1 ? "s" : "").append("\n\n");
            for (String p : prompts) b.append("> ").append(p.strip().replace("\n", "\n> ")).append("\n\n");
        }
        if (endsInTheWork && lastStepAt != null) {
            b.append("## The session file ends during the work\n\nIts last step was asked for at ")
                    .append(CLOCK.format(lastStepAt.atZone(zone))).append(" and no final answer follows: the run was "
                    + "stopped there, or it went on in another session file.\n\n");
            if (!lastAnswer.isBlank()) b.append("## The agent's last words in this file\n\n").append(lastAnswer.strip()).append('\n');
        } else if (!lastAnswer.isBlank()) b.append("## The agent's last answer\n\n").append(lastAnswer.strip()).append('\n');
        return b.toString();
    }

    private static final String OTHER = "Other tools";

    private static String group(String tool) {
        if (tool.startsWith("mcp__idea__")) return "IntelliJ IDEA (debugger, run, build, files)";
        if (tool.startsWith("mcp__")) return "Other MCP servers";
        return switch (tool) {
            case "Bash", "BashOutput", "KillShell", "KillBash" -> "Shell commands";
            case "Read", "Grep", "Glob" -> "Reading and searching files";
            case "Edit", "MultiEdit", "Write", "NotebookEdit" -> "Changing files";
            case "Task", "Agent" -> "Subagents";
            default -> OTHER;
        };
    }

    private static boolean running(List<long[]> busy, long from, long to) {
        for (long[] iv : busy) if (iv[0] < to && iv[1] > from) return true;
        return false;
    }

    /** Total time covered by the intervals, counting overlaps (parallel calls) once. */
    static long union(List<long[]> iv) {
        List<long[]> s = new ArrayList<>(iv);
        s.sort(Comparator.comparingLong(a -> a[0]));
        long sum = 0;
        long curStart = -1;
        long curEnd = -1;
        for (long[] a : s) {
            if (a[0] > curEnd) {
                if (curEnd > curStart) sum += curEnd - curStart;
                curStart = a[0];
                curEnd = a[1];
            } else curEnd = Math.max(curEnd, a[1]);
        }
        if (curEnd > curStart) sum += curEnd - curStart;
        return sum;
    }

    static String dur(long ms) {
        if (ms < 0) return "";
        if (ms < 1_000) return ms + " ms";
        long s = Math.round(ms / 1000.0);
        if (s < 60) return s + " s";
        return s / 60 + " min " + s % 60 + " s";
    }

    private static String pct(long part, long total) {
        return total <= 0 ? "" : Math.round(part * 100.0 / total) + "%";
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
