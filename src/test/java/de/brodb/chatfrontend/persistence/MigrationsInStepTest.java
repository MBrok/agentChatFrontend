package de.brodb.chatfrontend.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * Guards the standing cost of supporting two database engines: every migration
 * needs a file in both {@code db/migration/postgresql} and
 * {@code db/migration/h2}.
 *
 * <p>Forgetting one is invisible until someone starts the app on the other
 * engine — in practice, until the {@code memory} profile is used, which may be
 * long after the change. This is a plain file comparison rather than anything
 * clever, and it runs in every build.
 */
class MigrationsInStepTest {

    private static final Path BASE = Path.of("src/main/resources/db/migration");

    @Test
    void everyMigrationExistsForBothEngines() throws IOException {
        var postgres = versionsIn(BASE.resolve("postgresql"));
        var h2 = versionsIn(BASE.resolve("h2"));

        assertThat(postgres)
                .as("H2 is missing migrations that Postgres has — the memory profile "
                        + "will fail to start")
                .containsExactlyElementsOf(h2);
    }

    @Test
    void versionsAreContiguousAndUnique() throws IOException {
        var versions = versionsIn(BASE.resolve("postgresql"));

        assertThat(versions).doesNotHaveDuplicates();
        // A gap usually means a migration was deleted rather than reversed,
        // which leaves databases that applied it in a state nothing describes.
        assertThat(versions)
                .containsExactlyElementsOf(
                        Stream.iterate(1, v -> v + 1).limit(versions.size()).toList());
    }

    /** The numeric versions of {@code V<n>__*.sql}, ascending. */
    private static List<Integer> versionsIn(Path directory) throws IOException {
        try (var files = Files.list(directory)) {
            return files
                    .map(path -> path.getFileName().toString())
                    .filter(name -> name.startsWith("V") && name.endsWith(".sql"))
                    .map(name -> Integer.parseInt(name.substring(1, name.indexOf("__"))))
                    .sorted(Comparator.naturalOrder())
                    .toList();
        }
    }
}
