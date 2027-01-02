package com.github.yimeng261.maidspell.gradle.irons;

import org.gradle.api.Project;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GenerateIss4SharedSourcesTaskTest {
    @Test
    void generatesRemappedSharedSourcesRespectingOverridesExclusionsAndStaleCleanup(@TempDir Path tempDir) throws IOException {
        Path mainPkg = tempDir.resolve("src/main/java/com/example/mod");
        Path iss4Pkg = tempDir.resolve("src/iss4/java/com/example/mod");
        Path outputDir = tempDir.resolve("build/generated/sources/iss4");

        write(mainPkg.resolve("compat/irons_spellbooks/SharedHelper.java"), """
                package com.example.mod.compat.irons_spellbooks;
                import io.redspace.ironsspellbooks.api.util.Utils;
                public class SharedHelper {}
                """);
        write(mainPkg.resolve("compat/irons_spellbooks/Overridden.java"), """
                package com.example.mod.compat.irons_spellbooks;
                public class Overridden {}
                """);
        write(mainPkg.resolve("compat/irons_spellbooks/ExcludedOnly3x.java"), """
                package com.example.mod.compat.irons_spellbooks;
                public class ExcludedOnly3x {}
                """);
        write(iss4Pkg.resolve("compat/iss4/Overridden.java"), """
                package com.example.mod.compat.iss4;
                public class Overridden {}
                """);
        // 预先写入一个过期产物，验证任务执行时会被清理
        Path staleFile = outputDir.resolve("com/example/mod/compat/iss4/StaleFile.java");
        write(staleFile, "// stale");

        Project project = ProjectBuilder.builder().withProjectDir(tempDir.toFile()).build();
        GenerateIss4SharedSourcesTask task = project.getTasks()
                .register("generateIss4Shared", GenerateIss4SharedSourcesTask.class)
                .get();

        Map<String, String> packageMappings = new LinkedHashMap<>();
        packageMappings.put("compat/irons_spellbooks", "compat/iss4");
        Map<String, String> replacements = new LinkedHashMap<>();
        replacements.put("mod.compat.irons_spellbooks", "mod.compat.iss4");
        replacements.put("io.redspace.ironsspellbooks.api.util.Utils", "io.redspace.ironsspellbooks.util.Utils");

        task.getRootPackage().set("com/example/mod");
        task.getMainPackageDir().set(mainPkg.toFile());
        task.getOverridePackageDir().set(iss4Pkg.toFile());
        task.getMainSharedSources().from(project.fileTree(mainPkg.toFile(), t -> t.include("compat/irons_spellbooks/**/*.java")));
        task.getOverrideSources().from(project.fileTree(iss4Pkg.toFile(), t -> t.include("**/*.java")));
        task.getPackageMappings().set(packageMappings);
        task.getExcludedFiles().set(Set.of("compat/irons_spellbooks/ExcludedOnly3x.java"));
        task.getSourceReplacements().set(replacements);
        task.getOutputDirectory().set(outputDir.toFile());

        task.generate();

        Path generated = outputDir.resolve("com/example/mod/compat/iss4/SharedHelper.java");
        assertTrue(Files.exists(generated));
        assertFalse(Files.exists(outputDir.resolve("com/example/mod/compat/iss4/Overridden.java")));
        assertFalse(Files.exists(outputDir.resolve("com/example/mod/compat/iss4/ExcludedOnly3x.java")));
        assertFalse(Files.exists(staleFile));

        String content = Files.readString(generated, StandardCharsets.UTF_8);
        assertEquals("""
                package com.example.mod.compat.iss4;
                import io.redspace.ironsspellbooks.util.Utils;
                public class SharedHelper {}
                """, content);
    }

    private static void write(Path path, String content) throws IOException {
        Files.createDirectories(path.getParent());
        Files.writeString(path, content, StandardCharsets.UTF_8);
    }
}
