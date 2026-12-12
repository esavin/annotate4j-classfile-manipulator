package annotate4j.classfile.manipulator.link;

import annotate4j.classfile.manipulator.space.ClassNode;
import annotate4j.classfile.manipulator.space.ClassSpace;
import annotate4j.classfile.structure.ClassFile;
import annotate4j.classfile.structure.Field;
import annotate4j.classfile.structure.Method;
import annotate4j.classfile.structure.constantpool.ConstantPoolItem;
import annotate4j.classfile.structure.constantpool.Utf8Info;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * The provider of the external declarations over one platform jar — {@code android.jar}
 * (stage 2, task 2.2): the classes the jar holds are read with the class space of the
 * project, once, and projected into the model of an external class — the flags of the
 * class file, the superclass and the interfaces, and every declared field, method and
 * constructor, the signature-polymorphic methods of {@code MethodHandle} and
 * {@code VarHandle} marked. The class file speaks for itself: no class of the jar is
 * loaded into the running virtual machine. A class the jar does not hold is unknown; a
 * jar never holds an array type, so array descriptors are unknown here — the composite
 * serves them from the platform of the machine behind it. A jar that cannot be read is
 * a platform without classes, and the provider throws nothing. Every answer is kept: a
 * class is projected once.
 *
 * @author Eugene Savin
 */
public final class PlatformJarExternalDeclarationProvider implements ExternalDeclarationProvider {

    private final Path jar;
    private final ConcurrentMap<String, Optional<ExternalClass>> cache = new ConcurrentHashMap<String, Optional<ExternalClass>>();
    private volatile ClassSpace space;

    /**
     * The provider over the given platform jar.
     *
     * @param jar the platform jar, for example {@code android.jar}
     */
    public PlatformJarExternalDeclarationProvider(Path jar) {
        this.jar = Objects.requireNonNull(jar, "jar");
    }

    @Override
    public Optional<ExternalClass> externalClass(String binaryName) {
        if (binaryName.startsWith("[")) {
            return Optional.empty();          // an array type is no entry of a jar
        }
        return cache.computeIfAbsent(binaryName, this::read);
    }

    /**
     * Reads a class or interface once: the entry of the name in the space of the jar,
     * projected into the model of an external class. A name the jar does not hold, a
     * module descriptor, or one that projects nowhere is unknown.
     */
    private Optional<ExternalClass> read(String binaryName) {
        ClassNode node = space().node(binaryName);
        if (node == null || node.isModule()) {
            return Optional.empty();
        }
        // a class file whose this_class leads nowhere has no name, and is unknown;
        // a null projection is an empty answer
        return node.base().map(entry -> {
            ClassFile file = entry.classFile();
            String name = className(file.getConstantPoolList(), file.getThisClassIndex());
            return name == null ? null : project(file, name);
        });
    }

    /** The space of the jar, read once; a jar that cannot be read is a platform without classes. */
    private ClassSpace space() {
        ClassSpace loaded = space;
        if (loaded == null) {
            synchronized (this) {
                loaded = space;
                if (loaded == null) {
                    try {
                        loaded = ClassSpace.load(jar);
                    } catch (Exception e) {
                        loaded = new ClassSpace();   // every query answers empty; the composite falls back
                    }
                    space = loaded;
                }
            }
        }
        return loaded;
    }

    /**
     * The class or interface as the model of an external class, read straight out of the
     * class file: the {@code access_flags}, the superclass — none for an interface, as
     * the platform of the machine spells it —, the direct interfaces, and every member
     * declared. A method of {@code java/lang/invoke/MethodHandle} or
     * {@code java/lang/invoke/VarHandle} with one parameter of {@code Object[]},
     * {@code ACC_NATIVE} and {@code ACC_VARARGS} is signature polymorphic (the JVM
     * specification, section 2.9.3).
     */
    private static ExternalClass project(ClassFile file, String name) {
        List<ConstantPoolItem> pool = file.getConstantPoolList();
        int flags = file.getAccessFlag() & 0xFFFF;
        boolean interfaceType = (flags & AccessFlags.INTERFACE) != 0;
        ExternalClass.Builder builder = ExternalClass.builder(name).flags(flags);
        if (interfaceType) {
            builder.interfaceType();
        } else {
            String superclass = className(pool, file.getSuperClassIndex());
            if (superclass != null) {
                builder.superclass(superclass);
            }
        }
        for (short index : file.getInterfaceIndexList()) {
            String implemented = className(pool, index);
            if (implemented != null) {
                builder.interfaces(implemented);
            }
        }
        for (Field field : file.getFieldList()) {
            String member = utf8(pool, field.getNameIndex());
            String descriptor = utf8(pool, field.getDescriptorIndex());
            if (member != null && descriptor != null) {
                builder.field(member, descriptor, field.getAccessFlags() & 0xFFFF);
            }
        }
        boolean polymorphicOwner = name.equals("java/lang/invoke/MethodHandle")
                || name.equals("java/lang/invoke/VarHandle");
        for (Method method : file.getMethodList()) {
            String member = utf8(pool, method.getNameIndex());
            String descriptor = utf8(pool, method.getDescriptorIndex());
            if (member == null || descriptor == null) {
                continue;
            }
            int memberFlags = method.getAccessFlags() & 0xFFFF;
            if (polymorphicOwner && descriptor.startsWith("([Ljava/lang/Object;)")
                    && (memberFlags & AccessFlags.NATIVE) != 0
                    && (memberFlags & AccessFlags.VARARGS) != 0) {
                builder.polymorphic(member, descriptor, memberFlags);
            } else {
                builder.method(member, descriptor, memberFlags);
            }
        }
        return builder.build();
    }

    /** The text of the {@code CONSTANT_Utf8_info} entry the index names, or {@code null}. */
    private static String utf8(List<ConstantPoolItem> pool, int index) {
        if (index < 1 || index > pool.size()) {
            return null;
        }
        ConstantPoolItem item = pool.get(index - 1);
        return item instanceof Utf8Info text ? text.getBytesStr() : null;
    }

    /** The binary name the {@code CONSTANT_Class_info} entry the index names spells, or {@code null}. */
    private static String className(List<ConstantPoolItem> pool, int index) {
        if (index < 1 || index > pool.size()) {
            return null;
        }
        ConstantPoolItem item = pool.get(index - 1);
        return item instanceof annotate4j.classfile.structure.constantpool.ClassInfo classInfo
                ? utf8(pool, classInfo.getNameIndex()) : null;
    }
}
