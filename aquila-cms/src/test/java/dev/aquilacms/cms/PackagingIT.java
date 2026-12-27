package dev.aquilacms.cms;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.jar.JarFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import org.junit.jupiter.api.Test;

/**
 * The jar itself: it must carry our licence, name the npm libraries built into the admin app, and describe the settings to
 * IDEs.
 */
class PackagingIT {

    private static final Set<String> ALLOWED_LICENCES = Set.of("MIT", "Apache-2.0", "BSD-2-Clause", "BSD-3-Clause",
            "ISC", "0BSD", "CC0-1.0", "Unlicense", "BlueOak-1.0.0", "Python-2.0", "CC-BY-4.0", "MPL-2.0");

    private static final String FROM_REPOSITORY =
            " (licence taken from the project's repository; the package declares none)";

    /** "- vue 3.5.47: MIT", perhaps with FROM_REPOSITORY: the form admin/scripts/third-party-notices.mjs writes. */
    private static final Pattern LIBRARY = Pattern.compile(
            "- (?<name>\\S+) (?<version>\\S+): (?<licence>.+?)(" + Pattern.quote(FROM_REPOSITORY) + ")?");

    @Test
    void jarCarriesOurLicence() throws Exception {
        assertThat(entry("META-INF/LICENSE")).contains("Apache License", "Version 2.0");
    }

    @Test
    void noticesNameEveryLibraryWithAnAllowedLicence() throws Exception {
        List<Matcher> libraries = entry("META-INF/THIRD-PARTY-NOTICES.txt").lines()
                .takeWhile(line -> !line.equals("LICENCE TEXTS"))
                .filter(line -> line.startsWith("- "))
                .map(LIBRARY::matcher)
                .toList();

        assertThat(libraries).hasSizeGreaterThanOrEqualTo(10).allMatch(Matcher::matches);
        assertThat(libraries).extracting(library -> library.group("name")).contains("vue");
        assertThat(libraries).extracting(library -> library.group("licence")).isSubsetOf(ALLOWED_LICENCES);
    }

    /** IDEs read this file to complete {@code aquila.cms.*} in a site's application.yml. */
    @Test
    void jarDescribesOurSettingsToIdes() throws Exception {
        assertThat(entry("META-INF/spring-configuration-metadata.json")).contains("\"name\": \"aquila.cms.enabled\"");
    }

    /** vaul-vue is in admin/scripts/licence-overrides.json; when it leaves that file, this test goes with it. */
    @Test
    void noticesMarkALicenceThePackageDoesNotDeclare() throws Exception {
        assertThat(entry("META-INF/THIRD-PARTY-NOTICES.txt").lines())
                .contains("- vaul-vue 0.4.1: MIT" + FROM_REPOSITORY);
    }

    /** MIT asks for more than the copyright line: the permission notice has to be there too. */
    @Test
    void noticesCarryTheWholeTextOfALicenceThePackageDoesNotDeclare() throws Exception {
        String notices = entry("META-INF/THIRD-PARTY-NOTICES.txt");
        List<String> marked = notices.lines()
                .filter(line -> line.startsWith("- ") && line.endsWith(FROM_REPOSITORY))
                .map(line -> line.substring(2, line.indexOf(": ")))
                .toList();

        assertThat(marked).isNotEmpty().allSatisfy(library ->
                assertThat(licenceTextOf(library, notices))
                        .contains("Copyright (c)", "Permission is hereby granted", "WITHOUT WARRANTY OF ANY KIND"));
    }

    /** Each text stands under a line of "=", the names of the libraries it belongs to, and a line of "-". */
    private static String licenceTextOf(String library, String notices) {
        return Arrays.stream(notices.split("(?m)^={80}$"))
                .skip(1)
                .map(block -> block.split("(?m)^-{80}$", 2))
                .filter(block -> block[0].lines().anyMatch(library::equals))
                .map(block -> block[1])
                .collect(Collectors.joining());
    }

    private static String entry(String name) throws IOException {
        try (JarFile jar = new JarFile(ownJar().toFile())) {
            ZipEntry entry = jar.getEntry(name);
            assertThat(entry).as(name + " in " + jar.getName()).isNotNull();
            try (InputStream in = jar.getInputStream(entry)) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
        }
    }

    /** The one jar in target/ that is not the sources or the Javadoc of a release build. */
    private static Path ownJar() throws IOException {
        try (var files = Files.list(Path.of("target"))) {
            List<Path> jars = files
                    .filter(file -> file.getFileName().toString().matches("aquila-cms-.*(?<!-sources|-javadoc)\\.jar"))
                    .toList();
            assertThat(jars).hasSize(1);
            return jars.getFirst();
        }
    }
}
