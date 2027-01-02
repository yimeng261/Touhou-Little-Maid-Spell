package com.github.yimeng261.maidspell.gradle.irons;

import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.MapProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.provider.SetProperty;

/** 铁魔法 3.x / 4.x 单包双版本兼容插件的配置扩展。 */
public abstract class IronsDualCompatExtension {
    /** 模组根包路径（斜杠分隔），例如 com/github/yimeng261/maidspell。 */
    public abstract Property<String> getRootPackage();

    /** 主源集 Java 根目录，默认 src/main/java。 */
    public abstract DirectoryProperty getMainSourceDir();

    /** 铁魔法 4.x 专有源集 Java 根目录，默认 src/iss4/java。 */
    public abstract DirectoryProperty getIss4SourceDir();

    /** 共享源码生成目录，默认 build/generated/sources/iss4。 */
    public abstract DirectoryProperty getGeneratedSourceDir();

    /** 3.x 子包前缀到 4.x 子包前缀的映射（相对 rootPackage）。 */
    public abstract MapProperty<String, String> getPackageMappings();

    /** 不参与向 4.x 生成的 3.x 专有文件列表（相对 rootPackage）。 */
    public abstract SetProperty<String> getExcludedFiles();

    /** 生成 4.x 共享源码时按顺序应用的文本替换规则。 */
    public abstract MapProperty<String, String> getSourceReplacements();

    /** 运行期反射桥接类（相对 rootPackage），不得直接引用任一代铁魔法或 Skillcasting 类型。 */
    public abstract Property<String> getBridgeClass();

    /** 位于 3.x 子包之外但仍归属 3.x 专有的类（相对 rootPackage）。 */
    public abstract SetProperty<String> getExtraLegacyClasses();

    /** 仅 3.x 存在的外部 API 前缀或类名（JVM 内部名格式）。 */
    public abstract SetProperty<String> getLegacyApiPrefixes();

    /** 仅 4.x 存在的外部 API 前缀或类名（JVM 内部名格式）。 */
    public abstract SetProperty<String> getModernApiPrefixes();

    /** 桥接类禁止引用的外部 API 前缀或类名（JVM 内部名格式）。 */
    public abstract SetProperty<String> getBridgeForbiddenPrefixes();

    /** 字节码隔离检查报告输出文件。 */
    public abstract RegularFileProperty getVerificationReportFile();
}
