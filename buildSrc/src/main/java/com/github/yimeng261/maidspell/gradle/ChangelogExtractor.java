package com.github.yimeng261.maidspell.gradle;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/** 从 CHANGELOG.md 提取指定版本的发布说明。 */
public final class ChangelogExtractor {
    private ChangelogExtractor() {
    }

    public static String extract(File changelogFile, String version) {
        if (changelogFile == null || !changelogFile.isFile()) {
            return version;
        }
        List<String> lines;
        try {
            lines = Files.readAllLines(changelogFile.toPath(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("读取更新日志失败: " + changelogFile, e);
        }

        // 更新日志的标题不带游戏版本后缀
        int plusIndex = version.indexOf('+');
        String baseVersion = plusIndex >= 0 ? version.substring(0, plusIndex) : version;
        String header = "## " + baseVersion;
        boolean inSection = false;
        StringBuilder content = new StringBuilder();
        for (String line : lines) {
            String trimmed = line.trim();
            if (!inSection) {
                if (trimmed.equals(header)) {
                    inSection = true;
                }
                continue;
            }
            if (trimmed.equals("---")) {
                break;
            }
            content.append(line).append('\n');
        }
        String extracted = content.toString().trim();
        return extracted.isEmpty() ? version : extracted;
    }
}
