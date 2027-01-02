package com.github.yimeng261.maidspell.gradle.irons;

import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.MapProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.provider.SetProperty;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** 检查成品 JAR 中铁魔法 3.x 与 4.x 适配层的字节码引用隔离，并输出可缓存的验证报告。 */
@CacheableTask
public abstract class VerifyIronsIsolationTask extends DefaultTask {
    @InputFile
    @PathSensitive(PathSensitivity.NONE)
    public abstract RegularFileProperty getJarFile();

    @Input
    public abstract Property<String> getRootPackage();

    @Input
    public abstract MapProperty<String, String> getPackageMappings();

    @Input
    public abstract Property<String> getBridgeClass();

    @Input
    public abstract SetProperty<String> getExtraLegacyClasses();

    @Input
    public abstract SetProperty<String> getLegacyApiPrefixes();

    @Input
    public abstract SetProperty<String> getModernApiPrefixes();

    @Input
    public abstract SetProperty<String> getBridgeForbiddenPrefixes();

    @OutputFile
    public abstract RegularFileProperty getReportFile();

    @TaskAction
    public void verify() {
        IronsIsolationAnalyzer.Config config = new IronsIsolationAnalyzer.Config(
                getRootPackage().get(),
                getPackageMappings().get(),
                getBridgeClass().get(),
                getExtraLegacyClasses().get(),
                getLegacyApiPrefixes().get(),
                getModernApiPrefixes().get(),
                getBridgeForbiddenPrefixes().get()
        );

        Path jarPath = getJarFile().get().getAsFile().toPath();
        IronsIsolationAnalyzer.Report report;
        try {
            report = IronsIsolationAnalyzer.analyzeJar(jarPath, config);
        } catch (IOException e) {
            throw new UncheckedIOException("读取成品 JAR 失败: " + jarPath, e);
        }

        Path reportPath = getReportFile().get().getAsFile().toPath();
        try {
            Files.createDirectories(reportPath.getParent());
            Files.writeString(reportPath, report.formatSummary(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("写入隔离检查报告失败: " + reportPath, e);
        }

        if (!report.isClean()) {
            throw new GradleException("铁魔法 3.x / 4.x 字节码隔离检查失败（共 " + report.violations().size()
                    + " 处违规）：\n" + String.join("\n", report.violations()));
        }

        getLogger().lifecycle("铁魔法字节码隔离检查通过：共检查 {} 个类（modern={}, legacy={}, bridge={}）",
                report.totalClasses(), report.modernClasses(), report.legacyClasses(), report.bridgeClasses());
    }
}
