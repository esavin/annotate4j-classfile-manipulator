package annotate4j.classfile.manipulator.match;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The immutable fingerprint of one class (stage 2, task 2.1): the structural facts — the
 * kind, the category of the superclass, the number of interfaces and the counters of the
 * members — and the local tokens {@code S}, {@code N}, {@code C}, {@code F}, {@code D},
 * {@code V} of the plan section 4.3, each a string with a type prefix.
 *
 * <p>A token never spells an internal name, so the fingerprint survives a renaming of the
 * class and of every internal class it names: string constants are kept as they are
 * ({@code S:label-42}), an integer constant by its value and a fractional one by its bits
 * ({@code N:i:100000}, {@code N:f:1069547520}), an external class by its binary name
 * ({@code C:java/util/ArrayList}), an external member by owner, name and the whole
 * descriptor ({@code F:java/lang/Math.abs:(I)I}), a declared method by the shape of its
 * descriptor with only the names no program may change ({@code D:<init>:(I)V}), a declared
 * field by the shape of its descriptor ({@code V:[I}) — the shape puts {@code L*;} for
 * every class type. The counters are the compatibility filter of the plan section 4.5 —
 * a veto, never a proof (the plan section 3.3).
 *
 * <p>A {@code code[]} array that {@code InstructionWalker.walk(byte[])} of the model
 * cannot decode to its end gives the tokens of the instructions before
 * {@code getProblemOffset()} and one {@link IncompleteCode} fact per method: the read was
 * cut short, and the report says so instead of silently truncating.
 *
 * @author Eugene Savin
 */
public final class Fingerprint {

    /** The kind of the class: the {@code ACC_INTERFACE}, {@code ACC_ANNOTATION} and {@code ACC_ENUM} flags, in this order. */
    public enum Kind {
        /** An ordinary class, not an interface, an annotation or an enum. */
        CLASS,
        /** An interface without the {@code ACC_ANNOTATION} flag. */
        INTERFACE,
        /** An annotation type: the {@code ACC_ANNOTATION} flag. */
        ANNOTATION,
        /** An enum: the {@code ACC_ENUM} flag. */
        ENUM
    }

    /** The category of the superclass: the name itself is an internal or an external name, and is not kept. */
    public enum SuperCategory {
        /** No superclass at all: {@code super_class} is zero, as in {@code java/lang/Object} itself. */
        NONE,
        /** The superclass is {@code java/lang/Object}. */
        OBJECT,
        /** The superclass is one of the classes of the input. */
        INTERNAL,
        /** The superclass is a class the input does not hold. */
        EXTERNAL
    }

    /** One fact of a {@code code[]} array the walk stopped inside of. Immutable. */
    public static final class IncompleteCode {

        private final String member;
        private final int offset;
        private final String problem;

        IncompleteCode(String member, int offset, String problem) {
            this.member = member;
            this.offset = offset;
            this.problem = problem;
        }

        /** The method the code belongs to, spelled {@code name:descriptor} as the class spells it. */
        public String member() {
            return member;
        }

        /** The offset in {@code code[]} of the instruction that stopped the walk. */
        public int offset() {
            return offset;
        }

        /** Why the walk stopped: the text {@code InstructionWalker.Walk.getProblem()} gives. */
        public String problem() {
            return problem;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof IncompleteCode fact
                    && offset == fact.offset
                    && Objects.equals(member, fact.member)
                    && Objects.equals(problem, fact.problem);
        }

        @Override
        public int hashCode() {
            return Objects.hash(member, offset, problem);
        }

        @Override
        public String toString() {
            return member + " undecodable at " + offset + ": " + problem;
        }
    }

    private final Kind kind;
    private final SuperCategory superCategory;
    private final int interfaceCount;
    private final int fieldCount;
    private final int methodCount;
    private final int constructorCount;
    private final List<String> tokens;
    private final Map<String, Set<String>> classSources;
    private final List<IncompleteCode> incompleteCode;

    Fingerprint(Kind kind, SuperCategory superCategory, int interfaceCount, int fieldCount,
                int methodCount, int constructorCount, List<String> tokens,
                Map<String, Set<String>> classSources, List<IncompleteCode> incompleteCode) {
        this.kind = kind;
        this.superCategory = superCategory;
        this.interfaceCount = interfaceCount;
        this.fieldCount = fieldCount;
        this.methodCount = methodCount;
        this.constructorCount = constructorCount;
        this.tokens = List.copyOf(tokens);
        Map<String, Set<String>> sources = new java.util.TreeMap<>();
        classSources.forEach((token, kinds) -> sources.put(token, Set.copyOf(kinds)));
        this.classSources = java.util.Collections.unmodifiableMap(sources);
        this.incompleteCode = List.copyOf(incompleteCode);
    }

    /** The kind of the class: interface, annotation, enum or an ordinary class. */
    public Kind kind() {
        return kind;
    }

    /** The category of the superclass, without its name. */
    public SuperCategory superCategory() {
        return superCategory;
    }

    /** The number of the interfaces the class implements, as {@code interfaces_count} says. */
    public int interfaceCount() {
        return interfaceCount;
    }

    /** The number of the declared fields. */
    public int fieldCount() {
        return fieldCount;
    }

    /** The number of the declared methods, the constructors included. */
    public int methodCount() {
        return methodCount;
    }

    /** The number of the declared methods named {@code <init>}. */
    public int constructorCount() {
        return constructorCount;
    }

    /**
     * Every token, sorted, a repeated one repeated: the multiset of the plan section 4.3.
     * Unmodifiable.
     */
    public List<String> tokens() {
        return tokens;
    }

    /** How many times the token stands in the fingerprint. */
    public int count(String token) {
        long found = tokens.stream().filter(token::equals).count();
        if (found > Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        return (int) found;
    }

    /**
     * The source of every {@code C} token: the token → the kinds that produced it
     * ({@code new}, {@code anewarray}, {@code multianewarray}, {@code checkcast},
     * {@code instanceof}, {@code ldc}, {@code super}, {@code interface},
     * {@code exceptions}), each set sorted. Unmodifiable. A {@code C} token never spells
     * a class of the input, so the map survives a renaming like every token. The
     * relational indexes of the task 2.3 split the creating kinds
     * ({@code new}/{@code anewarray}/{@code multianewarray}) from the casting ones
     * ({@code checkcast}/{@code instanceof}) over this map.
     */
    public Map<String, Set<String>> classSources() {
        return classSources;
    }

    /** Whether every {@code code[]} of the class was decoded to its last byte. */
    public boolean fullyDecoded() {
        return incompleteCode.isEmpty();
    }

    /** The facts of the {@code code[]} arrays the walk stopped inside of, in the method order. */
    public List<IncompleteCode> incompleteCode() {
        return incompleteCode;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Fingerprint print
                && kind == print.kind
                && superCategory == print.superCategory
                && interfaceCount == print.interfaceCount
                && fieldCount == print.fieldCount
                && methodCount == print.methodCount
                && constructorCount == print.constructorCount
                && tokens.equals(print.tokens)
                && classSources.equals(print.classSources)
                && incompleteCode.equals(print.incompleteCode);
    }

    @Override
    public int hashCode() {
        return Objects.hash(kind, superCategory, interfaceCount, fieldCount, methodCount,
                constructorCount, tokens, classSources, incompleteCode);
    }

    @Override
    public String toString() {
        return kind + " super=" + superCategory + " interfaces=" + interfaceCount
                + " fields=" + fieldCount + " methods=" + methodCount
                + " constructors=" + constructorCount
                + " tokens=" + tokens.size() + " " + tokens
                + (incompleteCode.isEmpty() ? ""
                        : " incomplete=" + Arrays.toString(incompleteCode.toArray()));
    }
}
