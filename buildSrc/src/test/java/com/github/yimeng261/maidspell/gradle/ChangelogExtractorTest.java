package com.github.yimeng261.maidspell.gradle;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChangelogExtractorTest {
    @Test
    void extractsTargetVersionSection(@TempDir Path tempDir) throws IOException {
        Path changelog = tempDir.resolve("CHANGELOG.md");
        Files.writeString(changelog, """
                ## 1.9.4-neoforge
                
                - 新增铁魔法 4.0 兼容
                - 修复若干问题
                
                ---
                
                ## 1.9.2-neoforge
                
                - 旧版本内容
                """, StandardCharsets.UTF_8);

        assertEquals("- 新增铁魔法 4.0 兼容\n- 修复若干问题",
                ChangelogExtractor.extract(changelog.toFile(), "1.9.4-neoforge"));
        assertEquals("- 新增铁魔法 4.0 兼容\n- 修复若干问题",
                ChangelogExtractor.extract(changelog.toFile(), "1.9.4-neoforge+mc1.21.1"));
        assertEquals("9.9.9-neoforge",
                ChangelogExtractor.extract(changelog.toFile(), "9.9.9-neoforge"));
    }

    @Test
    void fallsBackToVersionWhenFileMissing(@TempDir Path tempDir) {
        assertEquals("1.9.4-neoforge",
                ChangelogExtractor.extract(tempDir.resolve("missing.md").toFile(), "1.9.4-neoforge"));
    }
}
