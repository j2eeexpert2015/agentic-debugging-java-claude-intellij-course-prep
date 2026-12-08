import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;

/**
 * Checks a fix independently of the agent, after a -fix run and before the round puts the code back. Plain Java, no
 * libraries: run it with the JDK's source launcher, on any system with a JDK 21 or later and the application's Maven
 * wrapper (mvnw.cmd on Windows, mvnw elsewhere):
 *
 * <pre>
 *   java tools/ValidateFix.java --app &lt;application folder&gt; --here &lt;course prep folder&gt; --key &lt;scenario&gt; --out &lt;file prefix&gt;
 * </pre>
 *
 * <ol>
 *   <li>The scenario's check (from scenarios.txt) is copied into the application and run. It passes while the problem
 *       is there, so after a working fix at least one of its tests must fail ("Problem gone").</li>
 *   <li>The scenario's fix check, when there is one ({@code <name>FixCheckTest} next to {@code <name>ScenarioCheckTest}),
 *       is copied in and run: it describes the complete correct behaviour, so every one of its tests must pass ("Fix
 *       complete"). A fix that removes only part of the problem passes step 1 but not this one.</li>
 *   <li>The application's normal tests run (mvnw verify, without the tests tagged flaky). They must still pass.</li>
 *   <li>If the scenario names a browser test, it runs in its module with that module's profile. It must pass.</li>
 * </ol>
 *
 * The check is removed again (source and compiled classes), so the application holds only the agent's change.
 * Writes {@code <out>-verified.txt} (for you) and {@code <out>-verified.json} (for the round summary); the Maven output
 * is kept in {@code <out>-check.log}, {@code <out>-tests.log} and {@code <out>-browser.log}. Always exits 0: the result
 * is in the files.
 */
public class ValidateFix {

    private static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");

    private final Path app;
    private final Path here;
    private final String key;
    private final String out;
    private final Map<String, String> result = new LinkedHashMap<>();
    private final List<String> lines = new ArrayList<>();

    ValidateFix(Path app, Path here, String key, String out) {
        this.app = app;
        this.here = here;
        this.key = key;
        this.out = out;
        result.put("problemGone", "not checked");
        result.put("fixComplete", "no fix check");
        result.put("otherTests", "not run");
        result.put("browserTest", "-");
        result.put("note", "");
    }

    public static void main(String[] args) throws Exception {
        Map<String, String> a = new LinkedHashMap<>();
        for (int i = 0; i + 1 < args.length; i += 2) a.put(args[i], args[i + 1]);
        for (String name : List.of("--app", "--here", "--key", "--out")) {
            if (!a.containsKey(name)) {
                System.err.println("Usage: java tools/ValidateFix.java --app <folder> --here <folder> --key <scenario> --out <prefix>");
                System.exit(2);
            }
        }
        new ValidateFix(Path.of(a.get("--app")).toAbsolutePath().normalize(), Path.of(a.get("--here")).toAbsolutePath().normalize(),
                a.get("--key"), a.get("--out")).run();
    }

    void run() throws Exception {
        String[] entry = scenario();
        if (entry == null) {
            result.put("note", "no line for " + key + " in scenarios.txt");
            lines.add("No check listed for " + key + " in scenarios.txt; nothing validated.");
            save();
            return;
        }
        String module = entry[1];
        String checkClass = entry[2];
        String browser = entry.length > 3 ? entry[3].strip() : "";
        String browserModule = entry.length > 4 && !entry[4].isBlank() ? entry[4].strip() : "e2e-playwright";

        checkProblem(module, checkClass);
        String fixClass = checkClass.endsWith("ScenarioCheckTest")
                ? checkClass.substring(0, checkClass.length() - "ScenarioCheckTest".length()) + "FixCheckTest" : null;
        if (fixClass != null && source(fixClass) != null) checkFix(module, fixClass);
        else lines.add("Fix complete: NOT CHECKED. There is no fix check for this scenario yet.");
        otherTests();
        if (!browser.isEmpty()) browserTest(browserModule, browser);
        save();
        lines.forEach(l -> System.out.println("  " + l));
    }

    /** The scenarios.txt line for this key: prompt;module;check class;browser test;browser module. */
    private String[] scenario() throws IOException {
        for (String line : Files.readAllLines(here.resolve("scenarios.txt"), StandardCharsets.UTF_8)) {
            String l = line.strip();
            if (l.isEmpty() || l.startsWith("#")) continue;
            String[] parts = l.split(";", -1);
            if (parts.length >= 3 && parts[0].equals(key)) return parts;
        }
        return null;
    }

    /** The check's source in checks, or null. */
    private Path source(String checkClass) throws IOException {
        try (Stream<Path> all = Files.walk(here.resolve("checks"))) {
            return all.filter(p -> p.getFileName().toString().equals(checkClass + ".java")).findFirst().orElse(null);
        }
    }

    /** 1b. The fix check: copied in, run with its tag, read from its JUnit XML, removed again. All tests must pass. */
    private void checkFix(String module, String fixClass) throws Exception {
        int[] counts = runCheck(module, fixClass, "fix-check", out + "-fixcheck.log");
        if (counts == null) {
            result.put("fixComplete", "unknown");
            lines.add("Fix complete: UNKNOWN. The fix check did not run; see " + Path.of(out + "-fixcheck.log").getFileName() + ".");
        } else if (counts[1] == 0) {
            result.put("fixComplete", "yes");
            lines.add("Fix complete: YES. All " + counts[0] + " fix check tests pass (the complete correct behaviour).");
        } else {
            result.put("fixComplete", "no");
            lines.add("Fix complete: NO. " + counts[1] + " of " + counts[0] + " fix check tests fail; see "
                    + Path.of(out + "-fixcheck.log").getFileName() + " for which behaviour is still wrong.");
        }
    }

    /** Copies a check into the application, runs it with its tag, reads its JUnit XML and removes it again. */
    private int[] runCheck(String module, String checkClass, String tag, String log) throws Exception {
        Path checks = here.resolve("checks");
        Path source = source(checkClass);
        Path relative = checks.relativize(source);
        Path target = app.resolve(relative);
        Files.createDirectories(target.getParent());
        Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
        Path reports = app.resolve(module).resolve("target").resolve("surefire-reports");
        deleteMatching(reports, "TEST-", "." + checkClass + ".xml");
        try {
            maven(List.of("-q", "-pl", module, "verify", "-Dgroups=" + tag, "-Dtest=" + checkClass,
                    "-Dsurefire.failIfNoSpecifiedTests=false"), log);
            return counts(reports, checkClass);
        } finally {
            Files.deleteIfExists(target);
            Path compiled = app.resolve(relative.toString().replace("src" + java.io.File.separator + "test"
                    + java.io.File.separator + "java", "target" + java.io.File.separator + "test-classes")).getParent();
            deleteMatching(compiled, checkClass, ".class");
        }
    }

    /** 1. The scenario check: copied in, run, read from its JUnit XML, removed again. */
    private void checkProblem(String module, String checkClass) throws Exception {
        Path checks = here.resolve("checks");
        Path source = source(checkClass);
        if (source == null) {
            result.put("note", checkClass + ".java not found in checks");
            lines.add("Check " + checkClass + ".java not found in checks; problem not checked.");
            return;
        }
        Path relative = checks.relativize(source);
        Path target = app.resolve(relative);
        Files.createDirectories(target.getParent());
        Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
        Path reports = app.resolve(module).resolve("target").resolve("surefire-reports");
        deleteMatching(reports, "TEST-", "." + checkClass + ".xml");
        try {
            int code = maven(List.of("-q", "-pl", module, "verify", "-Dgroups=scenario-check", "-Dtest=" + checkClass,
                    "-Dsurefire.failIfNoSpecifiedTests=false"), out + "-check.log");
            int[] counts = counts(reports, checkClass);
            if (counts == null) {
                result.put("problemGone", "unknown");
                lines.add("Problem gone: UNKNOWN. The check did not run (the build or the check did not compile, exit code "
                        + code + "); see " + Path.of(out + "-check.log").getFileName() + ".");
            } else if (counts[1] > 0) {
                result.put("problemGone", "yes");
                lines.add("Problem gone: YES. " + counts[1] + " of " + counts[0]
                        + " check tests fail now (they pass while the problem is there).");
            } else {
                result.put("problemGone", "no");
                lines.add("Problem gone: NO. All " + counts[0] + " check tests still pass, so the problem is still there.");
            }
        } finally {
            // Remove the check again: its source and its compiled classes, so no later build runs it
            Files.deleteIfExists(target);
            Path compiled = app.resolve(relative.toString().replace("src" + java.io.File.separator + "test"
                    + java.io.File.separator + "java", "target" + java.io.File.separator + "test-classes")).getParent();
            deleteMatching(compiled, checkClass, ".class");
        }
    }

    /** 2. The normal tests: exit code, and the classes that failed in this run. */
    private void otherTests() throws Exception {
        Instant started = Instant.now();
        int code = maven(List.of("-q", "verify"), out + "-tests.log");
        if (code == 0) {
            result.put("otherTests", "passed");
            lines.add("Other tests: PASSED (mvnw verify, without the tests tagged flaky).");
            return;
        }
        result.put("otherTests", "failed");
        List<String> failing = new ArrayList<>();
        try (Stream<Path> all = Files.walk(app)) {
            for (Path xml : all.filter(p -> p.toString().contains("surefire-reports")
                    && p.getFileName().toString().startsWith("TEST-") && p.toString().endsWith(".xml")).toList()) {
                if (Files.getLastModifiedTime(xml).toInstant().isBefore(started)) continue;
                int[] c = suite(xml);
                if (c != null && c[1] > 0) failing.add(xml.getFileName().toString().replaceFirst("^TEST-", "").replaceFirst("\\.xml$", ""));
            }
        }
        lines.add("Other tests: FAILED (exit code " + code + "). Failing: "
                + (failing.isEmpty() ? "see the log (perhaps a compile error)" : String.join(", ", failing)) + ".");
    }

    /** 3. The scenario's browser test, in its module with the profile of the same name. */
    private void browserTest(String module, String pattern) throws Exception {
        int code = maven(List.of("-q", "-pl", module, "-am", "verify", "-P" + module, "-Dtest=" + pattern,
                "-Dsurefire.failIfNoSpecifiedTests=false"), out + "-browser.log");
        result.put("browserTest", code == 0 ? "passed" : "failed");
        lines.add("Browser test " + pattern + " (" + module + "): " + result.get("browserTest").toUpperCase(Locale.ROOT) + ".");
    }

    /** Runs the application's Maven wrapper in its folder, output to the log; returns the exit code. */
    private int maven(List<String> args, String log) throws Exception {
        List<String> command = new ArrayList<>();
        if (WINDOWS) {
            command.addAll(List.of("cmd", "/c", app.resolve("mvnw.cmd").toString()));
        } else {
            command.add(app.resolve("mvnw").toString());
        }
        command.addAll(args);
        Process p = new ProcessBuilder(command).directory(app.toFile()).redirectErrorStream(true)
                .redirectOutput(Path.of(log).toFile()).start();
        return p.waitFor();
    }

    /** Tests and failed tests (failures + errors) of the class's JUnit XML in the folder, or null when there is none. */
    private static int[] counts(Path reports, String checkClass) throws Exception {
        if (!Files.isDirectory(reports)) return null;
        try (Stream<Path> all = Files.list(reports)) {
            Path xml = all.filter(p -> {
                String n = p.getFileName().toString();
                return n.startsWith("TEST-") && n.endsWith("." + checkClass + ".xml");
            }).findFirst().orElse(null);
            return xml == null ? null : suite(xml);
        }
    }

    private static int[] suite(Path xml) {
        try {
            var factory = DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            Element s = factory.newDocumentBuilder().parse(xml.toFile()).getDocumentElement();
            return new int[]{number(s, "tests"), number(s, "failures") + number(s, "errors")};
        } catch (Exception e) {
            return null;
        }
    }

    private static int number(Element e, String attribute) {
        String v = e.getAttribute(attribute);
        return v.isBlank() ? 0 : Integer.parseInt(v.strip());
    }

    private static void deleteMatching(Path folder, String prefix, String suffix) throws IOException {
        if (folder == null || !Files.isDirectory(folder)) return;
        try (Stream<Path> all = Files.list(folder)) {
            for (Path p : all.toList()) {
                String n = p.getFileName().toString();
                if (n.startsWith(prefix) && n.endsWith(suffix)) Files.deleteIfExists(p);
            }
        }
    }

    private void save() throws IOException {
        Files.write(Path.of(out + "-verified.txt"), lines, StandardCharsets.UTF_8);
        StringBuilder json = new StringBuilder("{\n");
        int i = 0;
        for (Map.Entry<String, String> e : result.entrySet()) {
            json.append("  \"").append(e.getKey()).append("\": \"")
                    .append(e.getValue().replace("\\", "\\\\").replace("\"", "\\\"")).append('"')
                    .append(++i < result.size() ? ",\n" : "\n");
        }
        Files.writeString(Path.of(out + "-verified.json"), json.append("}\n").toString(), StandardCharsets.UTF_8);
    }
}
