package annotate4j.classfile.manipulator.space;

import annotate4j.classfile.ClassFileFixtures;
import annotate4j.classfile.JarFixtures;
import annotate4j.classfile.manipulator.rename.RenameOptions;
import annotate4j.classfile.manipulator.rename.Renamer;
import org.testng.Assert;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The filtered writer over the stored entries (stage 5, task 5.3): a subset of the
 * entries of a {@link ClassSpace} written to a jar by the contract of {@link JarWriter} —
 * every entry under its output path, in the order given, the unchanged ones from their
 * original bytes, a renamed class from its model under its new canonical path, nothing
 * partial, the jar published by a move from a temporary file. The split of the known
 * class match writes its two parts through this writer; the tests pin the subset, the
 * bytes, the renamed path, the empty subset and the deterministic output.
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class EntryJarWriterTest {

    private static final String GREETER = """
            package lib.greeter;

            public class Greeter {
                public String hello() {
                    return "greeter-hello";
                }

                public String bye() {
                    return "greeter-bye";
                }
            }
            """;

    private static final String STRANGER = """
            package lib.fill;

            public class Stranger {
                public String t() {
                    return "stranger-one";
                }
            }
            """;

    private static final String KEEP_ME = "just a resource";

    private ClassSpace space;
    private Map<String, byte[]> originalContent;

    @BeforeClass
    public void buildTheSpace() throws Exception {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("lib/greeter/Greeter.java", GREETER);
        sources.put("lib/fill/Stranger.java", STRANGER);
        Path classes = ClassFileFixtures.compileDirectory(sources, "--release", "8");
        Path jar = JarFixtures.jar()
                .addAll(JarFixtures.classFiles(classes))
                .add(JarFixtures.file("META-INF/README.txt", KEEP_ME.getBytes(StandardCharsets.UTF_8)))
                .add(JarFixtures.directory("lib/"))
                .write(Files.createTempDirectory("entry-writer").resolve("input.jar"));
        space = ClassSpace.load(jar);
        originalContent = unpacked(jar);
    }

    public void aSubsetOfEntriesIsWrittenFromTheOriginalBytes() throws Exception {
        List<StoredEntry> subset = new ArrayList<>();
        for (StoredEntry entry : space.entries()) {
            if (entry.isClassFile() || "META-INF/README.txt".equals(entry.outputPath())) {
                subset.add(entry);
            }
        }
        Assert.assertEquals(subset.size(), 3, "the subset holds the two classes and the resource");
        Path out = Files.createTempDirectory("entry-writer").resolve("subset.jar");
        JarWriteReport report = new EntryJarWriter(subset).write(out);
        Assert.assertTrue(report.problems().isEmpty(), "nothing to report: " + report.problems());
        Map<String, byte[]> written = unpacked(out);
        Assert.assertEquals(written.keySet(), Set.of(
                        "lib/greeter/Greeter.class", "lib/fill/Stranger.class", "META-INF/README.txt"),
                "exactly the subset is written");
        for (Map.Entry<String, byte[]> entry : written.entrySet()) {
            Assert.assertEquals(entry.getValue(), originalContent.get(entry.getKey()),
                    entry.getKey() + " is written from its original bytes");
        }
    }

    public void aRenamedClassIsWrittenUnderItsNewPath() throws Exception {
        ClassSpace renaming = ClassSpace.load(space.entries().get(0).source().orElseThrow());
        Renamer renamer = new Renamer(renaming, RenameOptions.defaults());
        renamer.renameClass("lib/greeter/Greeter", "moved/Renamed");
        Assert.assertFalse(renamer.check().hasErrors(), "the fixture renaming is refused");
        renamer.apply();
        List<StoredEntry> subset = new ArrayList<>();
        for (StoredEntry entry : renaming.entries()) {
            if (entry.isClassFile() && entry.outputPath().equals("moved/Renamed.class")) {
                subset.add(entry);
            }
        }
        Assert.assertEquals(subset.size(), 1, "the renamed class is one entry of the subset");
        Path out = Files.createTempDirectory("entry-writer").resolve("renamed.jar");
        new EntryJarWriter(subset).write(out);
        Map<String, byte[]> written = unpacked(out);
        Assert.assertEquals(written.keySet(), Set.of("moved/Renamed.class"),
                "the renamed class is written under its new canonical path");
        Assert.assertNotEquals(written.get("moved/Renamed.class"), originalContent.get("lib/greeter/Greeter.class"),
                "the renamed class is written from its model, not from the original bytes");
    }

    public void anEmptySubsetWritesAnEmptyJar() throws Exception {
        Path out = Files.createTempDirectory("entry-writer").resolve("empty.jar");
        JarWriteReport report = new EntryJarWriter(List.of()).write(out);
        Assert.assertTrue(report.problems().isEmpty(), "nothing to report: " + report.problems());
        Assert.assertTrue(Files.exists(out), "the empty jar is written");
        Assert.assertEquals(unpacked(out).keySet(), Set.of(), "the jar holds no entries");
    }

    public void twoWritesOfOneSubsetAreDeterministic() throws Exception {
        Path work = Files.createTempDirectory("entry-writer");
        List<StoredEntry> subset = new ArrayList<>(space.entries());
        new EntryJarWriter(subset).write(work.resolve("first.jar"));
        new EntryJarWriter(subset).write(work.resolve("second.jar"));
        Map<String, byte[]> first = unpacked(work.resolve("first.jar"));
        Map<String, byte[]> second = unpacked(work.resolve("second.jar"));
        Assert.assertEquals(first.keySet(), second.keySet());
        for (String name : first.keySet()) {
            Assert.assertTrue(Arrays.equals(first.get(name), second.get(name)),
                    name + " is written the same both times");
        }
    }

    public void aFailedMovePublishesNothing() throws Exception {
        Path work = Files.createTempDirectory("entry-writer");
        Path out = work.resolve("never.jar");
        EntryJarWriter writer = new EntryJarWriter(new ArrayList<>(space.entries()));
        writer.hook(new EntryJarWriter.Hook() {
            @Override
            public void moveIntoPlace(Path temporary, Path destination) throws IOException {
                throw new IOException("the move is refused by the test");
            }
        });
        Assert.assertThrows(IOException.class, () -> writer.write(out));
        Assert.assertFalse(Files.exists(out), "the destination is not published");
        try (var files = Files.list(work)) {
            Assert.assertEquals(files.count(), 0, "no temporary file is left behind");
        }
    }

    // ---------------------------------------------------------------- helpers

    /** The entries of a jar by path, unpacked, in the order of the central directory. */
    private static Map<String, byte[]> unpacked(Path jar) throws IOException {
        Map<String, byte[]> out = new TreeMap<>();
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            for (ZipEntry entry : List.copyOf(java.util.Collections.list(zip.entries()))) {
                if (!entry.isDirectory()) {
                    try (var in = zip.getInputStream(entry)) {
                        out.put(entry.getName(), in.readAllBytes());
                    }
                }
            }
        }
        return out;
    }
}
