import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * After a run has been put back to the baseline: deletes compiled classes whose source file no longer exists, for
 * example a regression test the agent wrote and the script removed again. Without this, Maven still finds such a class
 * in {@code target/test-classes} and runs it in the next run's {@code mvnw test} (seen 7 Dec 2026: the Haiku run's
 * FailedCheckoutRollbackTest and the Sonnet run's OrderServiceRollbackTest stayed after their sources were put back).
 * Classes with a source are left alone, so IntelliJ's and Maven's builds stay as they are. Plain Java, no libraries:
 *
 * <pre>
 *   java tools/CleanStaleClasses.java --app &lt;demo application folder&gt;
 * </pre>
 *
 * In every {@code target} folder of a module (a folder next to {@code src}): {@code classes} is matched against
 * {@code src/main/java} and {@code src/main/kotlin}, {@code test-classes} against {@code src/test/java} and
 * {@code src/test/kotlin}. An inner class ({@code Outer$Inner.class}) belongs to its outer class's source. Prints one
 * line per deleted file; nothing when there is nothing to delete. It also empties {@code target/surefire-reports} and
 * {@code target/failsafe-reports}, so the next run sees only its own test reports.
 */
public final class CleanStaleClasses {

    private CleanStaleClasses() {
    }

    public static void main(String[] args) throws IOException {
        Path app = null;
        for (int i = 0; i + 1 < args.length; i++) if ("--app".equals(args[i])) app = Path.of(args[i + 1]);
        if (app == null || !Files.isDirectory(app)) {
            System.err.println("Usage: java tools/CleanStaleClasses.java --app <demo application folder>");
            System.exit(2);
        }
        List<Path> modules = new ArrayList<>();
        try (Stream<Path> dirs = Files.walk(app, 4)) {
            dirs.filter(d -> d.getFileName() != null && "target".equals(d.getFileName().toString()) && Files.isDirectory(d)
                    && Files.isDirectory(d.resolveSibling("src"))).forEach(t -> modules.add(t.getParent()));
        }
        int deleted = 0;
        for (Path module : modules) {
            deleted += clean(module, module.resolve("target/classes"), module.resolve("src/main"));
            deleted += clean(module, module.resolve("target/test-classes"), module.resolve("src/test"));
        }
        if (deleted > 0) System.out.println("  Removed " + deleted + " compiled class(es) whose source no longer exists.");
        // 8 Dec 2026 (Haiku fix run v2): an old surefire report marked FAILURE, from an earlier run, sent the agent
        // checking file times (2 extra calls). Each run starts without old test reports, so the agent sees only its own.
        int reports = 0;
        for (Path module : modules)
            for (String folder : new String[]{"target/surefire-reports", "target/failsafe-reports"})
                reports += deleteContents(module.resolve(folder));
        if (reports > 0) System.out.println("  Removed " + reports + " old test report file(s).");
    }

    /** Deletes the files in a report folder (and its subfolders), keeping the folder. */
    private static int deleteContents(Path folder) throws IOException {
        if (!Files.isDirectory(folder)) return 0;
        List<Path> all = new ArrayList<>();
        try (Stream<Path> files = Files.walk(folder)) {
            files.filter(f -> !f.equals(folder)).forEach(all::add);
        }
        all.sort((a, b) -> b.getNameCount() - a.getNameCount());   // files before their folders
        int count = 0;
        for (Path f : all) {
            if (Files.isRegularFile(f)) count++;
            Files.deleteIfExists(f);
        }
        return count;
    }

    private static int clean(Path module, Path classes, Path sources) throws IOException {
        if (!Files.isDirectory(classes)) return 0;
        List<Path> stale = new ArrayList<>();
        try (Stream<Path> files = Files.walk(classes)) {
            files.filter(f -> f.toString().endsWith(".class")).forEach(f -> {
                Path rel = classes.relativize(f);
                String name = rel.getFileName().toString();
                String outer = name.substring(0, name.length() - ".class".length());
                int dollar = outer.indexOf('$');
                if (dollar > 0) outer = outer.substring(0, dollar);
                if (outer.equals("package-info") || outer.equals("module-info")) return;
                Path dir = rel.getParent();
                boolean found = false;
                for (String lang : new String[]{"java", "kotlin"}) {
                    Path base = sources.resolve(lang);
                    Path folder = dir == null ? base : base.resolve(dir.toString());
                    if (Files.exists(folder.resolve(outer + ".java")) || Files.exists(folder.resolve(outer + ".kt"))) found = true;
                }
                // a Kotlin file may hold classes of another name: keep anything in a package that has Kotlin sources
                Path kt = dir == null ? sources.resolve("kotlin") : sources.resolve("kotlin").resolve(dir.toString());
                if (!found && Files.isDirectory(kt)) found = true;
                if (!found) stale.add(f);
            });
        }
        for (Path f : stale) {
            Files.deleteIfExists(f);
            System.out.println("  Removed " + module.relativize(f) + " (its source is gone)");
        }
        return stale.size();
    }
}
