import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Writes the "Lessons and prompts" section of the course repository's README.md from COURSE.md and the files in
 * prompts/, so the README and the prompt files never drift apart. Plain Java, no libraries:
 *
 * <pre>
 *   java tools/CourseReadme.java --course &lt;course repository folder&gt;           writes README.md
 *   java tools/CourseReadme.java --course &lt;course repository folder&gt; --check   only says whether it is up to date
 * </pre>
 *
 * The order and titles come from the tables in COURSE.md (one row per lesson, and the spare scenarios). A scenario
 * is a link to {@code lessons/<page>.md} whose text is the scenario's name; its prompts are
 * {@code prompts/<scenario>-debug.txt} and {@code prompts/<scenario>-fix.txt}. A prompt file may be wrapped over
 * several lines: they are joined with spaces, as run-round.cmd does. The section sits between the lines
 * {@code <!-- lessons:start -->} and {@code <!-- lessons:end -->}; the rest of README.md is left as it is. Without
 * those lines, the section is added at the end.
 */
public final class CourseReadme {

    static final String START = "<!-- lessons:start -->";
    static final String END = "<!-- lessons:end -->";

    private static final Pattern LINK = Pattern.compile("\\[([a-z0-9-]+)]\\((lessons/[a-z0-9-]+\\.md)\\)");

    private CourseReadme() {
    }

    public static void main(String[] args) throws IOException {
        Path course = null;
        boolean check = false;
        for (int i = 0; i < args.length; i++) {
            if ("--course".equals(args[i]) && i + 1 < args.length) course = Path.of(args[i + 1]);
            if ("--check".equals(args[i])) check = true;
        }
        if (course == null || !Files.isRegularFile(course.resolve("COURSE.md"))) {
            System.err.println("Usage: java tools/CourseReadme.java --course <course repository folder> [--check]");
            System.exit(2);
        }
        String section = section(course);
        Path readme = course.resolve("README.md");
        String old = Files.readString(readme, StandardCharsets.UTF_8);
        String updated;
        int s = old.indexOf(START);
        int e = old.indexOf(END);
        if (s >= 0 && e > s) {
            updated = old.substring(0, s) + section + old.substring(e + END.length());
        } else {
            updated = old.stripTrailing() + "\n\n" + section + "\n";
        }
        if (check) {
            System.out.println(updated.equals(old) ? "README.md is up to date." : "README.md is out of date: run without --check.");
            System.exit(updated.equals(old) ? 0 : 1);
        }
        if (updated.equals(old)) {
            System.out.println("README.md was already up to date.");
        } else {
            Files.writeString(readme, updated, StandardCharsets.UTF_8);
            System.out.println("README.md updated: lessons and prompts from COURSE.md and prompts/.");
        }
    }

    static String section(Path course) throws IOException {
        StringBuilder out = new StringBuilder();
        out.append(START).append('\n');
        out.append("## Lessons and prompts\n\n");
        out.append("Written by `tools/CourseReadme.java` in the course prep kit from [COURSE.md](COURSE.md) and `prompts/`:\n");
        out.append("change those, not this section. Paste a prompt into Claude Code in IntelliJ IDEA's terminal, with the\n");
        out.append("demos project open. **Debug** prompts only investigate; **Fix** prompts also change the code and show that it\n");
        out.append("works.\n");
        boolean spare = false;
        for (String line : Files.readAllLines(course.resolve("COURSE.md"), StandardCharsets.UTF_8)) {
            if (line.startsWith("## ")) {
                spare = line.toLowerCase().contains("spare");
                out.append("\n#").append(line).append('\n');
                continue;
            }
            if (!line.startsWith("|") || line.startsWith("|---") || line.startsWith("| Lesson") || line.startsWith("| Scenario")) {
                continue;
            }
            String[] cells = line.split("\\|");
            if (cells.length < 4) continue;
            String first = cells[1].strip();
            String second = cells[2].strip();
            String third = cells[3].strip();
            if (spare) {
                appendScenarios(out, course, "#### " + plain(first), first, second);
            } else {
                appendScenarios(out, course, "#### Lesson " + first + ": " + second, third, null);
            }
        }
        out.append(END);
        return out.toString();
    }

    private static void appendScenarios(StringBuilder out, Path course, String heading, String cell, String note)
            throws IOException {
        out.append('\n').append(heading).append("\n\n");
        Set<String> scenarios = new LinkedHashSet<>();
        List<String> pages = new ArrayList<>();
        Matcher m = LINK.matcher(cell);
        while (m.find()) {
            if (scenarios.add(m.group(1))) pages.add("[" + m.group(1) + "](" + m.group(2) + ")");
        }
        if (scenarios.isEmpty()) {
            out.append(cell.equals("—") ? "No prompt of its own." : cell).append('\n');
            return;
        }
        out.append("Scenario: ").append(String.join(", ", pages));
        String rest = LINK.matcher(cell).replaceAll("").replaceAll("^[ ,]+|[ ,]+$", "").strip();
        if (!rest.isEmpty()) out.append(" ").append(rest);
        if (note != null && !note.isBlank()) out.append(". Practises: ").append(note);
        out.append('\n');
        for (String scenario : scenarios) {
            for (String kind : new String[]{"debug", "fix"}) {
                Path file = course.resolve("prompts").resolve(scenario + "-" + kind + ".txt");
                if (!Files.isRegularFile(file)) continue;
                String prompt = String.join(" ", Files.readAllLines(file, StandardCharsets.UTF_8)).replaceAll("\\s+", " ").strip();
                out.append("\n**").append(kind.equals("debug") ? "Debug" : "Fix").append("** (`prompts/")
                        .append(file.getFileName()).append("`):\n\n```text\n").append(prompt).append("\n```\n");
            }
        }
    }

    private static String plain(String markdownLink) {
        Matcher m = LINK.matcher(markdownLink);
        return m.find() ? m.group(1) : markdownLink;
    }
}
