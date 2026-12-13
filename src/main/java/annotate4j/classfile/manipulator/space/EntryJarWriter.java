package annotate4j.classfile.manipulator.space;

import annotate4j.core.bin.dump.exceptions.FieldWriteException;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.zip.ZipOutputStream;

/**
 * Writes a <b>subset</b> of the entries of a {@link ClassSpace} to a jar: the writer of
 * the split of the known class match (the plan 4.7, «Разделение»). The space holds its
 * entries as they were stored — the original bytes, the paths, the times, the resources
 * — and {@link JarWriter} writes all of them; this writer writes the entries it was
 * given, by the same contract: every entry under its {@link StoredEntry#outputPath()},
 * in the order given, an unchanged entry from its original bytes, a changed class file
 * and a class added by hand from their models, the names and the order and the unpacked
 * content of the entries promised, nothing partial — a changed class file is serialized
 * into a buffer of its own before its entry is started, and the jar is written to a
 * temporary file next to the destination and moved into place only when it is complete,
 * atomically when the file system can. An empty subset is a written empty jar: a part
 * of the split exists even when no entry belongs to it.
 *
 * <p>The subset is written as it is given — the writer adds nothing and drops nothing.
 * What a part of the split holds is decided by the caller: the split keeps the
 * signatures out of every part, and this writer never sees them. The {@code W-MR-MANIFEST}
 * finding of {@link JarWriter} is reported the same way here: versioned class entries
 * behind a manifest that does not say {@code Multi-Release: true} — the manifest being
 * one of the entries given or of no part at all.
 *
 * <p>The writer reuses the internals of {@link JarWriter} — the content, the zip entry,
 * the preflight, the temporary file and the discard — and changes none of them.
 *
 * @author Eugene Savin
 */
public final class EntryJarWriter {

    private final List<StoredEntry> entries;
    private Hook hook = new Hook() {
    };

    /**
     * @param entries the entries to write, in the order they are written
     */
    public EntryJarWriter(List<StoredEntry> entries) {
        this.entries = List.copyOf(Objects.requireNonNull(entries, "entries"));
    }

    /**
     * Writes the entries to a jar. The directory of the destination must exist; an
     * existing file is replaced only after the new one is complete.
     *
     * @param destination the jar to write
     * @return what the writer found worth reporting
     * @throws IOException         when the jar cannot be written
     * @throws FieldWriteException when a changed model cannot be written
     */
    public JarWriteReport write(Path destination) throws IOException, FieldWriteException {
        Path target = destination.toAbsolutePath().normalize();
        List<JarWriteReport.Problem> problems = new ArrayList<JarWriteReport.Problem>();
        int versioned = JarWriter.countVersionedClassFiles(entries);
        if (versioned > 0 && !MultiReleaseManifest.isMultiRelease(entries)) {
            problems.add(new JarWriteReport.Problem(JarWriteReport.MULTI_RELEASE_MANIFEST,
                    "the jar holds " + versioned
                            + " versioned class " + (versioned == 1 ? "entry" : "entries") + " under "
                            + MultiReleasePaths.PREFIX + ", but its manifest does not say Multi-Release: true:"
                            + " a virtual machine reads the base files only; the manifest is not rewritten",
                    MultiReleaseManifest.manifestPath(entries)));
        }
        JarWriter.checkOutputPaths(entries);
        Path temporary = JarWriter.temporaryFile(target);
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(temporary))) {
            for (StoredEntry entry : entries) {
                byte[] content = JarWriter.content(entry);
                out.putNextEntry(JarWriter.zipEntry(entry, content));
                out.write(content);
                out.closeEntry();
                hook.afterEntry(entry);
            }
        } catch (IOException | FieldWriteException | RuntimeException failure) {
            JarWriter.discard(temporary, failure);
            throw failure;
        }
        try {
            hook.moveIntoPlace(temporary, target);
        } catch (IOException | RuntimeException failure) {
            JarWriter.discard(temporary, failure);
            throw failure;
        }
        return new JarWriteReport(problems);
    }

    /** The seam of the tests: what happens after an entry, and how the file is moved into place. */
    interface Hook {

        /** Called after an entry of the jar was written to the temporary file. */
        default void afterEntry(StoredEntry entry) throws IOException {
        }

        /**
         * Moves the finished temporary file to the destination: atomically when the file
         * system can, otherwise by a replace in the same directory.
         */
        default void moveIntoPlace(Path temporary, Path destination) throws IOException {
            try {
                Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException noAtomicMove) {
                Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    /** Gives the writer its hook; the tests inject their failures with it. */
    EntryJarWriter hook(Hook hook) {
        this.hook = Objects.requireNonNull(hook, "hook");
        return this;
    }
}
