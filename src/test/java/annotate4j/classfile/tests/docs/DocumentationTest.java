package annotate4j.classfile.tests.docs;

import org.testng.Assert;
import org.testng.annotations.Test;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

/**
 * Documentation test of the manipulator, adapted from {@code DocumentationTest} of
 * annotate4j-classfile (plan task 1.0, decision D24): the rules of
 * {@code docs/update-documents.md} are checked, not only written down. The validator
 * rule table check of the model is omitted here because the validator and its 22 rules
 * live in annotate4j-classfile.
 * <ul>
 * <li>(a) the docs root holds exactly the declared entries, and the module layout of
 * {@code functions/} and {@code design/} is well formed: module indexes
 * {@code <module>.md} next to module directories {@code <module>/} whose documents are
 * named {@code <number>-<name>.md} with unique numbers;</li>
 * <li>(b) every relative link of the root {@code README.md} and of every document under
 * {@code docs/} resolves;</li>
 * <li>(c) every cited {@code src/...} path exists in the tree;</li>
 * <li>(d) the hub {@code docs/PROJECT.md} keeps its two navigation sections and links
 * every module index, and every module index links each document of its module;</li>
 * <li>(e) every fenced {@code java} block that declares a {@code public class}, in the root
 * {@code README.md} and in {@code docs/functions/}, compiles against the current API and
 * runs its {@code main}.</li>
 * </ul>
 *
 * @author Eugene Savin
 */
public class DocumentationTest {

    /** What the docs root may hold: nothing else belongs there. */
    private static final Set<String> DOCS_ROOT_ENTRIES =
            Set.of("README.md", "PROJECT.md", "update-documents.md", "maintaining.md",
                    "project-conventions.md", "functions", "design");

    /** {@code 01-annotated-binary-loader.md}: a number, a hyphen, lower-case words. */
    private static final Pattern DOC_NAME = Pattern.compile("\\d+-[a-z0-9]+(?:-[a-z0-9]+)*\\.md");

    /** {@code space-manipulator.md}: a module index, lower-case words, no number. */
    private static final Pattern MODULE_NAME = Pattern.compile("[a-z0-9]+(?:-[a-z0-9]+)*\\.md");

    /** A markdown link; an image ({@code ![...]}) is not a navigation link. */
    private static final Pattern LINK = Pattern.compile("(?!!)\\[[^]]*]\\(\\s*([^)\\s]+)\\s*(?:\"[^\"]*\")?\\s*\\)");

    /** A repository path as the docs cite it: {@code src/main/java/.../File.java}. */
    private static final Pattern SOURCE_PATH = Pattern.compile("(?<![A-Za-z0-9_./-])src/[A-Za-z0-9/._-]+");

    private static final Pattern JAVA_BLOCK = Pattern.compile("(?s)```java\\R(.*?)```");

    private static final Pattern PUBLIC_CLASS = Pattern.compile("public\\s+(?:final\\s+)?class\\s+(\\w+)");

    private static final String HUB = "docs/PROJECT.md";

    @Test
    public void testTheDocsRootHoldsExactlyTheDeclaredEntries() throws IOException {
        Path docs = basedir().resolve("docs");
        Assert.assertTrue(Files.isDirectory(docs), "the documentation skeleton is missing: " + docs
                + " does not exist");
        Set<String> root = new TreeSet<>();
        try (Stream<Path> children = Files.list(docs)) {
            children.forEach(child -> {
                if (!child.getFileName().toString().startsWith(".")) {
                    root.add(child.getFileName().toString());
                }
            });
        }
        Assert.assertEquals(root, DOCS_ROOT_ENTRIES, "the docs root must hold exactly " + DOCS_ROOT_ENTRIES + ": " + docs);

        for (String directory : List.of("functions", "design")) {
            List<Path> entries;
            try (Stream<Path> children = Files.list(docs.resolve(directory))) {
                entries = children.sorted().toList();
            }
            Assert.assertFalse(entries.isEmpty(), "docs/" + directory + " holds no document");
            for (Path entry : entries) {
                String name = entry.getFileName().toString();
                if (Files.isDirectory(entry)) {
                    Assert.assertTrue(MODULE_NAME.matcher(name + ".md").matches(),
                            "the module directory docs/" + directory + "/" + name + " must be named <module>, lower-case words");
                    Path index = docs.resolve(directory).resolve(name + ".md");
                    Assert.assertTrue(Files.isRegularFile(index),
                            "the module docs/" + directory + "/" + name + " has no index next to it: " + shown(index));
                    Set<Integer> numbers = new TreeSet<>();
                    List<Path> leaves;
                    try (Stream<Path> children = Files.list(entry)) {
                        leaves = children.sorted().toList();
                    }
                    Assert.assertFalse(leaves.isEmpty(),
                            "the module directory docs/" + directory + "/" + name + " holds no document");
                    for (Path leaf : leaves) {
                        String leafName = leaf.getFileName().toString();
                        Assert.assertTrue(Files.isRegularFile(leaf),
                                "docs/" + directory + "/" + name + " holds documents only, no subfolder: " + leafName);
                        Assert.assertTrue(DOC_NAME.matcher(leafName).matches(),
                                "the name of docs/" + directory + "/" + name + "/" + leafName
                                        + " must be <number>-<name>.md, lower-case words");
                        int number = Integer.parseInt(leafName.substring(0, leafName.indexOf('-')));
                        Assert.assertTrue(numbers.add(number),
                                "the number " + number + " is used twice in docs/" + directory + "/" + name + ": " + leafName);
                    }
                } else {
                    Assert.assertTrue(MODULE_NAME.matcher(name).matches(),
                            "the name of docs/" + directory + "/" + name + " must be <module>.md, lower-case words");
                }
            }
        }
    }

    @Test
    public void testEveryRelativeLinkResolves() throws IOException {
        List<Path> documents = documentedFiles();
        for (Path document : documents) {
            // the fenced blocks hold templates and snippets, not navigation
            Matcher matcher = LINK.matcher(withoutFencedBlocks(read(document)));
            int found = 0;
            while (matcher.find()) {
                String target = matcher.group(1);
                if (target.startsWith("http://") || target.startsWith("https://") || target.startsWith("mailto:")
                        || target.startsWith("#")) {
                    continue;
                }
                found++;
                int anchor = target.indexOf('#');
                if (anchor >= 0) {
                    target = target.substring(0, anchor);
                }
                Path resolved = document.getParent().resolve(target).normalize();
                Assert.assertTrue(Files.exists(resolved), document + " links to a path that does not exist: " + target
                        + " (resolved to " + basedir().relativize(resolved) + ")");
            }
            Assert.assertTrue(found > 0, document + " links to no document of the repository");
        }
    }

    @Test
    public void testEveryCitedSourcePathExists() throws IOException {
        for (Path document : documentedFiles()) {
            Matcher matcher = SOURCE_PATH.matcher(read(document));
            while (matcher.find()) {
                // a sentence may end right after the path: the final dot is punctuation, not part of it
                String cited = matcher.group().replaceAll("[.,]+$", "");
                Path path = basedir().resolve(cited);
                Assert.assertTrue(Files.exists(path), document + " cites a path that does not exist in the tree: " + cited);
            }
        }
    }

    @Test
    public void testEveryDocumentIsLinkedFromTheHub() throws IOException {
        Path docs = basedir().resolve("docs");
        Path hubDocument = docs.resolve("PROJECT.md");
        Assert.assertTrue(Files.isRegularFile(hubDocument),
                "the navigation hub of the documentation is missing: " + shown(hubDocument));
        String hub = read(hubDocument);
        Assert.assertTrue(hub.contains("## Function Documentation"),
                HUB + " must keep its navigation section \"## Function Documentation\"");
        Assert.assertTrue(hub.contains("## Technical Design Documents"),
                HUB + " must keep its navigation section \"## Technical Design Documents\"");
        Set<String> linked = new TreeSet<>();
        Matcher matcher = LINK.matcher(hub);
        while (matcher.find()) {
            String target = matcher.group(1);
            if (!target.startsWith("http://") && !target.startsWith("https://")) {
                linked.add(target.startsWith("#") ? target : docs.resolve(target).normalize().getFileName().toString());
            }
        }
        for (String directory : List.of("functions", "design")) {
            try (Stream<Path> children = Files.list(docs.resolve(directory))) {
                for (Path entry : children.sorted().toList()) {
                    String name = entry.getFileName().toString();
                    if (Files.isDirectory(entry)) {
                        Path index = docs.resolve(directory).resolve(name + ".md");
                        Assert.assertTrue(Files.isRegularFile(index),
                                "the module docs/" + directory + "/" + name + " has no index next to it: " + shown(index));
                        Assert.assertTrue(linked.contains(name + ".md"),
                                HUB + " must link the module index docs/" + directory + "/" + name + ".md");
                        Set<String> indexLinked = new TreeSet<>();
                        Matcher indexMatcher = LINK.matcher(read(index));
                        while (indexMatcher.find()) {
                            String target = indexMatcher.group(1);
                            if (!target.startsWith("http://") && !target.startsWith("https://")) {
                                indexLinked.add(index.getParent().resolve(target).normalize()
                                        .getFileName().toString());
                            }
                        }
                        try (Stream<Path> leaves = Files.list(entry)) {
                            for (Path leaf : leaves.sorted().toList()) {
                                Assert.assertTrue(indexLinked.contains(leaf.getFileName().toString()),
                                        shown(index) + " must link its document " + directory + "/" + name + "/"
                                                + leaf.getFileName());
                            }
                        }
                    } else {
                        Assert.assertTrue(linked.contains(name),
                                HUB + " must link the document docs/" + directory + "/" + name);
                    }
                }
            }
        }
    }

    @Test
    public void testJavaExamplesCompileAndRunAgainstTheCurrentApi() throws Exception {
        List<Path> documents = new ArrayList<>();
        documents.add(basedir().resolve("README.md"));
        Path functions = basedir().resolve("docs").resolve("functions");
        try (Stream<Path> files = Files.walk(functions)) {
            files.filter(Files::isRegularFile)
                    .filter(path -> !path.getFileName().toString().startsWith("."))
                    .sorted().forEach(documents::add);
        }
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        Assert.assertNotNull(compiler, "the documentation test needs a JDK (javax.tools.JavaCompiler)");
        Path workDir = Files.createTempDirectory("classfile-documentation-examples");
        try {
            int examples = 0;
            for (Path document : documents) {
                Assert.assertTrue(Files.isRegularFile(document), "the documentation skeleton of plan task 1.0 is missing: "
                        + shown(document) + " does not exist");
                for (String block : javaBlocks(read(document))) {
                    if (!block.contains("public class")) {
                        continue;      // a snippet that is not a complete example
                    }
                    examples++;
                    String className = compile(block, workDir, document);
                    if (block.contains("public static void main(String[]")) {
                        runMain(workDir, className, document);
                    }
                }
            }
            Assert.assertTrue(examples >= 2, "the README and docs/functions/ must hold runnable Java examples, found " + examples);
        } finally {
            deleteRecursively(workDir.toFile());
        }
    }

    // ---- files ----

    /** The root README.md and every document under docs/, in a fixed order. */
    private static List<Path> documentedFiles() throws IOException {
        Path docs = basedir().resolve("docs");
        Assert.assertTrue(Files.isDirectory(docs), "the documentation skeleton of plan task 1.0 is missing: " + docs
                + " does not exist");
        List<Path> documents = new ArrayList<>();
        documents.add(basedir().resolve("README.md"));
        try (Stream<Path> files = Files.walk(docs)) {
            files.filter(Files::isRegularFile)
                    .filter(path -> !path.getFileName().toString().startsWith("."))
                    .sorted().forEach(documents::add);
        }
        return documents;
    }

    /** The document without its fenced code blocks: a template inside them is not a link of the document. */
    private static String withoutFencedBlocks(String document) {
        return document.replaceAll("(?s)```.*?```", "");
    }

    private static List<String> javaBlocks(String document) {
        List<String> blocks = new ArrayList<>();
        Matcher matcher = JAVA_BLOCK.matcher(document);
        while (matcher.find()) {
            blocks.add(matcher.group(1));
        }
        return blocks;
    }

    private static String read(Path document) throws IOException {
        return Files.readString(document, StandardCharsets.UTF_8);
    }

    /** The repository root: the module directory surefire runs in. */
    private static Path basedir() throws IOException {
        return new File(System.getProperty("basedir", ".")).getCanonicalFile().toPath();
    }

    private static String compile(String source, Path workDir, Path document) throws IOException {
        Matcher matcher = PUBLIC_CLASS.matcher(source);
        Assert.assertTrue(matcher.find(), shown(document) + " has a Java example that declares no public class");
        String className = matcher.group(1);
        Path sourceFile = workDir.resolve(className + ".java");
        Files.writeString(sourceFile, source, StandardCharsets.UTF_8);
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        int result = compiler.run(null, null, null,
                "-classpath", System.getProperty("java.class.path"),
                "-d", workDir.toString(),
                sourceFile.toString());
        Assert.assertEquals(result, 0, "the Java example " + className + " of " + shown(document)
                + " must compile against the current public API");
        return className;
    }

    /**
     * Runs the main method of an example. Core logs one WARNING per load tree for a
     * structure without a `setConstantPoolList` setter — expected for a class file — so
     * the logger of core is silenced while the example runs, as the corpus tests do.
     */
    private static void runMain(Path classesDir, String className, Path document) throws Exception {
        Logger logger = Logger.getLogger("annotate4j.core");
        Level level = logger.getLevel();
        logger.setLevel(Level.SEVERE);
        try {
            URL[] urls = {classesDir.toUri().toURL()};
            try (URLClassLoader loader = new URLClassLoader(urls, DocumentationTest.class.getClassLoader())) {
                Class<?> example = Class.forName(className, true, loader);
                Method main = example.getMethod("main", String[].class);
                try {
                    main.invoke(null, (Object) new String[0]);
                } catch (InvocationTargetException e) {
                    Assert.fail("the Java example " + className + " of " + shown(document)
                            + " failed at run time: " + e.getCause(), e.getCause());
                }
            }
        } finally {
            logger.setLevel(level);
        }
    }

    /** The path of a document as the assertion messages name it: relative to the repository root. */
    private static String shown(Path document) throws IOException {
        return basedir().relativize(document).toString();
    }

    private static void deleteRecursively(File file) {
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        if (!file.delete() && file.exists()) {
            file.deleteOnExit();
        }
    }
}
