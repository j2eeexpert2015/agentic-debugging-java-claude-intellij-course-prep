import org.w3c.dom.Element;

import javax.xml.parsers.DocumentBuilderFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/**
 * Reads the results of the fix checks ({@code *FixCheckTest}, tag fix-check) after Maven ran them, and says whether
 * they came out as expected. Plain Java, no libraries:
 *
 * <pre>
 *   java tools/FixChecks.java --app &lt;application folder&gt; --modules shopflow,debugging-lab --expect fail
 *   java tools/FixChecks.java --app &lt;application folder&gt; --modules shopflow,debugging-lab --expect pass
 * </pre>
 *
 * {@code --expect fail}: the code still has the problems (check-scenarios.cmd); every fix check must have at least one
 * failing test, which shows that it tests the problem. {@code --expect pass}: the solutions are applied
 * (check-solutions.cmd); every test of every fix check must pass, which shows that the fix checks can be met and the
 * solutions are complete. Exit code 0 when all came out as expected, 1 otherwise, 2 when no results were found.
 */
public class FixChecks {

    public static void main(String[] args) throws Exception {
        Path app = null;
        List<String> modules = List.of();
        String expect = null;
        for (int i = 0; i + 1 < args.length; i += 2) {
            switch (args[i]) {
                case "--app" -> app = Path.of(args[i + 1]);
                case "--modules" -> modules = List.of(args[i + 1].split(","));
                case "--expect" -> expect = args[i + 1];
                default -> { }
            }
        }
        if (app == null || modules.isEmpty() || !("fail".equals(expect) || "pass".equals(expect))) {
            System.err.println("Usage: java tools/FixChecks.java --app <folder> --modules <m1,m2> --expect fail|pass");
            System.exit(2);
        }
        int found = 0, unexpected = 0;
        for (String module : modules) {
            Path reports = app.resolve(module.strip()).resolve("target").resolve("surefire-reports");
            if (!Files.isDirectory(reports)) continue;
            List<Path> xmls;
            try (Stream<Path> all = Files.list(reports)) {
                xmls = all.filter(p -> p.getFileName().toString().startsWith("TEST-")
                        && p.getFileName().toString().endsWith("FixCheckTest.xml")).sorted().toList();
            }
            for (Path xml : xmls) {
                Element suite = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml.toFile()).getDocumentElement();
                int tests = number(suite, "tests");
                int failed = number(suite, "failures") + number(suite, "errors");
                String name = xml.getFileName().toString().replaceFirst("^TEST-", "").replaceFirst("\\.xml$", "");
                name = name.substring(name.lastIndexOf('.') + 1);
                boolean ok = "fail".equals(expect) ? failed > 0 : failed == 0 && tests > 0;
                found++;
                if (!ok) unexpected++;
                System.out.println("  " + (ok ? "as expected  " : "NOT EXPECTED ") + name + ": " + failed + " of " + tests
                        + " tests fail" + ("fail".equals(expect)
                        ? (ok ? "" : " (it should fail while the problem is there)")
                        : (ok ? "" : " (it should pass with the solution)")));
            }
        }
        if (found == 0) {
            System.out.println("  No fix check results found.");
            System.exit(2);
        }
        System.exit(unexpected == 0 ? 0 : 1);
    }

    private static int number(Element e, String attribute) {
        String v = e.getAttribute(attribute);
        return v.isBlank() ? 0 : Integer.parseInt(v.strip());
    }
}
