package annotate4j.classfile.manipulator.match;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The relational indexes of the input (stage 2, task 2.3), built over the
 * {@link Fingerprint} of every class of the input and the {@link ClassRelations} beside
 * it. Three indexes answer the three questions the matcher of stage 3 asks when an
 * anchor is bound:
 *
 * <ul>
 * <li><b>owner → referencers</b> — the classes that reference a member of the owner:
 * the {@code F} tokens of the fingerprints spell the external owners, the relational
 * reads hold the owners of the input (a token never spells an internal name, so an
 * internal owner stands in no fingerprint);</li>
 * <li><b>class → creators and casters</b> — the kinds of the {@code C} tokens of the
 * fingerprints ({@code new}/{@code anewarray}/{@code multianewarray} against
 * {@code checkcast}/{@code instanceof}) for the external classes, the same kinds of the
 * relational reads for the classes of the input, the array creations under the array
 * class the operand names;</li>
 * <li><b>supertype → subtypes</b> — the internal superclasses and interfaces of the
 * relational reads.</li>
 * </ul>
 *
 * <p>The indexes are read-only after the build and every set is sorted, so two runs over
 * the same input answer the same way.
 *
 * @author Eugene Savin
 */
public final class MatchIndexes {

    /** The kinds of the {@code C} token that create the class. */
    private static final Set<String> CREATING = Set.of("new", "anewarray", "multianewarray");

    /** The kinds of the {@code C} token that cast the class or test it. */
    private static final Set<String> CASTING = Set.of("checkcast", "instanceof");

    private final Map<String, Fingerprint> prints;
    private final Map<String, ClassRelations> relations;
    private final Map<String, Set<String>> referencers;
    private final Map<String, Set<String>> creators;
    private final Map<String, Set<String>> casters;
    private final Map<String, Set<String>> subtypes;
    private final Map<String, Map<String, List<ClassRelations.MemberRef>>> backRefs;

    private MatchIndexes(Map<String, Fingerprint> prints, Map<String, ClassRelations> relations,
                         Map<String, Set<String>> referencers, Map<String, Set<String>> creators,
                         Map<String, Set<String>> casters, Map<String, Set<String>> subtypes,
                         Map<String, Map<String, List<ClassRelations.MemberRef>>> backRefs) {
        this.prints = Map.copyOf(prints);
        this.relations = Map.copyOf(relations);
        this.referencers = frozen(referencers);
        this.creators = frozen(creators);
        this.casters = frozen(casters);
        this.subtypes = frozen(subtypes);
        this.backRefs = frozenRefs(backRefs);
    }

    /**
     * Builds the indexes over the fingerprints of the input, keyed by the binary name,
     * and the relational reads beside them, keyed the same way.
     *
     * @param prints    the fingerprint of every class of the input
     * @param relations the relational read of every class of the input
     * @return the indexes
     */
    public static MatchIndexes of(Map<String, Fingerprint> prints, Map<String, ClassRelations> relations) {
        return of(prints, relations, true);
    }

    /**
     * Builds the indexes over the relational reads alone — the shape the base of the
     * stage 4 takes: the names the indexes hold are the names of the base, the
     * fingerprints stand empty (an {@code F}-token owner of the base is external and can
     * be no anchor), and the internal maps are frozen without the defensive copies the
     * public builder makes — the caller built them for this call alone.
     *
     * @param relations the merged relational read of every name of the base
     * @return the indexes
     */
    static MatchIndexes ofRelations(Map<String, ClassRelations> relations) {
        return of(Map.of(), relations, false);
    }

    /** The builder behind both shapes; {@code copy} freezes defensively. */
    private static MatchIndexes of(Map<String, Fingerprint> prints,
                                   Map<String, ClassRelations> relations, boolean copy) {
        Map<String, Set<String>> referencers = new TreeMap<>();
        Map<String, Set<String>> creators = new TreeMap<>();
        Map<String, Set<String>> casters = new TreeMap<>();
        Map<String, Set<String>> subtypes = new TreeMap<>();
        Map<String, Map<String, List<ClassRelations.MemberRef>>> backRefs = new TreeMap<>();
        for (Map.Entry<String, Fingerprint> entry : prints.entrySet()) {
            String className = entry.getKey();
            for (String token : entry.getValue().tokens()) {
                if (!token.startsWith("F:")) {
                    continue;
                }
                String head = token.substring(2, token.lastIndexOf(':'));
                int dot = head.lastIndexOf('.');
                String owner = dot < 0 ? head : head.substring(0, dot);
                referencers.computeIfAbsent(owner, key -> new TreeSet<>()).add(className);
            }
            for (Map.Entry<String, Set<String>> source : entry.getValue().classSources().entrySet()) {
                String name = source.getKey().substring(2);
                sortInto(source.getValue(), CREATING, creators, name, className);
                sortInto(source.getValue(), CASTING, casters, name, className);
            }
        }
        for (Map.Entry<String, ClassRelations> entry : relations.entrySet()) {
            String className = entry.getKey();
            ClassRelations read = entry.getValue();
            for (ClassRelations.MemberRef ref : read.memberRefs()) {
                referencers.computeIfAbsent(ref.owner(), key -> new TreeSet<>()).add(className);
                backRefs.computeIfAbsent(ref.owner(), key -> new TreeMap<>())
                        .computeIfAbsent(className, key -> new ArrayList<>()).add(ref);
            }
            for (ClassRelations.ClassRef ref : read.classRefs()) {
                if (CREATING.contains(ref.kind())) {
                    creators.computeIfAbsent(ref.name(), key -> new TreeSet<>()).add(className);
                }
                if (CASTING.contains(ref.kind())) {
                    casters.computeIfAbsent(ref.name(), key -> new TreeSet<>()).add(className);
                }
            }
            for (String supertype : read.internalSupertypes()) {
                subtypes.computeIfAbsent(supertype, key -> new TreeSet<>()).add(className);
            }
        }
        if (copy) {
            return new MatchIndexes(prints, relations, referencers, creators, casters, subtypes,
                    backRefs);
        }
        return new MatchIndexes(Map.copyOf(prints), Map.copyOf(relations),
                wrap(referencers), wrap(creators), wrap(casters), wrap(subtypes),
                wrapRefs(backRefs));
    }

    /** Whether the kinds of one source overlap the wanted kinds, and where it lands. */
    private static void sortInto(Set<String> kinds, Set<String> wanted,
                                 Map<String, Set<String>> index, String name, String className) {
        for (String kind : kinds) {
            if (wanted.contains(kind)) {
                index.computeIfAbsent(name, key -> new TreeSet<>()).add(className);
                return;
            }
        }
    }

    private static Map<String, Set<String>> frozen(Map<String, Set<String>> index) {
        Map<String, Set<String>> out = new LinkedHashMap<>();
        index.forEach((key, value) -> out.put(key, Collections.unmodifiableSet(new TreeSet<>(value))));
        return Collections.unmodifiableMap(out);
    }

    /** Wraps the built sets without copying them — the internal fast path of the base. */
    private static Map<String, Set<String>> wrap(Map<String, Set<String>> index) {
        Map<String, Set<String>> out = new LinkedHashMap<>();
        index.forEach((key, value) -> out.put(key, Collections.unmodifiableSet(value)));
        return Collections.unmodifiableMap(out);
    }

    /** Wraps the built back references without copying them — the internal fast path. */
    private static Map<String, Map<String, List<ClassRelations.MemberRef>>> wrapRefs(
            Map<String, Map<String, List<ClassRelations.MemberRef>>> index) {
        Map<String, Map<String, List<ClassRelations.MemberRef>>> out = new LinkedHashMap<>();
        index.forEach((owner, byReferencer) -> {
            Map<String, List<ClassRelations.MemberRef>> refs = new LinkedHashMap<>();
            byReferencer.forEach((referencer, list) ->
                    refs.put(referencer, Collections.unmodifiableList(list)));
            out.put(owner, Collections.unmodifiableMap(refs));
        });
        return Collections.unmodifiableMap(out);
    }

    /** The frozen shape of the back references: owner → referencer → the refs in order. */
    private static Map<String, Map<String, List<ClassRelations.MemberRef>>> frozenRefs(
            Map<String, Map<String, List<ClassRelations.MemberRef>>> index) {
        Map<String, Map<String, List<ClassRelations.MemberRef>>> out = new LinkedHashMap<>();
        index.forEach((owner, byReferencer) -> {
            Map<String, List<ClassRelations.MemberRef>> refs = new LinkedHashMap<>();
            byReferencer.forEach((referencer, list) ->
                    refs.put(referencer, List.copyOf(list)));
            out.put(owner, Collections.unmodifiableMap(refs));
        });
        return Collections.unmodifiableMap(out);
    }

    /**
     * The classes of the input that reference a member of the owner: the owners the
     * {@code F} tokens spell (external owners) and the owners the relational reads hold
     * (the classes of the input). Every referencing class stands in the set.
     *
     * @param owner the binary name the reference spells
     * @return the binary names of the referencing classes, sorted, never {@code null}
     */
    public Set<String> referencers(String owner) {
        return index(referencers, owner);
    }

    /**
     * The classes of the input that create the class: {@code new}, {@code anewarray} and
     * {@code multianewarray}, the array creations under the array class the operand
     * names.
     *
     * @param name the binary name the reference spells
     * @return the binary names of the creating classes, sorted, never {@code null}
     */
    public Set<String> creators(String name) {
        return index(creators, name);
    }

    /**
     * The classes of the input that cast the class or test it: {@code checkcast} and
     * {@code instanceof}.
     *
     * @param name the binary name the reference spells
     * @return the binary names of the casting classes, sorted, never {@code null}
     */
    public Set<String> casters(String name) {
        return index(casters, name);
    }

    /**
     * The classes of the input that extend the supertype or implement it.
     *
     * @param supertype the binary name of the superclass or the interface
     * @return the binary names of the subtypes, sorted, never {@code null}
     */
    public Set<String> subtypes(String supertype) {
        return index(subtypes, supertype);
    }

    private static Set<String> index(Map<String, Set<String>> index, String key) {
        Set<String> found = index.get(key);
        return found == null ? Set.of() : found;
    }

    /**
     * The back references of one owner: the classes of the input that reference a member
     * of it, each with the references it makes — the read of the {@code B} token of the
     * plan section 4.3, precomputed so the resolver answers without a second walk. Only
     * the relational reads land here: an owner spelled by an {@code F} token is external
     * and can be no anchor.
     *
     * @param owner the binary name the references point into
     * @return the referencing classes → their member references in the instruction
     *         order, both sorted; never {@code null}, empty outside the input
     */
    public Map<String, List<ClassRelations.MemberRef>> backRefs(String owner) {
        Map<String, List<ClassRelations.MemberRef>> found = backRefs.get(owner);
        return found == null ? Map.of() : found;
    }

    /** The fingerprint of the class, or {@code null} when the input holds none. */
    public Fingerprint print(String className) {
        return prints.get(className);
    }

    /** The relational read of the class, or {@code null} when the input holds none. */
    public ClassRelations relations(String className) {
        return relations.get(className);
    }

    /** Every class of the input the indexes were built over, sorted. */
    public Collection<String> classes() {
        return prints.keySet().stream().sorted().toList();
    }

    /** The relational reads of the input, keyed by the binary name. */
    public Map<String, ClassRelations> relationsOfAll() {
        return relations;
    }

    /** The fingerprints of the input, keyed by the binary name. */
    public Map<String, Fingerprint> printsOfAll() {
        return prints;
    }
}
