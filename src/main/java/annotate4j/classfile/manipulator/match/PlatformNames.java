package annotate4j.classfile.manipulator.match;

import annotate4j.classfile.manipulator.link.AccessFlags;
import annotate4j.classfile.manipulator.space.ClassFileEntry;
import annotate4j.classfile.manipulator.space.ClassNode;
import annotate4j.classfile.manipulator.space.ClassSpace;
import annotate4j.classfile.structure.ClassFile;
import annotate4j.classfile.structure.Method;
import annotate4j.classfile.structure.constantpool.ConstantPoolItem;
import annotate4j.classfile.structure.constantpool.Utf8Info;
import annotate4j.core.bin.exceptions.FieldReadException;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * The names of the platform no program may rename (stage 2, task 2.2): the plain names of
 * every method of every class of the platform jar that is neither static nor private — a
 * method a class of the application may override, inherit or implement, so the renaming
 * of it in the application would break the override. The static and the private methods
 * are not in the set: nothing overrides them, and neither are the initializers, which the
 * {@code D} token keeps by its own rule. The set parameterizes {@link Fingerprinter} —
 * empty without a platform.
 *
 * @author Eugene Savin
 */
public final class PlatformNames {

    private PlatformNames() {
    }

    /**
     * Reads the overridable names out of the platform jar: every class file of the jar
     * is read once, in the order the jar holds it, and the name of every
     * {@code method_info} that is neither static nor private is kept.
     *
     * @param platformJar the jar of the platform, for example {@code android.jar}
     * @return the plain names of the methods, sorted
     * @throws IOException when the jar cannot be read
     */
    public static Set<String> of(Path platformJar) throws IOException {
        ClassSpace space;
        try {
            space = ClassSpace.load(platformJar);
        } catch (FieldReadException | annotate4j.classfile.manipulator.space.ClassSpaceException e) {
            throw new IOException("the platform jar cannot be read: " + e.getMessage(), e);
        }
        Set<String> names = new TreeSet<String>();
        for (ClassNode node : space.classes()) {
            if (node.isModule()) {
                continue;
            }
            ClassFileEntry entry = node.base().orElse(null);
            if (entry == null) {
                continue;
            }
            ClassFile file = entry.classFile();
            List<ConstantPoolItem> pool = file.getConstantPoolList();
            for (Method method : file.getMethodList()) {
                int flags = method.getAccessFlags() & 0xFFFF;
                if ((flags & (AccessFlags.STATIC | AccessFlags.PRIVATE)) != 0) {
                    continue;
                }
                String name = utf8(pool, method.getNameIndex());
                if (name != null && !name.equals("<init>") && !name.equals("<clinit>")) {
                    names.add(name);
                }
            }
        }
        return names;
    }

    /** The text of the {@code CONSTANT_Utf8_info} entry the index names, or {@code null}. */
    private static String utf8(List<ConstantPoolItem> pool, int index) {
        if (index < 1 || index > pool.size()) {
            return null;
        }
        ConstantPoolItem item = pool.get(index - 1);
        return item instanceof Utf8Info text ? text.getBytesStr() : null;
    }
}
