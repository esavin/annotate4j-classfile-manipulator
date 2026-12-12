package annotate4j.classfile.manipulator.match;

import annotate4j.classfile.manipulator.link.AndroidFixtures;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.util.Set;

/**
 * The overridable names of the platform (stage 2, task 2.2): the plain names of every
 * method of every class of the platform jar that is neither static nor private — the
 * names no program of the application may rename without breaking an override, an
 * inheritance or an implementation. The static and the private methods are not in the
 * set (nothing overrides them), and neither are the initializers (the {@code D} token
 * keeps them by its own rule). The set is one and the same however often the platform
 * jar is read.
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class PlatformNamesTest {

    public void theOverridableNamesAreTheNonStaticNonPrivateMethods() throws Exception {
        Set<String> names = PlatformNames.of(AndroidFixtures.platformJar());
        Assert.assertTrue(names.contains("id"), "the public instance method of View: " + names);
        Assert.assertTrue(names.contains("onPause"), "the protected method of Activity");
        Assert.assertTrue(names.contains("onId"), "the abstract method of the interface");
        Assert.assertTrue(names.contains("describe"), "the ordinary public method of the MethodHandle of the jar");
        Assert.assertFalse(names.contains("of"), "a static method is not overridable: " + names);
        Assert.assertFalse(names.contains("hide"), "a private method is not overridable");
        Assert.assertFalse(names.contains("<init>"), "no method overrides an initializer");
        Assert.assertFalse(names.contains("<clinit>"), "the static initializer is static");
    }

    public void theNamesOfOnePlatformMakeOneSet() throws Exception {
        Assert.assertEquals(PlatformNames.of(AndroidFixtures.platformJar()),
                PlatformNames.of(AndroidFixtures.platformJar()),
                "two builds of the set from one jar give one set");
    }

    public void theSetServesTheFingerprinter() throws Exception {
        Set<String> names = PlatformNames.of(AndroidFixtures.platformJar());
        Assert.assertFalse(names.isEmpty(), "the jar holds overridable methods");
        Assert.assertTrue(names.stream().noneMatch(n -> n.startsWith("(")), "plain names only: " + names);
    }
}
