package annotate4j.classfile.manipulator.match;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The reader of the R8 mapping 2.x format (stage 1, task 1.2). The read gives, per
 * obfuscated class: the originals of its class lines, the owners its member lines name
 * (the contributors of an inlined or merged member), the synthesized flag, and every
 * marker comment as a fact — a marker the reader does not know is preserved, not an
 * error. The four truth categories of the plan derive from the same facts: kept
 * ({@code original == obf}), pure (one renamed original), merged (several originals),
 * synthesized (the marker), in this order of precedence.
 *
 * <p>Names are kept in the slash form everywhere ({@code com/example/Foo}). The owner of
 * a member line is the class the member line spells; R8 abbreviates the package of an
 * owner repeated from a nearby line, so an owner is not always fully qualified and is
 * kept verbatim.
 *
 * @author Eugene Savin
 */
public final class MappingFile {

    /** The truth category of one obfuscated class: the plan categories 1–4. */
    public enum Category {
        /** One class line whose original is the class itself: the name was kept. */
        KEPT,
        /** One class line with a renamed original. */
        PURE,
        /** Several class lines: the originals of a merged class. */
        MERGED,
        /** The synthesized marker marks the class, whatever its class lines are. */
        SYNTHESIZED
    }

    /** One marker comment of the mapping: its id, its attachment and its raw text. */
    public static final class Marker {
        private final String obf;
        private final String id;
        private final String raw;

        Marker(String obf, String id, String raw) {
            this.obf = obf;
            this.id = id;
            this.raw = raw;
        }

        /** The class the marker belongs to, or {@code null} before the first class line. */
        public String obf() {
            return obf;
        }

        /** The {@code id} the marker JSON names, verbatim. */
        public String id() {
            return id;
        }

        /** The whole comment line, verbatim. */
        public String raw() {
            return raw;
        }
    }

    /** The name R8 gives the classes it removed outright. */
    private static final String REMOVED_PREFIX = "R8$$REMOVED$$CLASS$$";

    private static final java.util.regex.Pattern CLASS_LINE =
            java.util.regex.Pattern.compile("^([^\\s:]+) -> ([^\\s:]+):$");
    private static final java.util.regex.Pattern MARKER_ID =
            java.util.regex.Pattern.compile("^#\\s*\\{\\s*\"id\"\\s*:\\s*\"([^\"]+)\"");

    private final Map<String, Set<String>> originals = new LinkedHashMap<>();
    private final Map<String, Set<String>> owners = new LinkedHashMap<>();
    private final Set<String> synthesized = new LinkedHashSet<>();
    private final List<Marker> markers = new ArrayList<>();

    private MappingFile() {
    }

    /**
     * Reads the mapping file at the path.
     *
     * @param file the mapping file of the R8 2.x format
     * @return the read mapping
     * @throws IOException when the file cannot be read
     */
    public static MappingFile parse(Path file) throws IOException {
        MappingFile mapping = new MappingFile();
        String current = null;
        String currentOriginal = null;
        for (String raw : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            String line = stripCarriageReturn(raw);
            java.util.regex.Matcher classLine = CLASS_LINE.matcher(line);
            if (classLine.matches()) {
                current = slash(classLine.group(2));
                currentOriginal = slash(classLine.group(1));
                Set<String> set = mapping.originals.computeIfAbsent(current, k -> new LinkedHashSet<>());
                set.add(currentOriginal);
                continue;
            }
            if (line.strip().startsWith("#")) {
                java.util.regex.Matcher id = MARKER_ID.matcher(line.strip());
                String markerId = id.find() ? id.group(1) : "";
                mapping.markers.add(new Marker(current, markerId, line));
                if ("com.android.tools.r8.synthesized".equals(markerId) && current != null) {
                    mapping.synthesized.add(current);
                }
                continue;
            }
            if (current == null || !line.startsWith("    ") || line.startsWith("      ")) {
                continue;
            }
            Set<String> set = mapping.owners.computeIfAbsent(current, k -> new LinkedHashSet<>());
            for (String member : splitMembers(line)) {
                String owner = ownerOf(member);
                // a member line without an explicit owner belongs to the original of the
                // class line it follows — the same class the member names by its class
                // elsewhere
                set.add(owner != null ? slash(owner) : currentOriginal);
            }
        }
        return mapping;
    }

    /** Every obfuscated class the mapping spells, in the slash form. */
    public Set<String> classes() {
        return originals.keySet();
    }

    /** The originals of the class lines of the class, in the slash form. */
    public Set<String> originals(String obf) {
        return originals.getOrDefault(obf, Set.of());
    }

    /** The owners the member lines of the class name, in the slash form, verbatim. */
    public Set<String> owners(String obf) {
        return owners.getOrDefault(obf, Set.of());
    }

    /** Whether the synthesized marker marks the class. */
    public boolean isSynthesized(String obf) {
        return synthesized.contains(obf);
    }

    /** Whether the class is one of the {@code R8$$REMOVED$$CLASS$$n} slots. */
    public boolean isRemovedClass(String obf) {
        return obf.contains(REMOVED_PREFIX);
    }

    /** The truth category of the class: synthesized, then kept, pure, merged. */
    public Category category(String obf) {
        if (synthesized.contains(obf)) {
            return Category.SYNTHESIZED;
        }
        Set<String> set = originals.getOrDefault(obf, Set.of());
        if (set.size() > 1) {
            return Category.MERGED;
        }
        if (set.size() == 1 && set.iterator().next().equals(obf)) {
            return Category.KEPT;
        }
        return Category.PURE;
    }

    /** Every marker comment of the mapping, in the order of the file. */
    public List<Marker> markers() {
        return List.copyOf(markers);
    }

    // ---------------------------------------------------------------- parsing

    /**
     * A member line may spell several members separated by colons:
     * {@code 1:1:int a():1:1 -> m:2:2:int b():2:2 -> n}. The line splits at the arrows;
     * the tail of every segment but the last carries the next member after its name.
     * The result alternates a member text and the name it maps to.
     */
    private static List<String> splitMembers(String line) {
        String[] parts = line.split(" -> ", -1);
        List<String> out = new ArrayList<>();
        for (int i = 1; i < parts.length; i++) {
            String segment = parts[i];
            int colon = i < parts.length - 1 ? segment.indexOf(':') : -1;
            if (i == 1) {
                out.add(parts[0]);
            } else {
                String previous = parts[i - 1];
                int start = previous.indexOf(':') + 1;
                out.add(previous.substring(Math.max(start, 0)));
            }
            out.add(colon >= 0 ? segment.substring(0, colon) : segment);
        }
        return out;
    }

    /**
     * The owner a member line spells: the dotted name between the type of the member and
     * its simple name; a member line without a type names no owner (the member belongs to
     * the class line it follows). The position ranges — the leading {@code 4:4:} and the
     * trailing {@code :8:8} — do not take part.
     */
    private static String ownerOf(String member) {
        String text = member.strip();
        // strip the leading position range of a method line: 4:4:...
        int start = 0;
        while (start < text.length() && (Character.isDigit(text.charAt(start)) || text.charAt(start) == ':')) {
            start++;
        }
        text = text.substring(start);
        int parenthesis = text.indexOf('(');
        String head = parenthesis >= 0 ? text.substring(0, parenthesis) : text;
        // the parameters of an inlined member may carry their own ranges: drop the tail
        head = head.contains(":") ? head.substring(0, head.indexOf(':')) : head;
        int space = head.lastIndexOf(' ');
        String last = space >= 0 ? head.substring(space + 1) : head;
        int dot = last.lastIndexOf('.');
        if (space < 0 || dot <= 0 || !dottedName(last.substring(0, dot))) {
            return null;
        }
        return last.substring(0, dot);
    }

    /** Whether the text looks like a dotted class name: letters, digits, {@code $ _ .}. */
    private static boolean dottedName(String text) {
        if (text.isEmpty()) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (!Character.isLetterOrDigit(c) && c != '.' && c != '$' && c != '_') {
                return false;
            }
        }
        return text.indexOf('.') > 0;
    }

    private static String slash(String name) {
        return name.replace('.', '/');
    }

    private static String stripCarriageReturn(String line) {
        return line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
    }
}
