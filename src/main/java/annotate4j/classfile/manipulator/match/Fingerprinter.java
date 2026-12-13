package annotate4j.classfile.manipulator.match;

import annotate4j.classfile.structure.ClassFile;
import annotate4j.classfile.structure.Field;
import annotate4j.classfile.structure.Method;
import annotate4j.classfile.structure.attribute.Attribute;
import annotate4j.classfile.structure.attribute.CodeAttribute;
import annotate4j.classfile.structure.attribute.ExceptionsAttribute;
import annotate4j.classfile.structure.constantpool.ClassInfo;
import annotate4j.classfile.structure.constantpool.CommonRefInfo;
import annotate4j.classfile.structure.constantpool.ConstantPoolItem;
import annotate4j.classfile.structure.constantpool.DoubleInfo;
import annotate4j.classfile.structure.constantpool.EightByteNumberInfo;
import annotate4j.classfile.structure.constantpool.FloatInfo;
import annotate4j.classfile.structure.constantpool.IntegerInfo;
import annotate4j.classfile.structure.constantpool.LongInfo;
import annotate4j.classfile.structure.constantpool.NameAndTypeInfo;
import annotate4j.classfile.structure.constantpool.StringInfo;
import annotate4j.classfile.structure.constantpool.Utf8Info;
import annotate4j.classfile.utils.Descriptors;
import annotate4j.classfile.utils.InstructionWalker;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The fingerprinter of one class (stage 2, task 2.1): it reads the structural facts and
 * the local tokens {@code S}, {@code N}, {@code C}, {@code F}, {@code D}, {@code V} of
 * the plan section 4.3 out of a {@code ClassFile} of the model. The package never imports
 * {@code annotate4j.classfile.structure.operation}: the operands of the instructions are
 * read out of the raw {@code code[]} array at the offsets
 * {@code InstructionWalker.walk(byte[])} of the model gives, and the constant pool is
 * read through the model itself.
 *
 * <p>External is a class that is not in the input: the binary names of the input classes
 * are a parameter of every call, and only external classes enter the {@code C} and
 * {@code F} tokens — a token never spells an internal name. The names the platform does
 * not let a program rename are a parameter of the constructor (the set the platform jar
 * gives comes with the task 2.2; it is empty without a platform): a {@code D} token keeps
 * a method name only when the method is {@code <init>}, {@code <clinit>} or a platform
 * one, so the token of every other declared method is the descriptor shape alone.
 *
 * <p>An array the walk cannot decode to its end gives the tokens of the instructions
 * before {@code Walk.getProblemOffset()} and one {@link Fingerprint.IncompleteCode} fact
 * per method — the report says the code was read not in whole instead of silently
 * truncating.
 *
 * @author Eugene Savin
 */
public final class Fingerprinter {

    // the opcodes whose operands carry a token, by the JVM specification, section 6.5;
    // the length of each the length table of the walker holds
    private static final int BIPUSH = 0x10;
    private static final int SIPUSH = 0x11;
    private static final int LDC = 0x12;
    private static final int LDC_W = 0x13;
    private static final int LDC2_W = 0x14;
    private static final int GETSTATIC = 0xB2;
    private static final int PUTSTATIC = 0xB3;
    private static final int GETFIELD = 0xB4;
    private static final int PUTFIELD = 0xB5;
    private static final int INVOKEVIRTUAL = 0xB6;
    private static final int INVOKESPECIAL = 0xB7;
    private static final int INVOKESTATIC = 0xB8;
    private static final int INVOKEINTERFACE = 0xB9;
    private static final int NEW = 0xBB;
    private static final int ANEWARRAY = 0xBD;
    private static final int MULTIANEWARRAY = 0xC5;
    private static final int CHECKCAST = 0xC0;
    private static final int INSTANCEOF = 0xC1;

    // the access flags of the class, by the JVM specification, section 4.1
    private static final int ACC_INTERFACE = 0x0200;
    private static final int ACC_ANNOTATION = 0x2000;
    private static final int ACC_ENUM = 0x4000;

    /** The names of the members a program cannot rename: empty until a platform is given. */
    private final Set<String> platformNames;

    /** A fingerprinter without platform names: no method name but the initializers is kept. */
    public Fingerprinter() {
        this(Set.of());
    }

    /**
     * A fingerprinter over the names the platform holds: the names of the methods no
     * program may rename without breaking an override (the task 2.2 reads them from the
     * platform jar).
     *
     * @param platformNames the plain names of the methods, for example {@code toString}
     */
    public Fingerprinter(Set<String> platformNames) {
        this.platformNames = Set.copyOf(platformNames);
    }

    /**
     * The names the platform holds: the set the resolver of the anchors needs, so the
     * member names of the relational tokens stand or fall the same way on both sides.
     */
    public Set<String> platformNames() {
        return platformNames;
    }

    /**
     * Reads the fingerprint of the class.
     *
     * @param file       the model of the class file
     * @param inputNames the binary names, slash form, of every class of the input; the
     *                   classes outside the set are the external ones
     * @return the immutable fingerprint
     */
    public Fingerprint fingerprint(ClassFile file, Set<String> inputNames) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(inputNames, "inputNames");
        Set<String> input = Set.copyOf(inputNames);
        List<ConstantPoolItem> pool = file.getConstantPoolList();
        List<String> tokens = new ArrayList<>();
        Map<String, java.util.TreeSet<String>> classSources = new java.util.TreeMap<>();
        List<Fingerprint.IncompleteCode> incomplete = new ArrayList<>();
        classToken(pool, file.getSuperClassIndex(), input, "super", tokens, classSources);
        for (short index : file.getInterfaceIndexList()) {              // the interfaces
            classToken(pool, index, input, "interface", tokens, classSources);
        }
        int constructors = 0;
        for (Method method : file.getMethodList()) {
            String name = utf8(pool, method.getNameIndex());
            String descriptor = utf8(pool, method.getDescriptorIndex());
            if ("<init>".equals(name)) {
                constructors++;
            }
            if (name != null && descriptor != null) {
                boolean keepName = name.equals("<init>") || name.equals("<clinit>")
                        || platformNames.contains(name);
                tokens.add(keepName ? "D:" + name + ":" + shape(descriptor) : "D:" + shape(descriptor));
            }
            for (Attribute attribute : method.getAttributeList()) {
                if (attribute instanceof CodeAttribute code) {
                    scanCode(pool, name, descriptor, code.getCode(), input, tokens, classSources, incomplete);
                } else if (attribute instanceof ExceptionsAttribute exceptions) {
                    short[] table = exceptions.getExceptionIndexTable();
                    if (table != null) {
                        for (short index : table) {
                            classToken(pool, index, input, "exceptions", tokens, classSources);
                        }
                    }
                }
            }
        }
        for (Field field : file.getFieldList()) {
            String descriptor = utf8(pool, field.getDescriptorIndex());
            if (descriptor != null) {
                tokens.add("V:" + shape(descriptor));
            }
        }
        Map<String, Set<String>> sources = new java.util.TreeMap<>();
        classSources.forEach((token, kinds) -> sources.put(token, kinds));
        return new Fingerprint(kind(file), superCategory(pool, file, input),
                file.getInterfacesCount(), file.getFieldList().size(), file.getMethodList().size(),
                constructors, sorted(tokens), sources, incomplete);
    }

    // ------------------------------------------------------------- the relational read

    /**
     * Reads the fingerprint and the relational facts of the class in one walk — the
     * shape the base builder of the stage 4 takes: every {@code code[]} array is decoded
     * once and both the token and the relational consumers read each offset. The answer
     * equals the pair the separate {@link #fingerprint(ClassFile, Set)} and
     * {@link #relations(ClassFile, Set)} give; the combined walk exists because the
     * second scan of the base was the larger half of its reading time.
     *
     * @param file       the model of the class file
     * @param inputNames the binary names, slash form, of every class of the input; the
     *                   classes outside the set are the external ones
     * @return the fingerprint and the relational read of the class
     */
    public Read read(ClassFile file, Set<String> inputNames) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(inputNames, "inputNames");
        Set<String> input = Set.copyOf(inputNames);
        List<ConstantPoolItem> pool = file.getConstantPoolList();
        List<String> tokens = new ArrayList<>();
        Map<String, java.util.TreeSet<String>> classSources = new java.util.TreeMap<>();
        List<Fingerprint.IncompleteCode> incomplete = new ArrayList<>();
        List<String> supertypes = new ArrayList<>();
        List<ClassRelations.ClassRef> classRefs = new ArrayList<>();
        List<ClassRelations.MemberRef> memberRefs = new ArrayList<>();
        String superName = className(pool, file.getSuperClassIndex());
        if (superName != null && input.contains(superName)) {
            supertypes.add(superName);
        }
        classToken(pool, file.getSuperClassIndex(), input, "super", tokens, classSources);
        for (short index : file.getInterfaceIndexList()) {              // the interfaces
            String name = className(pool, index);
            if (name != null && input.contains(name)) {
                supertypes.add(name);
            }
            classToken(pool, index, input, "interface", tokens, classSources);
        }
        int constructors = 0;
        for (Method method : file.getMethodList()) {
            String name = utf8(pool, method.getNameIndex());
            String descriptor = utf8(pool, method.getDescriptorIndex());
            if ("<init>".equals(name)) {
                constructors++;
            }
            if (name != null && descriptor != null) {
                boolean keepName = name.equals("<init>") || name.equals("<clinit>")
                        || platformNames.contains(name);
                tokens.add(keepName ? "D:" + name + ":" + shape(descriptor) : "D:" + shape(descriptor));
            }
            for (Attribute attribute : method.getAttributeList()) {
                if (attribute instanceof CodeAttribute code) {
                    scan(pool, name, descriptor, code.getCode(), input, tokens, classSources,
                            incomplete, classRefs, memberRefs);
                } else if (attribute instanceof ExceptionsAttribute exceptions) {
                    short[] table = exceptions.getExceptionIndexTable();
                    if (table != null) {
                        for (short index : table) {
                            classToken(pool, index, input, "exceptions", tokens, classSources);
                        }
                    }
                }
            }
        }
        for (Field field : file.getFieldList()) {
            String descriptor = utf8(pool, field.getDescriptorIndex());
            if (descriptor != null) {
                tokens.add("V:" + shape(descriptor));
            }
        }
        Map<String, Set<String>> sources = new java.util.TreeMap<>();
        classSources.forEach((token, kinds) -> sources.put(token, kinds));
        return new Read(new Fingerprint(kind(file), superCategory(pool, file, input),
                file.getInterfacesCount(), file.getFieldList().size(), file.getMethodList().size(),
                constructors, sorted(tokens), sources, incomplete),
                new ClassRelations(supertypes, classRefs, memberRefs));
    }

    /** The fingerprint and the relational read of one class, taken in one walk. */
    public record Read(Fingerprint fingerprint, ClassRelations relations) {
    }

    /** The relational facts of one {@code code[]} array, in the instruction order. */
    /**
     * Reads the relational facts of the class the tokens never spell: the internal
     * supertypes with their names, the references the creating and casting opcodes make
     * to the classes of the input, and the member references whose owner is a class of
     * the input. The names are the names of the input as the class file spells them, so
     * the read does not survive a renaming and never enters the
     * {@link Fingerprint} — the indexes and the anchor resolver read it beside the
     * fingerprint.
     *
     * @param file       the model of the class file
     * @param inputNames the binary names, slash form, of every class of the input
     * @return the immutable relational read
     */
    public ClassRelations relations(ClassFile file, Set<String> inputNames) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(inputNames, "inputNames");
        Set<String> input = Set.copyOf(inputNames);
        List<ConstantPoolItem> pool = file.getConstantPoolList();
        List<String> supertypes = new ArrayList<>();
        String superName = className(pool, file.getSuperClassIndex());
        if (superName != null && input.contains(superName)) {
            supertypes.add(superName);
        }
        for (short index : file.getInterfaceIndexList()) {
            String name = className(pool, index);
            if (name != null && input.contains(name)) {
                supertypes.add(name);
            }
        }
        List<ClassRelations.ClassRef> classRefs = new ArrayList<>();
        List<ClassRelations.MemberRef> memberRefs = new ArrayList<>();
        for (Method method : file.getMethodList()) {
            for (Attribute attribute : method.getAttributeList()) {
                if (attribute instanceof CodeAttribute code) {
                    scanRelations(pool, code.getCode(), input, classRefs, memberRefs);
                }
            }
        }
        return new ClassRelations(supertypes, classRefs, memberRefs);
    }

    /** The relational facts of one {@code code[]} array, in the instruction order. */
    private static void scanRelations(List<ConstantPoolItem> pool, byte[] code, Set<String> input,
                                      List<ClassRelations.ClassRef> classRefs,
                                      List<ClassRelations.MemberRef> memberRefs) {
        InstructionWalker.Walk walk = InstructionWalker.walk(code);
        for (int offset : walk.getOffsets()) {
            int opcode = code[offset] & 0xFF;
            switch (opcode) {
                case NEW, ANEWARRAY, MULTIANEWARRAY, CHECKCAST, INSTANCEOF -> {
                    String name = className(pool, u2(code, offset + 1));
                    if (name != null && input.contains(name)) {
                        classRefs.add(new ClassRelations.ClassRef(name, kindOf(opcode)));
                    }
                }
                case GETSTATIC, PUTSTATIC, GETFIELD, PUTFIELD, INVOKEVIRTUAL, INVOKESPECIAL,
                     INVOKESTATIC, INVOKEINTERFACE ->
                        memberRef(pool, u2(code, offset + 1), input, memberRefs);
                default -> {
                    // an instruction without a relational fact of its own
                }
            }
        }
    }

    /** The kind of one creating or casting opcode, as the tokens and the reports spell it. */
    private static String kindOf(int opcode) {
        return switch (opcode) {
            case NEW -> "new";
            case ANEWARRAY -> "anewarray";
            case MULTIANEWARRAY -> "multianewarray";
            case CHECKCAST -> "checkcast";
            case INSTANCEOF -> "instanceof";
            default -> throw new IllegalArgumentException("opcode " + opcode + " names no kind");
        };
    }

    /**
     * One member reference with an internal owner: the owner, the name and the
     * descriptor, as the class file spells them.
     */
    private static void memberRef(List<ConstantPoolItem> pool, int index, Set<String> input,
                                  List<ClassRelations.MemberRef> memberRefs) {
        ConstantPoolItem item = item(pool, index);
        if (!(item instanceof CommonRefInfo ref)) {
            return;
        }
        String owner = className(pool, ref.getClassIndex());
        if (owner == null || !input.contains(owner)) {
            return;                           // an external owner stands in the F token
        }
        ConstantPoolItem nameAndType = item(pool, ref.getNameAndTypeIndex());
        if (!(nameAndType instanceof NameAndTypeInfo member)) {
            return;
        }
        String name = utf8(pool, member.getNameIndex());
        String descriptor = utf8(pool, member.getDescriptorIndex());
        if (name != null && descriptor != null) {
            memberRefs.add(new ClassRelations.MemberRef(owner, name, descriptor));
        }
    }

    // ---------------------------------------------------------------- the walk of code[]

    /**
     * The tokens and the relational facts of one {@code code[]} array in one walk: the
     * operands are read at the offsets the walk gives, a walk that stopped adds the fact
     * of the incomplete read, and every creating/casting or member operand feeds both
     * consumers — the external ones the tokens, the internal ones the relations.
     */
    private static void scan(List<ConstantPoolItem> pool, String name, String descriptor,
                             byte[] code, Set<String> input, List<String> tokens,
                             Map<String, java.util.TreeSet<String>> classSources,
                             List<Fingerprint.IncompleteCode> incomplete,
                             List<ClassRelations.ClassRef> classRefs,
                             List<ClassRelations.MemberRef> memberRefs) {
        InstructionWalker.Walk walk = InstructionWalker.walk(code);
        for (int offset : walk.getOffsets()) {
            int opcode = code[offset] & 0xFF;
            switch (opcode) {
                // the small integers push themselves: iconst_m1, iconst_0 to iconst_5,
                // lconst_0 and lconst_1
                case 0x02 -> tokens.add("N:i:-1");
                case 0x03, 0x09 -> tokens.add("N:i:0");
                case 0x04, 0x0A -> tokens.add("N:i:1");
                case 0x05 -> tokens.add("N:i:2");
                case 0x06 -> tokens.add("N:i:3");
                case 0x07 -> tokens.add("N:i:4");
                case 0x08 -> tokens.add("N:i:5");
                case BIPUSH -> tokens.add("N:i:" + code[offset + 1]);
                case SIPUSH -> tokens.add("N:i:" + (short) u2(code, offset + 1));
                case LDC -> constantToken(pool, code[offset + 1] & 0xFF, input, tokens, classSources);
                case LDC_W -> constantToken(pool, u2(code, offset + 1), input, tokens, classSources);
                case LDC2_W -> wideConstantToken(pool, u2(code, offset + 1), tokens);
                case GETSTATIC, PUTSTATIC, GETFIELD, PUTFIELD, INVOKEVIRTUAL, INVOKESPECIAL,
                     INVOKESTATIC, INVOKEINTERFACE -> {
                    int index = u2(code, offset + 1);
                    memberToken(pool, index, input, tokens);
                    memberRef(pool, index, input, memberRefs);
                }
                case NEW, ANEWARRAY, CHECKCAST, INSTANCEOF, MULTIANEWARRAY -> {
                    int index = u2(code, offset + 1);
                    String kind = kindOf(opcode);
                    classToken(pool, index, input, kind, tokens, classSources);
                    String referenced = className(pool, index);
                    if (referenced != null && input.contains(referenced)) {
                        classRefs.add(new ClassRelations.ClassRef(referenced, kind));
                    }
                }
                default -> {
                    // an instruction without a token or a relational fact of its own
                }
            }
        }
        if (!walk.isDecodable()) {
            String member = (name == null ? "?" : name) + ":" + (descriptor == null ? "?" : descriptor);
            incomplete.add(new Fingerprint.IncompleteCode(member,
                    walk.getProblemOffset(), walk.getProblem()));
        }
    }

    /**
     * The tokens of one {@code code[]} array: the operands are read at the offsets the
     * walk gives, and a walk that stopped adds the fact of the incomplete read.
     */
    private static void scanCode(List<ConstantPoolItem> pool, String name, String descriptor,
                                 byte[] code, Set<String> input, List<String> tokens,
                                 Map<String, java.util.TreeSet<String>> classSources,
                                 List<Fingerprint.IncompleteCode> incomplete) {
        InstructionWalker.Walk walk = InstructionWalker.walk(code);
        for (int offset : walk.getOffsets()) {
            int opcode = code[offset] & 0xFF;
            switch (opcode) {
                // the small integers push themselves: iconst_m1, iconst_0 to iconst_5,
                // lconst_0 and lconst_1
                case 0x02 -> tokens.add("N:i:-1");
                case 0x03, 0x09 -> tokens.add("N:i:0");
                case 0x04, 0x0A -> tokens.add("N:i:1");
                case 0x05 -> tokens.add("N:i:2");
                case 0x06 -> tokens.add("N:i:3");
                case 0x07 -> tokens.add("N:i:4");
                case 0x08 -> tokens.add("N:i:5");
                case BIPUSH -> tokens.add("N:i:" + code[offset + 1]);
                case SIPUSH -> tokens.add("N:i:" + (short) u2(code, offset + 1));
                case LDC -> constantToken(pool, code[offset + 1] & 0xFF, input, tokens, classSources);
                case LDC_W -> constantToken(pool, u2(code, offset + 1), input, tokens, classSources);
                case LDC2_W -> wideConstantToken(pool, u2(code, offset + 1), tokens);
                case GETSTATIC, PUTSTATIC, GETFIELD, PUTFIELD, INVOKEVIRTUAL, INVOKESPECIAL,
                     INVOKESTATIC, INVOKEINTERFACE -> memberToken(pool, u2(code, offset + 1), input, tokens);
                case NEW, ANEWARRAY, CHECKCAST, INSTANCEOF, MULTIANEWARRAY ->
                        classToken(pool, u2(code, offset + 1), input, kindOf(opcode), tokens, classSources);
                default -> {
                    // an instruction without a token of its own
                }
            }
        }
        if (!walk.isDecodable()) {
            String member = (name == null ? "?" : name) + ":" + (descriptor == null ? "?" : descriptor);
            incomplete.add(new Fingerprint.IncompleteCode(member,
                    walk.getProblemOffset(), walk.getProblem()));
        }
    }

    /** The token of one {@code ldc}, {@code ldc_w} or {@code ldc2_w} constant. */
    private static void constantToken(List<ConstantPoolItem> pool, int index, Set<String> input,
                                      List<String> tokens,
                                      Map<String, java.util.TreeSet<String>> classSources) {
        ConstantPoolItem item = item(pool, index);
        if (item instanceof StringInfo string) {
            String text = utf8(pool, string.getStringIndex());
            if (text != null) {
                tokens.add("S:" + text);
            }
        } else if (item instanceof IntegerInfo number) {
            tokens.add("N:i:" + number.getBytes());
        } else if (item instanceof FloatInfo number) {
            tokens.add("N:f:" + number.getBytes());      // a fractional number by its bits
        } else if (item instanceof ClassInfo) {
            classToken(pool, index, input, "ldc", tokens, classSources);
        }
        // a method type, a method handle or a dynamic constant carries no token: the plan
        // keeps invokedynamic out of the first version
    }

    /** The token of one {@code ldc2_w}: a long by its value, a double by its bits. */
    private static void wideConstantToken(List<ConstantPoolItem> pool, int index, List<String> tokens) {
        ConstantPoolItem item = item(pool, index);
        if (item instanceof EightByteNumberInfo number) {
            long bits = ((long) number.getHighBytes() << 32) | (number.getLowBytes() & 0xFFFFFFFFL);
            tokens.add(item instanceof LongInfo ? "N:i:" + bits : "N:d:" + bits);
        }
    }

    /**
     * The {@code F} token of one field or method reference: the owner, the name and the
     * descriptor whole, for an external owner only.
     */
    private static void memberToken(List<ConstantPoolItem> pool, int index, Set<String> input,
                                    List<String> tokens) {
        ConstantPoolItem item = item(pool, index);
        if (!(item instanceof CommonRefInfo ref)) {
            return;
        }
        String owner = className(pool, ref.getClassIndex());
        if (owner == null || input.contains(owner)) {
            return;                       // an internal owner gives no token
        }
        ConstantPoolItem nameAndType = item(pool, ref.getNameAndTypeIndex());
        if (!(nameAndType instanceof NameAndTypeInfo member)) {
            return;
        }
        String name = utf8(pool, member.getNameIndex());
        String descriptor = utf8(pool, member.getDescriptorIndex());
        if (name == null || descriptor == null) {
            return;
        }
        tokens.add("F:" + owner + "." + name + ":" + descriptor);
    }

    /**
     * The {@code C} token of one class reference, for an external class only; the kind
     * of the source stands in the sources of the fingerprint.
     */
    private static void classToken(List<ConstantPoolItem> pool, int index, Set<String> input,
                                   String kind, List<String> tokens,
                                   Map<String, java.util.TreeSet<String>> classSources) {
        String name = className(pool, index);
        if (name != null && !input.contains(name)) {
            tokens.add("C:" + name);
            classSources.computeIfAbsent("C:" + name, key -> new java.util.TreeSet<>()).add(kind);
        }
    }

    // ---------------------------------------------------------------- the facts

    private static Fingerprint.Kind kind(ClassFile file) {
        int flags = file.getAccessFlag() & 0xFFFF;
        if ((flags & ACC_ANNOTATION) != 0) {
            return Fingerprint.Kind.ANNOTATION;
        }
        if ((flags & ACC_INTERFACE) != 0) {
            return Fingerprint.Kind.INTERFACE;
        }
        if ((flags & ACC_ENUM) != 0) {
            return Fingerprint.Kind.ENUM;
        }
        return Fingerprint.Kind.CLASS;
    }

    private static Fingerprint.SuperCategory superCategory(List<ConstantPoolItem> pool,
                                                           ClassFile file, Set<String> input) {
        String name = className(pool, file.getSuperClassIndex());
        if (name == null) {
            return Fingerprint.SuperCategory.NONE;   // super_class is zero or reads nowhere
        }
        if (name.equals("java/lang/Object")) {
            return Fingerprint.SuperCategory.OBJECT;
        }
        return input.contains(name) ? Fingerprint.SuperCategory.INTERNAL
                : Fingerprint.SuperCategory.EXTERNAL;
    }

    // ---------------------------------------------------------------- the reads of the pool

    /** The constant pool entry the index names, or {@code null} when the index leads nowhere. */
    private static ConstantPoolItem item(List<ConstantPoolItem> pool, int index) {
        if (index < 1 || index > pool.size()) {
            return null;
        }
        return pool.get(index - 1);
    }

    /** The text of the {@code CONSTANT_Utf8_info} entry the index names, or {@code null}. */
    private static String utf8(List<ConstantPoolItem> pool, int index) {
        ConstantPoolItem item = item(pool, index);
        return item instanceof Utf8Info text ? text.getBytesStr() : null;
    }

    /** The binary name, slash form, the class entry the index names spell, or {@code null}. */
    private static String className(List<ConstantPoolItem> pool, int index) {
        ConstantPoolItem item = item(pool, index);
        if (!(item instanceof ClassInfo classInfo)) {
            return null;
        }
        return utf8(pool, classInfo.getNameIndex());
    }

    // ---------------------------------------------------------------- the operands

    /** The two bytes at the offset as the unsigned value the JVM specification calls for. */
    private static int u2(byte[] code, int offset) {
        return ((code[offset] & 0xFF) << 8) | (code[offset + 1] & 0xFF);
    }

    /**
     * The shape of the descriptor: {@code L*;} for every class type, as the plan section
     * 4.3 spells it; a text the grammar of the descriptor does not read is kept as it is.
     */
    static String shape(String descriptor) {
        return Descriptors.rewrite(descriptor, name -> "*").orElse(descriptor);
    }

    private static List<String> sorted(List<String> tokens) {
        List<String> out = new ArrayList<>(tokens);
        out.sort(null);
        return out;
    }
}
