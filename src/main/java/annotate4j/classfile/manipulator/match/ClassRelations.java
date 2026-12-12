package annotate4j.classfile.manipulator.match;

import java.util.List;

/**
 * The relational read of one class (stage 2, task 2.3): the references the local tokens
 * of the {@link Fingerprint} never spell, because a token names no class of the input.
 * Where the fingerprint holds the internal superclass only as a category, this read holds
 * its name; where the fingerprint drops the reference to a member of an internal owner,
 * this read keeps the owner, the name and the descriptor.
 *
 * <p>The names here are the names of the input as the class file spells them, so this
 * object does <b>not</b> survive a renaming and is never part of a fingerprint — the
 * renaming invariant of the plan (a renaming of the input changes no local fingerprint)
 * holds only while the internal names stay out of it. The indexes and the anchor
 * resolver read this object beside the fingerprint.
 *
 * @author Eugene Savin
 */
public final class ClassRelations {

    /** One member reference whose owner is a class of the input. Immutable. */
    public record MemberRef(String owner, String name, String descriptor) {
    }

    /** One class reference of the five creating and casting opcodes. Immutable. */
    public record ClassRef(String name, String kind) {
    }

    private final List<String> internalSupertypes;
    private final List<ClassRef> classRefs;
    private final List<MemberRef> memberRefs;

    ClassRelations(List<String> internalSupertypes, List<ClassRef> classRefs,
                   List<MemberRef> memberRefs) {
        this.internalSupertypes = List.copyOf(internalSupertypes);
        this.classRefs = List.copyOf(classRefs);
        this.memberRefs = List.copyOf(memberRefs);
    }

    /**
     * The superclasses and the interfaces the input holds, the superclass first and then
     * the interfaces in their order; {@code java/lang/Object} and every class outside the
     * input stand in no list.
     */
    public List<String> internalSupertypes() {
        return internalSupertypes;
    }

    /**
     * The references the creating and casting opcodes make to the classes of the input,
     * in the instruction order: {@code new}, {@code anewarray} and
     * {@code multianewarray} with the array class the operand names,
     * {@code checkcast} and {@code instanceof}.
     */
    public List<ClassRef> classRefs() {
        return classRefs;
    }

    /**
     * The member references whose owner is a class of the input, in the instruction
     * order: {@code getstatic}, {@code putstatic}, {@code getfield}, {@code putfield},
     * {@code invokevirtual}, {@code invokespecial}, {@code invokestatic} and
     * {@code invokeinterface}.
     */
    public List<MemberRef> memberRefs() {
        return memberRefs;
    }

    @Override
    public String toString() {
        return "supertypes=" + internalSupertypes + " classRefs=" + classRefs
                + " memberRefs=" + memberRefs;
    }
}
