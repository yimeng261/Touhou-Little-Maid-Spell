package com.github.yimeng261.maidspell.gradle.irons;

import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.FileSystemOperations;
import org.gradle.api.provider.MapProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.provider.SetProperty;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.IgnoreEmptyDirectories;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;

import javax.inject.Inject;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 将主源集中跨版本共享的铁魔法源码按命名空间与 API 映射生成到 iss4 源集。 */
@CacheableTask
public abstract class GenerateIss4SharedSourcesTask extends DefaultTask {
    @Internal
    public abstract DirectoryProperty getMainPackageDir();

    @Internal
    public abstract DirectoryProperty getOverridePackageDir();

    @InputFiles
    @IgnoreEmptyDirectories
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getMainSharedSources();

    @InputFiles
    @IgnoreEmptyDirectories
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getOverrideSources();

    @Input
    public abstract Property<String> getRootPackage();

    @Input
    public abstract MapProperty<String, String> getPackageMappings();

    @Input
    public abstract SetProperty<String> getExcludedFiles();

    @Input
    public abstract MapProperty<String, String> getSourceReplacements();

    @OutputDirectory
    public abstract DirectoryProperty getOutputDirectory();

    @Inject
    protected abstract FileSystemOperations getFileSystemOperations();

    @TaskAction
    public void generate() {
        String rootPkg = normalizePath(getRootPackage().get());
        Map<String, String> legacyToModern = normalizeMappings(getPackageMappings().get());
        Map<String, String> modernToLegacy = reverseMappings(legacyToModern);

        Path mainPkgRoot = getMainPackageDir().get().getAsFile().toPath();
        Path overridePkgRoot = getOverridePackageDir().get().getAsFile().toPath();
        Path outputRoot = getOutputDirectory().get().getAsFile().toPath();

        Set<String> excluded = new HashSet<>();
        for (String path : getExcludedFiles().get()) {
            excluded.add(normalizePath(path));
        }

        Set<String> overriddenLegacyPaths = collectOverriddenLegacyPaths(overridePkgRoot, modernToLegacy);
        Map<String, String> replacements = getSourceReplacements().get();

        getFileSystemOperations().delete(spec -> spec.delete(outputRoot.toFile()));
        try {
            Files.createDirectories(outputRoot);
        } catch (IOException e) {
            throw new UncheckedIOException("创建 iss4 共享源码输出目录失败: " + outputRoot, e);
        }

        List<File> sortedSources = getMainSharedSources().getFiles().stream()
                .filter(File::isFile)
                .sorted(Comparator.comparing(f -> relativeUnixPath(mainPkgRoot, f.toPath())))
                .toList();

        int generatedCount = 0;
        for (File sourceFile : sortedSources) {
            String relativePath = relativeUnixPath(mainPkgRoot, sourceFile.toPath());
            if (excluded.contains(relativePath) || overriddenLegacyPaths.contains(relativePath)) {
                continue;
            }
            String mappedRelative = remapPrefix(relativePath, legacyToModern);
            if (mappedRelative == null) {
                throw new GradleException("共享源码未匹配任何 packageMappings 前缀: " + relativePath);
            }
            Path targetFile = outputRoot.resolve(rootPkg).resolve(mappedRelative);
            try {
                String content = Files.readString(sourceFile.toPath(), StandardCharsets.UTF_8);
                String rewritten = applyReplacements(content, replacements);
                Files.createDirectories(targetFile.getParent());
                Files.writeString(targetFile, rewritten, StandardCharsets.UTF_8);
                generatedCount++;
            } catch (IOException e) {
                throw new UncheckedIOException("生成 iss4 共享源码失败: " + relativePath, e);
            }
        }

        getLogger().info("已生成 {} 个 iss4 共享源码文件到 {}", generatedCount, outputRoot);
    }

    private Set<String> collectOverriddenLegacyPaths(Path overridePkgRoot, Map<String, String> modernToLegacy) {
        Set<String> overridden = new HashSet<>();
        for (File overrideFile : getOverrideSources().getFiles()) {
            if (!overrideFile.isFile()) {
                continue;
            }
            String modernRelative = relativeUnixPath(overridePkgRoot, overrideFile.toPath());
            String legacyRelative = remapPrefix(modernRelative, modernToLegacy);
            if (legacyRelative != null) {
                overridden.add(legacyRelative);
            }
        }
        return overridden;
    }

    static String applyReplacements(String content, Map<String, String> replacements) {
        String current = content;
        for (Map.Entry<String, String> entry : replacements.entrySet()) {
            current = current.replace(entry.getKey(), entry.getValue());
        }
        return current;
    }

    static Map<String, String> normalizeMappings(Map<String, String> raw) {
        Map<String, String> normalized = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : raw.entrySet()) {
            normalized.put(ensureTrailingSlash(normalizePath(entry.getKey())),
                    ensureTrailingSlash(normalizePath(entry.getValue())));
        }
        return normalized;
    }

    static Map<String, String> reverseMappings(Map<String, String> legacyToModern) {
        Map<String, String> reversed = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : legacyToModern.entrySet()) {
            reversed.put(entry.getValue(), entry.getKey());
        }
        return reversed;
    }

    static String remapPrefix(String relativePath, Map<String, String> prefixMap) {
        for (Map.Entry<String, String> entry : prefixMap.entrySet()) {
            if (relativePath.startsWith(entry.getKey())) {
                return entry.getValue() + relativePath.substring(entry.getKey().length());
            }
        }
        return null;
    }

    static String normalizePath(String path) {
        String unix = path.replace('\\', '/');
        while (unix.startsWith("/")) {
            unix = unix.substring(1);
        }
        while (unix.endsWith("/")) {
            unix = unix.substring(0, unix.length() - 1);
        }
        return unix;
    }

    private static String ensureTrailingSlash(String prefix) {
        return prefix.endsWith("/") ? prefix : prefix + "/";
    }

    private static String relativeUnixPath(Path root, Path file) {
        return root.relativize(file).toString().replace('\\', '/');
    }
}
