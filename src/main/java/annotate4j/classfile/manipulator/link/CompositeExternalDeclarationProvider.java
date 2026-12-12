package annotate4j.classfile.manipulator.link;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * The provider of the external declarations of the known-class match (stage 2, task 2.2):
 * the platform jar — {@code android.jar} — first, and the platform of the running virtual
 * machine behind it. The classes of the JDK stay known with a platform given — android.jar
 * does not replace the platform of the machine, it stands in front of it: an Android-only
 * provider would make every class of the JDK unknown, and the fallback keeps them. The
 * classes of the platform jar, in turn, are known only with the jar. One cache serves both
 * sources: a name is asked for once, and every answer — a projection or an empty one — is
 * kept, so two queries of one name give one answer.
 *
 * @author Eugene Savin
 */
public final class CompositeExternalDeclarationProvider implements ExternalDeclarationProvider {

    private final List<ExternalDeclarationProvider> sources;
    private final ConcurrentMap<String, Optional<ExternalClass>> cache = new ConcurrentHashMap<String, Optional<ExternalClass>>();

    /**
     * The composite of the run: the platform jar first, the platform of the machine
     * behind it.
     *
     * @param platformJar the platform jar, for example {@code android.jar}
     */
    public CompositeExternalDeclarationProvider(Path platformJar) {
        this(new PlatformJarExternalDeclarationProvider(platformJar), ExternalDeclarationProvider.platform());
    }

    /**
     * The composite of the given providers, asked in the order given; the tests plug
     * their own providers.
     *
     * @param sources the providers, in the order of the asking
     */
    public CompositeExternalDeclarationProvider(ExternalDeclarationProvider... sources) {
        this.sources = List.of(sources);
    }

    @Override
    public Optional<ExternalClass> externalClass(String binaryName) {
        return cache.computeIfAbsent(binaryName, name -> {
            for (ExternalDeclarationProvider source : sources) {
                Optional<ExternalClass> answer = source.externalClass(name);
                if (answer.isPresent()) {
                    return answer;
                }
            }
            return Optional.empty();
        });
    }
}
