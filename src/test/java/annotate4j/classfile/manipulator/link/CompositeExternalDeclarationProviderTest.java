package annotate4j.classfile.manipulator.link;

import annotate4j.classfile.JarFixtures;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * The composite provider of the known-class match over the platform jar (stage 2, task
 * 2.2): with {@code android.jar} given the android classes are known — projected whole
 * out of their class files, with the flags, the supertypes, the members and the
 * signature-polymorphic methods marked — and the classes of the JDK stay known behind
 * the jar, through the platform of the running machine, because android.jar does not
 * replace the platform of the machine. One cache serves both sources: every answer —
 * a projection or an empty one — is kept, and two queries of one name give one answer.
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class CompositeExternalDeclarationProviderTest {

    public void theClassesOfTheJdkStayKnownThroughTheFallback() {
        CompositeExternalDeclarationProvider provider = provider();
        ExternalClass list = provider.externalClass("java/util/List").orElseThrow();
        Assert.assertTrue(list.interfaceType(), "an interface of the JDK, read by the machine behind the jar");
        Assert.assertTrue(list.declares("size", "()I"));
        Assert.assertTrue(provider.externalClass("java/lang/Object").isPresent());
        Assert.assertTrue(provider.externalClass("java/util/ArrayList").orElseThrow().declares("<init>", "()V"));
    }

    public void theAndroidClassesAreKnownOnlyWithThePlatformJar() {
        Assert.assertTrue(provider().externalClass("android/view/View").isPresent(),
                "the platform jar makes the android class known");
        Assert.assertTrue(ExternalDeclarationProvider.platform().externalClass("android/view/View").isEmpty(),
                "the platform of the machine does not know the android classes");
        Assert.assertTrue(ExternalDeclarationProvider.none().externalClass("android/view/View").isEmpty());
        Assert.assertTrue(new PlatformJarExternalDeclarationProvider(AndroidFixtures.platformJar())
                        .externalClass("java/util/List").isEmpty(),
                "the jar alone does not know the classes of the JDK");
    }

    public void theProjectionOfTheJarCarriesTheWholeMakeup() {
        PlatformJarExternalDeclarationProvider jar =
                new PlatformJarExternalDeclarationProvider(AndroidFixtures.platformJar());
        ExternalClass view = jar.externalClass("android/view/View").orElseThrow();
        Assert.assertFalse(view.interfaceType());
        Assert.assertEquals(view.superclass(), "java/lang/Object", "the superclass of the class file");
        Assert.assertTrue(view.has(AccessFlags.PUBLIC), "public class: " + view.accessFlags());
        Assert.assertTrue(view.declares("id", "()I"), "the overridable method");
        Assert.assertTrue(view.member("id", "()I").orElseThrow().has(AccessFlags.PUBLIC));
        Assert.assertTrue(view.declares("<init>", "()V"), "the constructor is a member named <init>");
        Assert.assertTrue(view.member("id", "I").orElseThrow().has(AccessFlags.PRIVATE), "the private field");
        ExternalClass group = jar.externalClass("android/view/ViewGroup").orElseThrow();
        Assert.assertEquals(group.superclass(), "android/view/View", "the superclass the class file spells");
        ExternalClass listener = jar.externalClass("android/view/OnIdListener").orElseThrow();
        Assert.assertTrue(listener.interfaceType());
        Assert.assertNull(listener.superclass(), "an interface has no superclass here, as the platform spells it");
        Assert.assertTrue(listener.declares("onId", "(I)V"), "the abstract method of the interface");
        Assert.assertTrue(listener.member("onId", "(I)V").orElseThrow()
                .has(AccessFlags.PUBLIC | AccessFlags.ABSTRACT), "the flags of the class file");
        ExternalClass activity = jar.externalClass("android/app/Activity").orElseThrow();
        Assert.assertTrue(activity.member("onPause", "()V").orElseThrow().has(AccessFlags.PROTECTED));
    }

    public void theSignaturePolymorphicMethodsOfTheJarAreMarked() {
        ExternalClass handle = provider().externalClass("java/lang/invoke/MethodHandle").orElseThrow();
        ExternalMember invokeExact = handle.polymorphic("invokeExact").orElseThrow();
        Assert.assertTrue(invokeExact.signaturePolymorphic());
        Assert.assertEquals(invokeExact.descriptor(), "([Ljava/lang/Object;)Ljava/lang/Object;");
        Assert.assertTrue(invokeExact.has(AccessFlags.PUBLIC | AccessFlags.FINAL | AccessFlags.NATIVE
                | AccessFlags.VARARGS), "the flags of the class file: " + invokeExact.accessFlags());
        Assert.assertTrue(handle.polymorphic("invoke").isPresent());
        Assert.assertTrue(handle.member("describe", "()Ljava/lang/String;").isPresent(),
                "the ordinary method of the same class is a member");
        Assert.assertTrue(handle.polymorphic("describe").isEmpty(), "the ordinary method is not polymorphic");
        Assert.assertTrue(provider().externalClass("android/view/View").orElseThrow().polymorphic("id").isEmpty(),
                "no class but the two of the invoke package marks its methods");
    }

    public void theAnswersAreDeterministic() {
        CompositeExternalDeclarationProvider provider = provider();
        Optional<ExternalClass> first = provider.externalClass("android/view/View");
        Assert.assertSame(provider.externalClass("android/view/View").orElseThrow(), first.orElseThrow(),
                "the cache answers the same projection twice");
        Assert.assertEquals(new PlatformJarExternalDeclarationProvider(AndroidFixtures.platformJar())
                        .externalClass("android/view/View"), first,
                "the projection does not depend on the provider or on the query order");
        Assert.assertTrue(provider.externalClass("no/such/Class").isEmpty());
        Assert.assertTrue(provider.externalClass("no/such/Class").isEmpty(), "the unknown answer is kept");
        Assert.assertSame(provider.externalClass("[I").orElseThrow(), provider.externalClass("[I").orElseThrow(),
                "the answer of the fallback is kept too");
    }

    public void theFallbackServesTheArrayTypes() {
        CompositeExternalDeclarationProvider provider = provider();
        ExternalClass array = provider.externalClass("[I").orElseThrow();
        Assert.assertTrue(array.array(), "no jar holds an array type: the machine answers");
        Assert.assertEquals(array.superclass(), "java/lang/Object");
        Assert.assertEquals(array.interfaces(), java.util.List.of("java/lang/Cloneable", "java/io/Serializable"));
        Assert.assertTrue(provider.externalClass("[Landroid/view/View;").orElseThrow().array());
    }

    public void aJarThatHoldsNoClassesIsAPlatformWithoutClasses() throws Exception {
        Path empty = JarFixtures.jar().add(JarFixtures.file("README", new byte[] {1}))
                .write(Files.createTempDirectory("android-fixtures").resolve("empty.jar"));
        CompositeExternalDeclarationProvider provider = new CompositeExternalDeclarationProvider(empty);
        Assert.assertTrue(provider.externalClass("android/view/View").isEmpty(),
                "the jar knows nothing, and nothing is invented");
        Assert.assertTrue(provider.externalClass("java/util/List").isPresent(),
                "the platform of the machine behind it goes on");
    }

    // ---------------------------------------------------------------- helpers

    private static CompositeExternalDeclarationProvider provider() {
        return new CompositeExternalDeclarationProvider(AndroidFixtures.platformJar());
    }
}
