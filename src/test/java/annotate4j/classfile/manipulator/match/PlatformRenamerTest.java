package annotate4j.classfile.manipulator.match;

import annotate4j.classfile.manipulator.link.AndroidFixtures;
import annotate4j.classfile.manipulator.link.CompositeExternalDeclarationProvider;
import annotate4j.classfile.manipulator.link.ExternalDeclarationProvider;
import annotate4j.classfile.manipulator.rename.RenameOptions;
import annotate4j.classfile.manipulator.rename.RenameProblem;
import annotate4j.classfile.manipulator.rename.RenameReport;
import annotate4j.classfile.manipulator.rename.Renamer;
import annotate4j.classfile.manipulator.space.ClassNode;
import annotate4j.classfile.manipulator.space.ClassSpace;
import annotate4j.classfile.structure.ClassFile;
import annotate4j.classfile.structure.Method;
import annotate4j.classfile.structure.constantpool.ConstantPoolItem;
import annotate4j.classfile.structure.constantpool.Utf8Info;
import annotate4j.classfile.tests.corpus.LoaderWarnings;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The composite provider at work in the renamer (stage 2, task 2.2): a class of the
 * application that extends an android class and calls it renames with the composite
 * provider over the platform jar — the ancestor is known, so the override contract of
 * the family can be told and no problem of an unknown external declaration appears.
 * With {@code ExternalDeclarationProvider.none()} the same rename cannot tell what the
 * android ancestor declares: the report names {@code W-EXTERNAL-UNKNOWN} — a warning by
 * default, an error with the strict option of {@code RenameOptions}.
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class PlatformRenamerTest {

    public void theMethodOfTheAndroidUserRenamesWithTheCompositeProvider() throws Exception {
        ClassSpace space = space();
        ExternalDeclarationProvider externals =
                new CompositeExternalDeclarationProvider(AndroidFixtures.platformJar());
        Renamer renamer = new Renamer(space, RenameOptions.defaults().strictExternal(true), externals);
        renamer.renameMethod("app/Widget", "size", "()I", "measure");
        RenameReport report = renamer.check();
        Assert.assertFalse(report.hasErrors(), report.toString());
        Assert.assertTrue(report.problems(RenameProblem.EXTERNAL_UNKNOWN).isEmpty(),
                "the android ancestor is known, so nothing is unknown: " + report);
        renamer.apply();
        ClassNode widget = space.node("app/Widget");
        Assert.assertNotNull(widget, "the class keeps its name: only its method moved");
        Set<String> methods = methodNames(widget);
        Assert.assertTrue(methods.contains("measure"), "the method is renamed: " + methods);
        Assert.assertFalse(methods.contains("size"), methods.toString());
        Assert.assertTrue(tokens(widget).contains("F:android/view/View.id:()I"),
                "the call of the android method stands: " + tokens(widget));
    }

    public void theSameRenameWithNoneNamesTheAncestorUnknown() throws Exception {
        // the lenient options: the unknown outside warns
        ClassSpace lenientSpace = space();
        Renamer lenient = new Renamer(lenientSpace, RenameOptions.defaults(), ExternalDeclarationProvider.none());
        lenient.renameMethod("app/Widget", "size", "()I", "measure");
        RenameReport report = lenient.check();
        Assert.assertFalse(report.hasErrors(), "by default the unknown outside is a warning: " + report);
        Assert.assertFalse(report.problems(RenameProblem.EXTERNAL_UNKNOWN).isEmpty(),
                "the ancestor android/view/View is unknown to none(): " + report);
        // the strict options: the same unknown is an error, the renaming refuses
        ClassSpace strictSpace = space();
        Renamer strict = new Renamer(strictSpace, RenameOptions.defaults().strictExternal(true),
                ExternalDeclarationProvider.none());
        strict.renameMethod("app/Widget", "size", "()I", "measure");
        RenameReport strictReport = strict.check();
        Assert.assertTrue(strictReport.hasErrors(), strictReport.toString());
        Assert.assertFalse(strictReport.problems(RenameProblem.EXTERNAL_UNKNOWN).isEmpty(), strictReport.toString());
    }

    public void theClassOfTheAndroidUserRenamesWithTheCompositeProvider() throws Exception {
        ClassSpace space = space();
        ExternalDeclarationProvider externals =
                new CompositeExternalDeclarationProvider(AndroidFixtures.platformJar());
        Renamer renamer = new Renamer(space, RenameOptions.defaults(), externals);
        renamer.renameClass("app/Widget", "app/Gadget");
        RenameReport report = renamer.check();
        Assert.assertFalse(report.hasErrors(), report.toString());
        Assert.assertTrue(report.problems(RenameProblem.EXTERNAL_UNKNOWN).isEmpty(), report.toString());
        renamer.apply();
        Path output = Files.createTempDirectory("android-renamer").resolve("renamed.jar");
        space.write(output);
        ClassNode gadget = space(output).node("app/Gadget");
        Assert.assertNotNull(gadget, "the class is renamed in the written jar");
        Assert.assertTrue(tokens(gadget).contains("C:android/view/View"),
                "the android superclass stands: " + tokens(gadget));
        Assert.assertTrue(tokens(gadget).contains("F:android/view/View.id:()I"),
                "the call of the android method stands: " + tokens(gadget));
    }

    // ---------------------------------------------------------------- helpers

    private static ClassSpace space() throws IOException {
        return space(AndroidFixtures.widgetJar());
    }

    private static ClassSpace space(Path jar) throws IOException {
        try (LoaderWarnings ignored = LoaderWarnings.silence()) {
            return ClassSpace.load(jar);
        } catch (annotate4j.core.bin.exceptions.FieldReadException e) {
            throw new IOException("a fixture class file cannot be read", e);
        }
    }

    /** The plain names of the methods one class file declares. */
    private static Set<String> methodNames(ClassNode node) {
        ClassFile file = node.files().get(0).classFile();
        List<ConstantPoolItem> pool = file.getConstantPoolList();
        Set<String> names = new LinkedHashSet<>();
        for (Method method : file.getMethodList()) {
            ConstantPoolItem item = pool.get(method.getNameIndex() - 1);
            if (item instanceof Utf8Info text) {
                names.add(text.getBytesStr());
            }
        }
        return names;
    }

    /** The local fingerprint tokens of one class file: the shapes the rename must keep. */
    private static List<String> tokens(ClassNode node) {
        return new Fingerprinter().fingerprint(node.files().get(0).classFile(),
                Set.of("app/Widget", "app/Gadget")).tokens();
    }
}
