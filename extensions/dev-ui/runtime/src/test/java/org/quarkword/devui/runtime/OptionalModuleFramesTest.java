package org.quarkword.devui.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;

/**
 * This module's classes must build in an application without its optional modules. Quarkus rewrites some classes at
 * build time and recomputes their stack frames; a frame that joins two types of an optional module (the branches of a
 * switch expression returning its records, for example) then loads that module's classes, and the build fails when the
 * module is absent. The test recomputes every frame of the module's compiled classes and refuses any join that needs a
 * class of an optional module.
 */
class OptionalModuleFramesTest {

    /** A class of each optional module, which locates that module's classes. */
    private static final List<String> OPTIONAL_MODULES = List.of(
            "org.quarkword.persistence.Options",
            "org.quarkword.multisite.NewSite",
            "org.quarkword.security.Capabilities",
            "org.quarkword.posts.Posts",
            "org.quarkword.taxonomy.Terms",
            "org.quarkword.revisions.AutosaveChanges",
            "org.quarkword.scheduling.ScheduledPosts",
            "org.quarkword.importwxr.WxrImports");

    @Test
    void noStackFrameJoinsTypesOfAnOptionalModule() throws Exception {
        Set<String> optional = new HashSet<>();
        for (String type : OPTIONAL_MODULES) {
            optional.addAll(classesBeside(Class.forName(type)));
        }
        assertThat(optional).isNotEmpty();
        List<String> joins = new ArrayList<>();
        List<Path> classes;
        try (Stream<Path> files = Files.walk(Path.of("target/classes"))) {
            classes = files.filter(file -> file.toString().endsWith(".class")).toList();
        }
        assertThat(classes).isNotEmpty();
        for (Path file : classes) {
            ClassReader reader = new ClassReader(Files.readAllBytes(file));
            String name = reader.getClassName();
            ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES) {
                @Override
                protected String getCommonSuperClass(String first, String second) {
                    if (optional.contains(first) || optional.contains(second)) {
                        joins.add(name + ": " + first + " | " + second);
                    }
                    return "java/lang/Object";
                }
            };
            reader.accept(writer, ClassReader.SKIP_FRAMES);
        }
        assertThat(joins).as("frames that join types of an optional module").isEmpty();
    }

    /** The internal names of the classes in the directory or jar {@code type} was loaded from. */
    private static Set<String> classesBeside(Class<?> type) throws IOException, URISyntaxException {
        Path location =
                Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI());
        Set<String> names = new HashSet<>();
        if (Files.isDirectory(location)) {
            try (Stream<Path> files = Files.walk(location)) {
                files.map(location::relativize)
                        .map(Path::toString)
                        .filter(file -> file.endsWith(".class"))
                        .forEach(file ->
                                names.add(file.substring(0, file.length() - 6).replace('\\', '/')));
            }
        } else {
            try (ZipFile jar = new ZipFile(location.toFile())) {
                jar.stream()
                        .map(entry -> entry.getName())
                        .filter(entry -> entry.endsWith(".class"))
                        .forEach(entry -> names.add(entry.substring(0, entry.length() - 6)));
            }
        }
        return names;
    }
}
