import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * After one run of a prompt: writes the agent's answer as readable text and adds the run's row to the round's
 * summary.csv (opens in Excel). Plain Java, no libraries, run with the JDK's source launcher:
 *
 * <pre>
 *   java tools/RunSummary.java --out &lt;results folder&gt; --name &lt;prompt&gt; --run &lt;N&gt; --started &lt;time&gt; --finished &lt;time&gt;
 * </pre>
 *
 * It reads what Claude Code printed with {@code --output-format json}: {@code <prompt>-run<N>.json} and, after a two-step
 * run, {@code <prompt>-run<N>-followup.json}. From each it takes the answer ({@code result}) into the matching
 * {@code .txt} file, and the cost ({@code total_cost_usd}, Claude Code's own estimate, which can differ from the bill),
 * the number of turns and the duration into the row. A resumed conversation reports the whole conversation's total, so
 * the follow-up's own cost is its total minus the first step's.
 *
 * <p>The row also has the files the run changed ({@code -restored.txt}), the independent check ({@code -verified.json})
 * and the report's file name. Always exits 0.
 */
public class RunSummary {

    private static final String HEADER = "prompt,run,started,finished,run_took,cost_usd,cost_debug_usd,cost_fix_usd,turns,"
            + "agent_ms,files_changed,problem_gone,fix_complete,other_tests,browser_test,report";

    public static void main(String[] args) throws Exception {
        Map<String, String> a = new LinkedHashMap<>();
        for (int i = 0; i + 1 < args.length; i += 2) a.put(args[i], args[i + 1]);
        for (String name : List.of("--out", "--name", "--run", "--started", "--finished")) {
            if (!a.containsKey(name)) {
                System.err.println("Usage: java tools/RunSummary.java --out <folder> --name <prompt> --run <N> --started <time> --finished <time>");
                System.exit(2);
            }
        }
        Path out = Path.of(a.get("--out"));
        String prefix = a.get("--name") + "-run" + a.get("--run");

        Map<String, String> first = answer(out.resolve(prefix + ".json"), out.resolve(prefix + ".txt"));
        Map<String, String> follow = answer(out.resolve(prefix + "-followup.json"), out.resolve(prefix + "-followup.txt"));

        Double c1 = number(first.get("total_cost_usd"));
        Double c2 = number(follow.get("total_cost_usd"));
        String cost = c2 != null ? money(c2) : c1 != null ? money(c1) : "";
        String costDebug = c2 != null && c1 != null ? money(c1) : "";
        String costFix = c2 != null && c1 != null ? money(c2 - c1) : "";
        String turns = sum(first.get("num_turns"), follow.get("num_turns"));
        String agentMs = sum(first.get("duration_ms"), follow.get("duration_ms"));

        List<String> changed = new ArrayList<>();
        Path restored = out.resolve(prefix + "-restored.txt");
        if (Files.exists(restored)) {
            for (String l : Files.readAllLines(restored, StandardCharsets.UTF_8)) {
                String t = l.strip();
                if (t.matches(".*[A-Za-z].*")) changed.add(Path.of(t.replace('\\', '/')).getFileName().toString());
            }
        }
        Map<String, String> verified = Map.of();
        Path vj = out.resolve(prefix + "-verified.json");
        if (Files.exists(vj)) verified = fields(Files.readString(vj, StandardCharsets.UTF_8));
        String report = "no report";
        try (Stream<Path> files = Files.list(out)) {
            report = files.map(p -> p.getFileName().toString())
                    .filter(n -> n.startsWith(prefix + "-") && n.endsWith(".html")).sorted().findFirst().orElse("no report");
        }

        List<String> row = List.of(a.get("--name"), a.get("--run"), a.get("--started").strip(), a.get("--finished").strip(),
                took(a.get("--started"), a.get("--finished")), cost, costDebug, costFix, turns, agentMs,
                String.join(" ", changed), verified.getOrDefault("problemGone", "-"), verified.getOrDefault("fixComplete", "-"),
                verified.getOrDefault("otherTests", "-"),
                verified.getOrDefault("browserTest", "-"), report);
        Path csv = out.resolve("summary.csv");
        StringBuilder line = new StringBuilder();
        if (!Files.exists(csv)) line.append(HEADER).append("\r\n");
        for (int i = 0; i < row.size(); i++) line.append(i == 0 ? "" : ",").append('"').append(row.get(i).replace("\"", "\"\"")).append('"');
        Files.writeString(csv, line.append("\r\n").toString(), StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        if (!cost.isEmpty()) System.out.println("  Cost (Claude Code's estimate): $" + cost
                + (costFix.isEmpty() ? "" : " (debugging $" + costDebug + ", fix $" + costFix + ")") + ", " + turns + " turns");
    }

    /** The JSON Claude Code printed, its answer written to the text file; empty when there is no JSON. */
    private static Map<String, String> answer(Path json, Path text) throws IOException {
        if (!Files.exists(json)) return Map.of();
        String raw = Files.readString(json, StandardCharsets.UTF_8);
        Map<String, String> f = fields(raw);
        String result = f.get("result");
        Files.writeString(text, result != null ? result : raw, StandardCharsets.UTF_8);
        return f;
    }

    /** The top-level string, number and boolean fields of a JSON object (enough for Claude Code's result). */
    static Map<String, String> fields(String json) {
        Map<String, String> f = new LinkedHashMap<>();
        int depth = 0;
        for (int i = 0; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '"') {
                int end = stringEnd(json, i);
                if (depth == 1) {
                    String key = unescape(json.substring(i + 1, end));
                    int colon = skip(json, end + 1);
                    if (colon < json.length() && json.charAt(colon) == ':') {
                        int v = skip(json, colon + 1);
                        if (v < json.length() && json.charAt(v) == '"') {
                            int ve = stringEnd(json, v);
                            f.put(key, unescape(json.substring(v + 1, ve)));
                            i = ve;
                            continue;
                        }
                        Matcher m = Pattern.compile("-?[0-9.eE+-]+|true|false|null").matcher(json).region(v, json.length());
                        if (m.lookingAt()) {
                            f.put(key, m.group());
                            i = m.end() - 1;
                            continue;
                        }
                    }
                }
                i = end;
            } else if (c == '{' || c == '[') {
                depth++;
            } else if (c == '}' || c == ']') {
                depth--;
            }
        }
        return f;
    }

    private static int stringEnd(String s, int open) {
        for (int i = open + 1; i < s.length(); i++) {
            if (s.charAt(i) == '\\') i++;
            else if (s.charAt(i) == '"') return i;
        }
        return s.length() - 1;
    }

    private static int skip(String s, int i) {
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
        return i;
    }

    private static String unescape(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\\' || i + 1 >= s.length()) {
                b.append(c);
                continue;
            }
            char n = s.charAt(++i);
            switch (n) {
                case 'n' -> b.append('\n');
                case 'r' -> b.append('\r');
                case 't' -> b.append('\t');
                case 'b' -> b.append('\b');
                case 'f' -> b.append('\f');
                case 'u' -> {
                    if (i + 4 < s.length()) {
                        b.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16));
                        i += 4;
                    }
                }
                default -> b.append(n);
            }
        }
        return b.toString();
    }

    private static Double number(String v) {
        try {
            return v == null ? null : Double.valueOf(v);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String money(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }

    private static String sum(String x, String y) {
        Double a = number(x), b = number(y);
        if (a == null && b == null) return "";
        return String.valueOf((long) ((a == null ? 0 : a) + (b == null ? 0 : b)));
    }

    /** How long the run took, from cmd's %TIME% at its start and end ("14:30:52.80"), over midnight too. */
    private static String took(String started, String finished) {
        try {
            DateTimeFormatter f = DateTimeFormatter.ofPattern("H:mm:ss[.SS]");
            Duration d = Duration.between(LocalTime.parse(started.strip(), f), LocalTime.parse(finished.strip(), f));
            if (d.isNegative()) d = d.plusDays(1);
            return d.toMinutes() + " min " + d.toSecondsPart() + " s";
        } catch (Exception e) {
            return "";
        }
    }
}
