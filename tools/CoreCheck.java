import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import javax.tools.ToolProvider;

/** Run from the repository root with "java tools/CoreCheck.java". No Gradle, mod jars or network. */
public final class CoreCheck {
    public static void main(String[] args) throws Exception {
        Path output = Path.of("build", "core-check");
        Files.createDirectories(output);
        Path classes = Files.createTempDirectory(output, "classes-");
        try {
            List<String> options = new ArrayList<>(List.of("--release", "8", "-encoding", "UTF-8",
                "-Xlint:all,-options", "-Werror", "-proc:none", "-classpath", classes.toString(), "-d", classes.toString()));
            List<String> tests = new ArrayList<>();
            // Build the core first, so even a reference to a renderer-independent view model fails.
            for (String layer : List.of("core", "presentation", "content/plan")) {
                for (String root : List.of("src/main/java", "src/coreTest/java")) {
                    int before = options.size();
                    Path folder = Path.of(root, "biotech", layer);
                    if (!Files.isDirectory(folder)) continue;
                    try (Stream<Path> files = Files.walk(folder)) {
                        files.filter(p -> p.toString().endsWith(".java")).sorted().forEach(p -> {
                            options.add(p.toString());
                            if (root.startsWith("src/coreTest") && p.toString().endsWith("Test.java")) {
                                String name = Path.of(root).relativize(p).toString().replace(java.io.File.separatorChar, '.');
                                tests.add(name.substring(0, name.length() - 5));
                            }
                        });
                    }
                    if (options.size() > before) {
                        int status = ToolProvider.getSystemJavaCompiler().run(null, null, null, options.toArray(new String[0]));
                        if (status != 0) throw new AssertionError("Standalone compilation failed for " + folder);
                        options.subList(before, options.size()).clear();
                    }
                }
            }
            if (!tests.contains("biotech.core.batch.BatchTest")) throw new AssertionError("Missing portability suite");
            try (URLClassLoader loader = new URLClassLoader(new URL[] { classes.toUri().toURL(), Path.of("src/main/resources").toUri().toURL() },
                ClassLoader.getPlatformClassLoader())) {
                for (String test : tests) {
                    loader.loadClass(test).getMethod("main", String[].class).invoke(null, (Object) new String[0]);
                }
            }
            System.out.println("CoreCheck OK: " + tests.size() + " standalone suites (Java 8 API)");
        } finally {
            try (Stream<Path> files = Files.walk(classes)) {
                for (Path p : files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(p);
            }
        }
    }
}
