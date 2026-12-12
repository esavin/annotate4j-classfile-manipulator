package annotate4j.classfile.manipulator.match;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The truth model of the match bench (stage 1, task 1.2a): the facts of
 * {@link MappingFile} plus the provenance of the base give every class of the input its
 * primary original, its sources and contributors, its completeness and its kind.
 *
 * <p>The kind answers the provenance question, not the nature question, with one
 * deliberate exception the bench taught (the fresh checks of 2026-12-12): the sources an
 * application vendors from an upstream project (the sherpa-onnx Kotlin API under
 * {@code com/k2fsa/} in the bench dataset) are their own kind {@link Kind#VENDORED} —
 * by provenance they compile into the application, by nature they are library code, so
 * a correct LIBRARY verdict on them must not count against the safety gates. An
 * application contributor anywhere in the truth makes the kind {@link Kind#APP}: a
 * merged or partially inlined class that owns application code stays APP for the gates.
 *
 * <p>A class the mapping does not speak about at all is {@link Completeness#UNKNOWN}:
 * it leaves every denominator of the evaluation instead of silently becoming LIBRARY.
 *
 * @author Eugene Savin
 */
public final class MatchTruth {

    /** The provenance kind of a class or of an original name. */
    public enum Kind {
        /** An original of the base libraries. */
        LIBRARY,
        /** An original compiled into the application, outside the vendored prefixes. */
        APP,
        /** An application-owned original under one of the vendored prefixes. */
        VENDORED
    }

    /** How much of the truth the mapping and the base speak for a class. */
    public enum Completeness {
        /** The class lines name the class: the strongest truth. */
        COMPLETE,
        /** Only the member owners speak: the class was inlined away entirely. */
        PARTIAL,
        /** Neither the mapping nor the base says anything credible. */
        UNKNOWN
    }

    /** The truth of one class of the input. */
    public static final class ClassTruth {
        private final String obf;
        private final String primaryOriginal;
        private final Set<String> classSources;
        private final Set<String> contributors;
        private final boolean synthesized;
        private final Completeness completeness;
        private final Kind kind;
        private final Kind primaryKind;

        ClassTruth(String obf, String primaryOriginal, Set<String> classSources,
                   Set<String> contributors, boolean synthesized, Completeness completeness,
                   Kind kind, Kind primaryKind) {
            this.obf = obf;
            this.primaryOriginal = primaryOriginal;
            this.classSources = classSources;
            this.contributors = contributors;
            this.synthesized = synthesized;
            this.completeness = completeness;
            this.kind = kind;
            this.primaryKind = primaryKind;
        }

        /** The obfuscated name the truth is about. */
        public String obf() {
            return obf;
        }

        /**
         * The single class-line original of the class, or {@code null} when the class
         * lines name none or several; a synthesized class may still have one.
         */
        public String primaryOriginal() {
            return primaryOriginal;
        }

        /** Every original of the class lines, in the slash form. */
        public Set<String> classSources() {
            return classSources;
        }

        /** The class-line originals together with the owners the member lines name. */
        public Set<String> contributors() {
            return contributors;
        }

        /** Whether the synthesized marker of the mapping marks the class. */
        public boolean synthesized() {
            return synthesized;
        }

        /** How much of the truth speaks for the class. */
        public Completeness completeness() {
            return completeness;
        }

        /** The provenance kind, or empty when the truth is {@link Completeness#UNKNOWN}. */
        public Optional<Kind> kind() {
            return Optional.ofNullable(kind);
        }

        /**
         * The kind of the class by its class-line sources alone — the kind the primary
         * name must agree with, without the owners an inlined member brings in.
         */
        public Optional<Kind> primaryKind() {
            return primaryKind == null ? Optional.empty() : Optional.of(primaryKind);
        }
    }

    private final Map<String, ClassTruth> classes = new HashMap<>();
    private final Set<String> appClasses = new LinkedHashSet<>();
    private final Set<String> vendoredPrefixes = new LinkedHashSet<>();

    private MatchTruth() {
    }

    /** A builder over a read mapping, the application classes and the vendored prefixes. */
    public static Builder builder() {
        return new Builder();
    }

    /** The truth of one class of the input; never {@code null}. */
    public ClassTruth of(String obf) {
        return classes.getOrDefault(obf, new ClassTruth(obf, null, Set.of(), Set.of(),
                false, Completeness.UNKNOWN, null, null));
    }

    /** The provenance kind of an arbitrary original name. */
    public Optional<Kind> kindOf(String name) {
        Kind kind = classify(Set.of(name));
        return kind == null ? Optional.empty() : Optional.of(kind);
    }

    /** Every class the truth was built for: the classes of the mapping. */
    public Set<String> classes() {
        return classes.keySet();
    }

    private Kind classify(Set<String> names) {
        boolean app = false;
        boolean vendored = false;
        for (String name : names) {
            if (!appClasses.contains(name)) {
                continue;
            }
            if (isVendored(name)) {
                vendored = true;
            } else {
                app = true;
            }
        }
        if (app) {
            return Kind.APP;
        }
        if (vendored) {
            return Kind.VENDORED;
        }
        return Kind.LIBRARY;
    }

    private boolean isVendored(String name) {
        for (String prefix : vendoredPrefixes) {
            if (name.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    /** The builder of the truth. */
    public static final class Builder {
        private final MatchTruth truth = new MatchTruth();
        private MappingFile mapping;

        private Builder() {
        }

        /** The read mapping of the bench. */
        public Builder mapping(MappingFile mapping) {
            this.mapping = mapping;
            return this;
        }

        /** The application classes of the base, in the slash form. */
        public Builder appClasses(Collection<String> appClasses) {
            truth.appClasses.clear();
            truth.appClasses.addAll(appClasses);
            return this;
        }

        /** The vendored prefixes of the dataset manifest, in the slash form. */
        public Builder vendoredPrefixes(Collection<String> prefixes) {
            truth.vendoredPrefixes.clear();
            truth.vendoredPrefixes.addAll(prefixes);
            return this;
        }

        /** Reads the truth of every class of the mapping. */
        public MatchTruth build() {
            if (mapping == null) {
                throw new IllegalStateException("the builder needs a mapping");
            }
            for (String obf : mapping.classes()) {
                Set<String> sources = mapping.originals(obf);
                Set<String> owners = mapping.owners(obf);
                Set<String> contributors = new LinkedHashSet<>(sources);
                contributors.addAll(owners);
                String primary = sources.size() == 1 ? sources.iterator().next() : null;
                Completeness completeness = !sources.isEmpty() ? Completeness.COMPLETE
                        : !owners.isEmpty() ? Completeness.PARTIAL : Completeness.UNKNOWN;
                Kind kind = completeness == Completeness.UNKNOWN ? null
                        : truth.classify(contributors);
                Kind primaryKind = sources.isEmpty() ? null : truth.classify(sources);
                truth.classes.put(obf, new ClassTruth(obf, primary, Set.copyOf(sources),
                        Set.copyOf(contributors), mapping.isSynthesized(obf), completeness, kind,
                        primaryKind));
            }
            return truth;
        }
    }
}
