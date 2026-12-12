package annotate4j.classfile.manipulator.link;

import annotate4j.classfile.ClassFileFixtures;
import annotate4j.classfile.JarFixtures;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * The synthetic platform of the match tests (stage 2, task 2.2): a small stand-in of
 * {@code android.jar} — a few android classes with every shape the projection and the
 * names set need (an instance method, a static one, a private one, a protected one, an
 * interface with an abstract method, a constructor, a private field, and a
 * {@code java/lang/invoke/MethodHandle} with signature-polymorphic methods) — compiled
 * by the {@code ClassFileFixtures} of the model testkit and jarred through
 * {@code JarFixtures}. The tests of the task never touch a real SDK: everything the
 * checks need stands in this jar, and the classes of the JDK behind the composite come
 * from the platform of the running machine.
 *
 * @author Eugene Savin
 */
public final class AndroidFixtures {

    /** The sources of the synthetic platform jar. */
    private static final Map<String, String> ANDROID = Map.of(
            "android/view/View.java", """
                    package android.view;

                    public class View {
                        private int id = 7;
                        private void hide() {
                        }
                        public View() {
                        }
                        public int id() {
                            return id;
                        }
                        public static int of(Object nothing) {
                            return 0;
                        }
                    }
                    """,
            "android/view/ViewGroup.java", """
                    package android.view;

                    public class ViewGroup extends View {
                        public ViewGroup() {
                        }
                    }
                    """,
            "android/view/OnIdListener.java", """
                    package android.view;

                    public interface OnIdListener {
                        void onId(int id);
                    }
                    """,
            "android/app/Activity.java", """
                    package android.app;

                    public class Activity {
                        protected void onPause() {
                        }
                    }
                    """,
            "java/lang/invoke/MethodHandle.java", """
                    package java.lang.invoke;

                    public class MethodHandle {
                        public MethodHandle() {
                        }
                        public final native Object invokeExact(Object... arguments);
                        public final native Object invoke(Object... arguments);
                        public String describe() {
                            return "mh";
                        }
                    }
                    """);

    /** The application class the rename tests use: it extends the android View and calls it. */
    private static final String WIDGET = """
            package app;

            import android.view.View;

            public class Widget extends View {
                private final View other = new View();
                public Widget() {
                }
                public int badge() {
                    return other.id() + 1;
                }
                public int size() {
                    return 2;
                }
            }
            """;

    private static final Path PLATFORM = build(AndroidFixtures::buildPlatform);
    private static final Path WIDGET_JAR = build(AndroidFixtures::buildWidget);

    private AndroidFixtures() {
    }

    /** The synthetic platform jar: the android classes and the MethodHandle of the jar. */
    public static Path platformJar() {
        return PLATFORM;
    }

    /** The application jar: one class that extends the android View of the platform jar. */
    public static Path widgetJar() {
        return WIDGET_JAR;
    }

    /** The classes of the platform, compiled — for the tests that jar them themselves. */
    public static Path platformClasses() throws IOException {
        return ClassFileFixtures.compileDirectory(ANDROID, "--release", "8");
    }

    /** Builds once, at the first touch, and keeps the result for the whole run. */
    private static Path build(Fixture fixture) {
        try {
            return fixture.build();
        } catch (IOException e) {
            throw new IllegalStateException("the synthetic platform fixture cannot be built", e);
        }
    }

    @FunctionalInterface
    private interface Fixture {
        Path build() throws IOException;
    }

    /** The platform jar: the compiled android classes under their binary names. */
    private static Path buildPlatform() throws IOException {
        return jar(JarFixtures.classFiles(platformClasses()), "android-platform");
    }

    /** The application jar: the widget compiled against the classes of the platform. */
    private static Path buildWidget() throws IOException {
        Path classes = ClassFileFixtures.compileDirectory(Map.of("app/Widget.java", WIDGET),
                "--release", "8", "--class-path", platformClasses().toString());
        return jar(JarFixtures.classFiles(classes), "android-widget");
    }

    private static Path jar(java.util.List<JarFixtures.Entry> entries, String name) throws IOException {
        return JarFixtures.jar().addAll(entries)
                .write(Files.createTempDirectory("android-fixtures").resolve(name + ".jar"));
    }
}
