package annotate4j.classfile.manipulator.match;

import org.testng.Assert;
import org.testng.annotations.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The mapping reader of the match bench (stage 1, task 1.2): a synthetic mapping with
 * every marker of the R8 2.x format gives its expected category, and every kind of member
 * line names its owner.
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class MappingFileTest {

    private static final String SYNTHETIC = String.join("\n",
            "# {\"id\":\"com.android.tools.r8.mapping\",\"version\":\"2.2\"}",
            "# pg_map_id: deadbeef",
            "com.example.Kept -> com.example.Kept:",
            "com.example.Pure -> a.b:",
            "com.example.Synth -> a.c:",
            "# {\"id\":\"com.android.tools.r8.synthesized\"}",
            "    1:1:void <init>():0:0 -> <init>",
            "com.example.MergedOne -> a.d:",
            "com.example.MergedTwo -> a.d:",
            "    java.lang.String a.b.field -> x",
            "    java.util.List<java.lang.String> a.b.listField -> y",
            "    4:4:int com.example.MergedOne.method(int):8:8 -> z",
            "    int methodNoOwner(int):5:5 -> w",
            "      # {\"id\":\"com.android.tools.r8.residualsignature\",\"signature\":\"(I)V\"}",
            "    1:1:int first():1:1 -> m:2:2:int second():2:2 -> n",
            "com.example.Gone -> com.android.tools.r8.R8$$REMOVED$$CLASS$$1:",
            "# {\"id\":\"com.android.tools.r8.somethingunknown\",\"extra\":1}",
            "");

    public void syntheticMappingGivesEveryCategory() throws IOException {
        MappingFile mapping = MappingFile.parse(textFile(SYNTHETIC));
        Assert.assertEquals(mapping.category("com/example/Kept"), MappingFile.Category.KEPT);
        Assert.assertEquals(mapping.category("a/b"), MappingFile.Category.PURE);
        Assert.assertEquals(mapping.category("a/c"), MappingFile.Category.SYNTHESIZED);
        Assert.assertEquals(mapping.category("a/d"), MappingFile.Category.MERGED);
        Assert.assertEquals(mapping.classes().size(), 5, "the distinct obfuscated classes");
    }

    public void classLinesGiveTheOriginals() throws IOException {
        MappingFile mapping = MappingFile.parse(textFile(SYNTHETIC));
        Assert.assertEquals(mapping.originals("com/example/Kept"),
                java.util.Set.of("com/example/Kept"));
        Assert.assertEquals(mapping.originals("a/d"),
                java.util.Set.of("com/example/MergedOne", "com/example/MergedTwo"));
        Assert.assertTrue(mapping.originals("a/missing").isEmpty(),
                "a class outside the mapping has no originals");
    }

    public void memberLinesNameTheirOwners() throws IOException {
        MappingFile mapping = MappingFile.parse(textFile(SYNTHETIC));
        // the explicit owners of the member lines, and the ownerless lines belong to the
        // class line they follow (com.example.MergedTwo here)
        Assert.assertEquals(mapping.owners("a/d"),
                java.util.Set.of("a/b", "com/example/MergedOne", "com/example/MergedTwo"));
        Assert.assertTrue(mapping.owners("a/b").isEmpty(),
                "the members of the merged block name other originals, not the pure class");
        Assert.assertEquals(mapping.owners("a/c"), java.util.Set.of("com/example/Synth"),
                "the ownerless constructor belongs to its own class line");
    }

    public void markersAreFactsNotErrors() throws IOException {
        MappingFile mapping = MappingFile.parse(textFile(SYNTHETIC));
        Assert.assertTrue(mapping.isSynthesized("a/c"), "the synthesized marker marks its class");
        Assert.assertFalse(mapping.isSynthesized("a/b"), "the marker does not leak to other classes");
        java.util.List<MappingFile.Marker> markers = mapping.markers();
        Assert.assertTrue(markers.stream().anyMatch(m -> m.id().equals("com.android.tools.r8.residualsignature")),
                "the residual signature is preserved as a fact");
        Assert.assertTrue(markers.stream().anyMatch(m -> m.id().equals("com.android.tools.r8.somethingunknown")),
                "an unknown marker is preserved, not an error");
        Assert.assertEquals(markers.get(0).id(), "com.android.tools.r8.mapping",
                "the header marker precedes the classes");
    }

    public void removedClassesAreRecognized() throws IOException {
        MappingFile mapping = MappingFile.parse(textFile(SYNTHETIC));
        Assert.assertTrue(mapping.isRemovedClass("com/android/tools/r8/R8$$REMOVED$$CLASS$$1"));
        Assert.assertFalse(mapping.isRemovedClass("a/b"));
        Assert.assertEquals(mapping.originals("com/android/tools/r8/R8$$REMOVED$$CLASS$$1"),
                java.util.Set.of("com/example/Gone"));
    }

    public void theBenchMappingSampleParses() throws Exception {
        try (java.io.InputStream in = MappingFileTest.class.getResourceAsStream("/match/mapping-sample.txt")) {
            Assert.assertNotNull(in, "the committed sample of the bench mapping");
            Path file = Files.createTempDirectory("mapping-sample").resolve("sample.txt");
            Files.writeString(file, new String(in.readAllBytes(), StandardCharsets.UTF_8));
            MappingFile mapping = MappingFile.parse(file);
            Assert.assertTrue(mapping.classes().size() >= 4, "the sample classes parse: "
                    + mapping.classes().size());
            Assert.assertTrue(mapping.markers().stream()
                            .anyMatch(m -> m.id().equals("com.android.tools.r8.synthesized")),
                    "the sample holds a synthesized marker");
        }
    }

    private static Path textFile(String text) throws IOException {
        Path file = Files.createTempDirectory("mapping").resolve("mapping.txt");
        Files.writeString(file, text, StandardCharsets.UTF_8);
        return file;
    }
}
