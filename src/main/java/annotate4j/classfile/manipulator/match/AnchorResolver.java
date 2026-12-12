package annotate4j.classfile.manipulator.match;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The resolver of the anchors (stage 2, task 2.3). An anchor is a class of the input
 * whose original name is bound — kept from the base in the pass 0 of the plan section
 * 4.5, or named by a previous pass; the anchors are a parameter here, the map from the
 * obfuscated binary name to the original binary name. For one class of the input the
 * resolver gives the relational tokens the bound anchors make speakable, all spelled
 * with the <b>original</b> name of the anchor source:
 *
 * <ul>
 * <li>{@code F:<original>.<member>:<shape>} — the reference of the class to a member of
 * an anchor (the plan section 4.3, the second {@code F} row); the member name stands
 * only when the platform pins it (no program may rename it without breaking an
 * override), the descriptor comes out as the shape {@code L*;}; without the name the
 * token is {@code F:<original>:<shape>};</li>
 * <li>{@code BC:<original>} — the class creates, arrays or casts an anchor: one token
 * per reference, from the creating and casting kinds of the relational read;</li>
 * <li>{@code SUB:<original>} — the class extends an anchor or implements it;</li>
 * <li>{@code B:<original>.<member>:<shape>} — the back-link of the plan section 4.3:
 * what an anchor does with <i>this</i> class — an anchor references a member of the
 * class (the index «owner → referencers» names the anchors, the relational read of the
 * anchor holds the references); the member name follows the platform rule of the
 * {@code F} token.</li>
 * </ul>
 *
 * <p>Without anchors — an empty map — the resolver gives nothing, which is the behaviour
 * of every pass before the first anchor is bound. The tokens come out sorted, a repeated
 * one repeated: the evidence is a multiset, like the fingerprint itself.
 *
 * @author Eugene Savin
 */
public final class AnchorResolver {

    /** The plain names of the methods no program may rename; empty without a platform. */
    private final Set<String> platformNames;

    /** A resolver without platform names: no member name stands in a token. */
    public AnchorResolver() {
        this(Set.of());
    }

    /**
     * A resolver over the names the platform holds: the name of a member stands in an
     * {@code F} or {@code B} token only when the platform pins it (the task 2.2 reads
     * the set from the platform jar).
     *
     * @param platformNames the plain names of the methods no program may rename
     */
    public AnchorResolver(Set<String> platformNames) {
        this.platformNames = Set.copyOf(platformNames);
    }

    /**
     * The relational tokens of the class for the anchors bound so far.
     *
     * @param className the binary name of the class of the input
     * @param anchors   the obfuscated binary name → the original binary name of every
     *                  anchor bound so far
     * @param indexes   the relational indexes of the input
     * @return the tokens, sorted, empty without anchors or for a class outside the input
     */
    public List<String> tokens(String className, Map<String, String> anchors, MatchIndexes indexes) {
        if (anchors.isEmpty()) {
            return List.of();
        }
        ClassRelations relations = indexes.relations(className);
        if (relations == null) {
            return List.of();
        }
        List<String> tokens = new ArrayList<>();
        // the references of the class to the members of an anchor
        for (ClassRelations.MemberRef ref : relations.memberRefs()) {
            String original = anchors.get(ref.owner());
            if (original != null) {
                tokens.add("F:" + member(original, ref.name(), ref.descriptor()));
            }
        }
        // the creating and casting references to an anchor
        for (ClassRelations.ClassRef ref : relations.classRefs()) {
            String original = anchors.get(ref.name());
            if (original != null) {
                tokens.add("BC:" + original);
            }
        }
        // the supertypes that are anchors
        for (String supertype : relations.internalSupertypes()) {
            String original = anchors.get(supertype);
            if (original != null) {
                tokens.add("SUB:" + original);
            }
        }
        // the back-links: the anchors that reference the members of this class
        for (String referencer : indexes.referencers(className)) {
            String original = anchors.get(referencer);
            if (original == null) {
                continue;
            }
            ClassRelations back = indexes.relations(referencer);
            if (back == null) {
                continue;
            }
            for (ClassRelations.MemberRef ref : back.memberRefs()) {
                if (className.equals(ref.owner())) {
                    tokens.add("B:" + member(original, ref.name(), ref.descriptor()));
                }
            }
        }
        tokens.sort(null);
        return List.copyOf(tokens);
    }

    /**
     * The spelling of one anchored member reference: the original name of the anchor,
     * the member name only when the platform pins it, the shape of the descriptor.
     */
    private String member(String original, String name, String descriptor) {
        String shape = Fingerprinter.shape(descriptor);
        return platformNames.contains(name)
                ? original + "." + name + ":" + shape
                : original + ":" + shape;
    }
}
