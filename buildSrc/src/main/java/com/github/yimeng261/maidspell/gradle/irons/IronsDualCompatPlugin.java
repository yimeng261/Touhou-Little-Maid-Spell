package com.github.yimeng261.maidspell.gradle.irons;

import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.file.Directory;
import org.gradle.api.plugins.JavaPlugin;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.SourceSet;
import org.gradle.api.tasks.SourceSetContainer;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.api.tasks.bundling.Jar;
import org.gradle.language.base.plugins.LifecycleBasePlugin;

import java.util.List;

/** 配置铁魔法 3.x / 4.x 单包双版本兼容所需的 iss4 源集、共享源码生成任务与字节码隔离校验任务。 */
public final class IronsDualCompatPlugin implements Plugin<Project> {
    public static final String EXTENSION_NAME = "ironsDualCompat";
    public static final String ISS4_API_CONFIGURATION = "iss4Api";
    public static final String ISS4_SOURCE_SET = "iss4";
    public static final String GENERATE_TASK_NAME = "generateIss4Shared";
    public static final String VERIFY_TASK_NAME = "verifyIronsIsolation";

    @Override
    public void apply(Project project) {
        IronsDualCompatExtension extension = project.getExtensions().create(EXTENSION_NAME, IronsDualCompatExtension.class);
        configureConventions(project, extension);

        project.getPlugins().withType(JavaPlugin.class, javaPlugin -> configureJavaProject(project, extension));
    }

    private static void configureConventions(Project project, IronsDualCompatExtension extension) {
        extension.getMainSourceDir().convention(project.getLayout().getProjectDirectory().dir("src/main/java"));
        extension.getIss4SourceDir().convention(project.getLayout().getProjectDirectory().dir("src/iss4/java"));
        extension.getGeneratedSourceDir().convention(project.getLayout().getBuildDirectory().dir("generated/sources/iss4"));
        extension.getLegacyApiPrefixes().convention(List.of(
                "io/redspace/ironsspellbooks/api/",
                "io/redspace/ironsspellbooks/capabilities/magic/SyncedSpellData"
        ));
        extension.getModernApiPrefixes().convention(List.of(
                "io/redspace/skillcasting/"
        ));
        extension.getBridgeForbiddenPrefixes().convention(List.of(
                "io/redspace/ironsspellbooks/",
                "io/redspace/skillcasting/"
        ));
        extension.getVerificationReportFile().convention(
                project.getLayout().getBuildDirectory().file("reports/irons-isolation/verification.txt")
        );
    }

    private static void configureJavaProject(Project project, IronsDualCompatExtension extension) {
        Configuration iss4Api = project.getConfigurations().create(ISS4_API_CONFIGURATION, config -> {
            config.setDescription("铁魔法 4.x 与 Skillcasting 的独立编译类路径。");
            config.setCanBeConsumed(false);
            config.setCanBeResolved(true);
        });

        SourceSetContainer sourceSets = project.getExtensions().getByType(SourceSetContainer.class);
        SourceSet main = sourceSets.getByName(SourceSet.MAIN_SOURCE_SET_NAME);
        SourceSet iss4 = sourceSets.create(ISS4_SOURCE_SET, ss -> ss.setCompileClasspath(
                main.getOutput()
                        .plus(iss4Api)
                        .plus(main.getCompileClasspath().filter(file -> !file.getName().startsWith("irons_spellbooks-")))
        ));

        Provider<Directory> mainPackageDir = extension.getMainSourceDir()
                .zip(extension.getRootPackage(), (dir, pkg) -> dir.dir(GenerateIss4SharedSourcesTask.normalizePath(pkg)));
        Provider<Directory> overridePackageDir = extension.getIss4SourceDir()
                .zip(extension.getRootPackage(), (dir, pkg) -> dir.dir(GenerateIss4SharedSourcesTask.normalizePath(pkg)));

        TaskProvider<GenerateIss4SharedSourcesTask> generateTask = project.getTasks().register(
                GENERATE_TASK_NAME,
                GenerateIss4SharedSourcesTask.class,
                task -> {
                    task.setGroup(LifecycleBasePlugin.BUILD_GROUP);
                    task.setDescription("将主源集中共享的铁魔法源码按命名空间映射生成到 iss4 源集。");
                    task.getMainPackageDir().set(mainPackageDir);
                    task.getOverridePackageDir().set(overridePackageDir);
                    task.getMainSharedSources().from(mainPackageDir.zip(extension.getPackageMappings(), (dir, mappings) ->
                            dir.getAsFileTree().matching(pattern -> {
                                for (String legacySubpkg : mappings.keySet()) {
                                    pattern.include(GenerateIss4SharedSourcesTask.normalizePath(legacySubpkg) + "/**/*.java");
                                }
                            })
                    ));
                    task.getOverrideSources().from(overridePackageDir.map(dir ->
                            dir.getAsFileTree().matching(pattern -> pattern.include("**/*.java"))
                    ));
                    task.getRootPackage().set(extension.getRootPackage());
                    task.getPackageMappings().set(extension.getPackageMappings());
                    task.getExcludedFiles().set(extension.getExcludedFiles());
                    task.getSourceReplacements().set(extension.getSourceReplacements());
                    task.getOutputDirectory().set(extension.getGeneratedSourceDir());
                }
        );

        iss4.getJava().srcDir(generateTask.flatMap(GenerateIss4SharedSourcesTask::getOutputDirectory));

        TaskProvider<Jar> jarTask = project.getTasks().named(JavaPlugin.JAR_TASK_NAME, Jar.class);
        jarTask.configure(jar -> jar.from(iss4.getOutput()));

        project.getTasks().withType(Jar.class)
                .matching(task -> "sourcesJar".equals(task.getName()))
                .configureEach(sourcesJar -> sourcesJar.from(iss4.getAllSource()));

        TaskProvider<VerifyIronsIsolationTask> verifyTask = project.getTasks().register(
                VERIFY_TASK_NAME,
                VerifyIronsIsolationTask.class,
                task -> {
                    task.setGroup(LifecycleBasePlugin.VERIFICATION_GROUP);
                    task.setDescription("检查成品 JAR 中铁魔法 3.x 与 4.x 适配层的字节码隔离。");
                    task.getJarFile().set(jarTask.flatMap(Jar::getArchiveFile));
                    task.getRootPackage().set(extension.getRootPackage());
                    task.getPackageMappings().set(extension.getPackageMappings());
                    task.getBridgeClass().set(extension.getBridgeClass());
                    task.getExtraLegacyClasses().set(extension.getExtraLegacyClasses());
                    task.getLegacyApiPrefixes().set(extension.getLegacyApiPrefixes());
                    task.getModernApiPrefixes().set(extension.getModernApiPrefixes());
                    task.getBridgeForbiddenPrefixes().set(extension.getBridgeForbiddenPrefixes());
                    task.getReportFile().set(extension.getVerificationReportFile());
                }
        );

        project.getTasks().named(LifecycleBasePlugin.CHECK_TASK_NAME, check -> check.dependsOn(verifyTask));
    }
}
