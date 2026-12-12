package annotate4j.classfile.manipulator.match;

import org.testng.Assert;
import org.testng.annotations.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

/**
 * The truth model of the match bench (stage 1, task 1.2a): the facts of
 * {@link MappingFile} plus the provenance of the base give every class its primary
 * original, its sources and contributors, its completeness and its kind — with the
 * vendored sources of the application as their own kind, so the safety gates do not
 * count a correct LIBRARY verdict on vendored library code as a false one.
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class MatchTruthTest {

    private static final String SYNTHETIC = String.join("\n",
            "com.example.KeptApp -> com.example.KeptApp:",
            "com.example.PureLib -> a.b:",
            "com.example.Vendored -> a.c:",
            "    1:1:void <init>():0:0 -> <init>",
            "com.example.InlinedIntoLib -> a.d:",
            "com.example.LibDonor -> a.d:",
            "com.example.OwnerOnlyApp -> a.g:",
            "com.example.LibHost -> a.f:",
            "    void com.example.OwnerOnlyApp.lambda():0:0 -> f",
            "com.example.Invisible -> nowhere:",
            "");

    private static MatchTruth truth() throws IOException {
        return truth(SYNTHETIC);
    }

    private static MatchTruth truth(String mapping) throws IOException {
        Path file = Files.createTempDirectory("truth").resolve("mapping.txt");
        Files.writeString(file, mapping, StandardCharsets.UTF_8);
        return MatchTruth.builder()
                .mapping(MappingFile.parse(file))
                .appClasses(Set.of(
                        "com/example/KeptApp",
                        "com/example/Vendored",
                        "com/example/InlinedIntoLib",
                        "com/example/OwnerOnlyApp"))
                .vendoredPrefixes(Set.of("com/example/Vendored"))
                .build();
    }

    public void aKeptApplicationClassIsCompleteAndApp() throws IOException {
        MatchTruth.ClassTruth truth = truth().of("com/example/KeptApp");
        Assert.assertEquals(truth.completeness(), MatchTruth.Completeness.COMPLETE);
        Assert.assertEquals(truth.kind(), java.util.Optional.of(MatchTruth.Kind.APP));
        Assert.assertEquals(truth.primaryOriginal(), "com/example/KeptApp");
        Assert.assertEquals(truth.classSources(), Set.of("com/example/KeptApp"));
    }

    public void aRenamedLibraryClassIsPureAndLibrary() throws IOException {
        MatchTruth.ClassTruth truth = truth().of("a/b");
        Assert.assertEquals(truth.completeness(), MatchTruth.Completeness.COMPLETE);
        Assert.assertEquals(truth.kind(), java.util.Optional.of(MatchTruth.Kind.LIBRARY));
        Assert.assertEquals(truth.primaryOriginal(), "com/example/PureLib");
    }

    public void vendoredSourcesGiveTheirOwnKind() throws IOException {
        MatchTruth.ClassTruth truth = truth().of("a/c");
        Assert.assertEquals(truth.kind(), java.util.Optional.of(MatchTruth.Kind.VENDORED),
                "the vendored prefix turns the app-owned source into the vendored kind");
    }

    public void anApplicationContributorMakesTheMergedClassApp() throws IOException {
        MatchTruth.ClassTruth truth = truth().of("a/d");
        Assert.assertEquals(truth.completeness(), MatchTruth.Completeness.COMPLETE);
        Assert.assertEquals(truth.kind(), java.util.Optional.of(MatchTruth.Kind.APP),
                "any application contributor makes the kind APP, vendored or not");
        Assert.assertEquals(truth.primaryOriginal(), null,
                "two class-line originals have no single primary");
        Assert.assertEquals(truth.contributors(),
                Set.of("com/example/InlinedIntoLib", "com/example/LibDonor"));
    }

    public void anApplicationOwnerMakesTheHostBlockApp() throws IOException {
        MatchTruth.ClassTruth host = truth().of("a/f");
        Assert.assertEquals(host.completeness(), MatchTruth.Completeness.COMPLETE);
        Assert.assertEquals(host.kind(), java.util.Optional.of(MatchTruth.Kind.APP),
                "a member owner from the application makes the host block APP");
        Assert.assertEquals(host.contributors(),
                Set.of("com/example/LibHost", "com/example/OwnerOnlyApp"));
        MatchTruth.ClassTruth owner = truth().of("a/g");
        Assert.assertEquals(owner.kind(), java.util.Optional.of(MatchTruth.Kind.APP),
                "the application class keeps its own kind in its own block");
    }

    public void aClassOutsideTheBaseIsUnknown() throws IOException {
        MatchTruth.ClassTruth truth = truth().of("nowhere");
        // nowhere maps to com.example.Invisible: one class line, no app membership
        Assert.assertEquals(truth.completeness(), MatchTruth.Completeness.COMPLETE);
        Assert.assertEquals(truth.kind(), java.util.Optional.of(MatchTruth.Kind.LIBRARY));

        MatchTruth.ClassTruth absent = truth().of("never/mapped");
        Assert.assertEquals(absent.completeness(), MatchTruth.Completeness.UNKNOWN);
        Assert.assertEquals(absent.kind(), java.util.Optional.empty());
        Assert.assertEquals(absent.primaryOriginal(), null);
    }

    public void kindOfNamesAnArbitraryOriginal() throws IOException {
        MatchTruth t = truth();
        Assert.assertEquals(t.kindOf("com/example/KeptApp"), java.util.Optional.of(MatchTruth.Kind.APP));
        Assert.assertEquals(t.kindOf("com/example/Vendored"), java.util.Optional.of(MatchTruth.Kind.VENDORED));
        Assert.assertEquals(t.kindOf("com/example/LibDonor"), java.util.Optional.of(MatchTruth.Kind.LIBRARY));
    }
}
