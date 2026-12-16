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
 * Writes the "Lessons and exercises" section of the course repository's README.md from COURSE.md and the prompt files,
 * so the README and the prompt files never drift apart. Plain Java, no libraries:
 *
 * <pre>
 *   java tools/CourseReadme.java --course &lt;course repository folder&gt;           writes README.md
 *   java tools/CourseReadme.java --course &lt;course repository folder&gt; --check   only says whether it is up to date
 * </pre>
 *
 * COURSE.md has two tables: under "## Lessons" one row per lesson (number, title, scenario link), under
 * "## Exercises" one row per exercise (scenario link, what you see). A scenario is a link to {@code lessons/<page>.md}
 * whose text is the scenario's name; its prompts are {@code <scenario>-debug.txt} and {@code <scenario>-fix.txt} in
 * {@code prompts/lessons/} or {@code prompts/exercises/}. A scenario may also have a follow-up prompt for the same
 * session, {@code prompts/lessons/followup/<scenario>.txt}: it is shown after the debugging prompt as the second step.
 * A prompt file may be wrapped over several lines: the lines of a paragraph are joined with spaces, as run-round.cmd
 * does, and wrapped again at {@value #WIDTH} characters, so GitHub shows each prompt without a scroll bar. Blank lines
 * between paragraphs and lines that start with "- " (a list) are kept. The section sits between the lines {@code <!-- lessons:start -->} and
 * {@code <!-- lessons:end -->}; a short contents table with a link to each heading sits between
 * {@code <!-- index:start -->} and {@code <!-- index:end -->}, near the top. The rest of README.md is left as it is.
 */
public final class CourseReadme {

    static final String START = "<!-- lessons:start -->";
    static final String END = "<!-- lessons:end -->";
    static final String INDEX_START = "<!-- index:start -->";
    static final String INDEX_END = "<!-- index:end -->";

    /** One row of COURSE.md: the README heading, the scenario cell and what you see. */
    record Row(boolean lesson, String number, String title, String heading, String scenarioCell, String whatYouSee) {
    }
    static final int WIDTH = 76;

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
        Path readme = course.resolve("README.md");
        String old = Files.readString(readme, StandardCharsets.UTF_8);
        int s = old.indexOf(START);
        int e = old.indexOf(END);
        if (s < 0 || e < s) {
            System.err.println("README.md has no " + START + " ... " + END + " lines; add them where the section goes.");
            System.exit(2);
        }
        List<Row> rows = rows(course);
        String updated = old.substring(0, s) + section(course, rows) + old.substring(e + END.length());
        int is = updated.indexOf(INDEX_START);
        int ie = updated.indexOf(INDEX_END);
        if (is >= 0 && ie > is) {
            updated = updated.substring(0, is) + index(rows) + updated.substring(ie + INDEX_END.length());
        }
        if (check) {
            System.out.println(updated.equals(old) ? "README.md is up to date." : "README.md is out of date: run without --check.");
            System.exit(updated.equals(old) ? 0 : 1);
        }
        if (updated.equals(old)) {
            System.out.println("README.md was already up to date.");
        } else {
            Files.writeString(readme, updated, StandardCharsets.UTF_8);
            System.out.println("README.md updated: lessons and exercises from COURSE.md and prompts/.");
        }
    }

    /** The lessons and exercises of COURSE.md, in order. */
    static List<Row> rows(Path course) throws IOException {
        List<Row> rows = new ArrayList<>();
        String part = "";
        for (String line : Files.readAllLines(course.resolve("COURSE.md"), StandardCharsets.UTF_8)) {
            if (line.startsWith("## ")) {
                part = line.substring(3).strip().toLowerCase();
                continue;
            }
            if (!line.startsWith("|") || line.startsWith("|---")) continue;
            String[] cells = line.split("\\|");
            if (cells.length < 3) continue;
            String first = cells[1].strip();
            if (part.equals("lessons") && first.matches("[0-9]+") && cells.length >= 4) {
                String title = cells[2].strip();
                rows.add(new Row(true, first, title, "Lesson " + first + ": " + title, cells[3].strip(),
                        cells.length >= 5 ? cells[4].strip() : ""));
            } else if (part.equals("exercises") && first.startsWith("[")) {
                Matcher m = LINK.matcher(first);
                String name = m.find() ? m.group(1) : first;
                rows.add(new Row(false, "", name, name, first, cells[2].strip()));
            }
        }
        return rows;
    }

    /** The contents table near the top: each lesson and exercise, what you see, and a link to its prompts below. */
    static String index(List<Row> rows) {
        StringBuilder out = new StringBuilder(INDEX_START).append('\n');
        out.append("## Contents\n\n");
        out.append("Each name links to its prompts further down, under [Lessons and exercises](#lessons-and-exercises).\n");
        out.append("\n### Lessons\n\n| # | Lesson | What you see |\n|---|---|---|\n");
        for (Row r : rows) {
            if (r.lesson()) out.append("| ").append(r.number()).append(" | [").append(r.title()).append("](#").append(anchor(r.heading()))
                    .append(") | ").append(r.whatYouSee()).append(" |\n");
        }
        out.append("\n### Exercises\n\n| Exercise | What you see |\n|---|---|\n");
        for (Row r : rows) {
            if (!r.lesson()) out.append("| [").append(r.title()).append("](#").append(anchor(r.heading())).append(") | ")
                    .append(r.whatYouSee()).append(" |\n");
        }
        return out.append(INDEX_END).toString();
    }

    /** GitHub's anchor for a heading: lower case, letters, digits, spaces as hyphens, hyphens and underscores kept. */
    static String anchor(String heading) {
        StringBuilder a = new StringBuilder();
        for (char c : heading.toLowerCase(java.util.Locale.ROOT).toCharArray()) {
            if (Character.isLetterOrDigit(c) || c == '-' || c == '_') a.append(c);
            else if (c == ' ') a.append('-');
        }
        return a.toString();
    }

    static String section(Path course, List<Row> rows) throws IOException {
        StringBuilder out = new StringBuilder();
        out.append(START).append('\n');
        out.append("## Lessons and exercises\n\n");
        out.append("Written by `tools/CourseReadme.java` in the course prep kit from [COURSE.md](COURSE.md) and `prompts/`:\n");
        out.append("change those, not this section. Paste a prompt into Claude Code in IntelliJ IDEA's terminal, with the\n");
        out.append("demos project open. Each scenario has two prompts that differ only in the last sentence: **Debug** only\n");
        out.append("investigates; **Fix and verify** also changes the code and shows that it works. Where a scenario has a\n");
        out.append("follow-up, **Step 1** and **Step 2** go into the same Claude Code session, one after the other.\n");
        boolean lessonsDone = false, exercisesDone = false;
        for (Row r : rows) {
            if (r.lesson() && !lessonsDone) {
                out.append("\n### Lessons\n");
                lessonsDone = true;
            }
            if (!r.lesson() && !exercisesDone) {
                out.append("\n### Exercises\n");
                exercisesDone = true;
            }
            appendScenario(out, course, "#### " + r.heading(), r.scenarioCell(), r.whatYouSee());
        }
        out.append(END);
        return out.toString();
    }

    private static void appendScenario(StringBuilder out, Path course, String heading, String cell, String whatYouSee)
            throws IOException {
        out.append('\n').append(heading).append("\n\n");
        Set<String> scenarios = new LinkedHashSet<>();
        List<String> pages = new ArrayList<>();
        Matcher m = LINK.matcher(cell);
        while (m.find()) {
            if (scenarios.add(m.group(1))) pages.add("[" + m.group(1) + "](" + m.group(2) + ")");
        }
        out.append("Scenario: ").append(pages.isEmpty() ? cell : String.join(", ", pages));
        if (whatYouSee != null && !whatYouSee.isBlank()) out.append(". What you see: ").append(whatYouSee);
        out.append('\n');
        for (String scenario : scenarios) {
            Path followup = course.resolve("prompts").resolve("lessons").resolve("followup").resolve(scenario + ".txt");
            boolean twoSteps = Files.isRegularFile(followup);
            for (String kind : new String[]{"debug", "fix"}) {
                Path file = find(course, scenario + "-" + kind + ".txt");
                if (file == null) continue;
                String label = kind.equals("debug")
                        ? (twoSteps ? "Step 1: investigate" : "Debug")
                        : (twoSteps ? "Or in one prompt: fix and verify" : "Fix and verify");
                appendPrompt(out, course, label, file);
                if (kind.equals("debug") && twoSteps) {
                    appendPrompt(out, course, "Step 2: fix and verify, in the same session", followup);
                }
            }
        }
    }

    private static void appendPrompt(StringBuilder out, Path course, String label, Path file) throws IOException {
        out.append("\n**").append(label).append("** (`")
                .append(course.relativize(file).toString().replace('\\', '/')).append("`):\n\n```text\n")
                .append(promptText(file)).append("\n```\n");
    }

    /**
     * The prompt as shown in the README: the lines of each paragraph joined with spaces and wrapped again; blank lines
     * between paragraphs and list lines ("- ...") kept, each list line wrapped on its own.
     */
    static String promptText(Path file) throws IOException {
        List<String> blocks = new ArrayList<>();
        List<String> lines = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String raw : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            String line = raw.strip();
            boolean item = line.startsWith("- ");
            if (line.isEmpty() || item) {
                if (current.length() > 0) lines.add(current.toString());
                current.setLength(0);
                if (line.isEmpty()) {
                    if (!lines.isEmpty()) blocks.add(String.join("\n", lines));
                    lines.clear();
                    continue;
                }
            }
            if (current.length() > 0) current.append(' ');
            current.append(line);
        }
        if (current.length() > 0) lines.add(current.toString());
        if (!lines.isEmpty()) blocks.add(String.join("\n", lines));
        List<String> out = new ArrayList<>();
        for (String block : blocks) {
            List<String> wrapped = new ArrayList<>();
            for (String line : block.split("\n")) wrapped.add(wrap(line.replaceAll("\\s+", " ").strip()));
            out.add(String.join("\n", wrapped));
        }
        return String.join("\n\n", out);
    }

    /** The prompt file in prompts/lessons/ or prompts/exercises/, or null. */
    private static Path find(Path course, String name) {
        for (String folder : new String[]{"lessons", "exercises"}) {
            Path file = course.resolve("prompts").resolve(folder).resolve(name);
            if (Files.isRegularFile(file)) return file;
        }
        return null;
    }

    /** Breaks a prompt into lines of at most WIDTH characters, at spaces. Claude Code takes the pasted lines as one prompt. */
    static String wrap(String text) {
        StringBuilder out = new StringBuilder();
        int lineLength = 0;
        for (String word : text.split(" ")) {
            if (lineLength > 0 && lineLength + 1 + word.length() > WIDTH) {
                out.append('\n');
                lineLength = 0;
            } else if (lineLength > 0) {
                out.append(' ');
                lineLength++;
            }
            out.append(word);
            lineLength += word.length();
        }
        return out.toString();
    }
}
