package com.github.yimeng261.maidspell.gradle.irons;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IronsIsolationAnalyzerTest {
    private static final String ROOT = "com/github/yimeng261/maidspell";

    private static IronsIsolationAnalyzer.Config defaultConfig() {
        Map<String, String> mappings = new LinkedHashMap<>();
        mappings.put("compat/irons_spellbooks", "compat/iss4");
        mappings.put("mixin/iss", "mixin/iss4");
        return new IronsIsolationAnalyzer.Config(
                ROOT,
                mappings,
                "compat/irons_spellbooks/Iss4Access",
                Set.of("client/spell/CastingAnimateStateAccessor"),
                Set.of("io/redspace/ironsspellbooks/api/", "io/redspace/ironsspellbooks/capabilities/magic/SyncedSpellData"),
                Set.of("io/redspace/skillcasting/"),
                Set.of("io/redspace/ironsspellbooks/", "io/redspace/skillcasting/")
        );
    }

    @Test
    void acceptsProperlyIsolatedJar(@TempDir Path tempDir) throws IOException {
        Path jar = writeJar(tempDir.resolve("clean.jar"), Map.of(
                ROOT + "/compat/irons_spellbooks/Iss4Access",
                classWithStringConstant(ROOT + "/compat/irons_spellbooks/Iss4Access",
                        "com.github.yimeng261.maidspell.compat.iss4.ModernAccess"),
                ROOT + "/compat/iss4/ModernAccess",
                classImplementing(ROOT + "/compat/iss4/ModernAccess",
                        ROOT + "/compat/irons_spellbooks/Iss4Access",
                        "io/redspace/skillcasting/registry/SkillcastingRegistries"),
                ROOT + "/compat/irons_spellbooks/LegacyHelper",
                classWithFieldType(ROOT + "/compat/irons_spellbooks/LegacyHelper",
                        "Lio/redspace/ironsspellbooks/api/magic/MagicData;"),
                ROOT + "/MainEntry",
                classWithFieldType(ROOT + "/MainEntry",
                        "L" + ROOT + "/compat/irons_spellbooks/LegacyHelper;")
        ));

        IronsIsolationAnalyzer.Report report = IronsIsolationAnalyzer.analyzeJar(jar, defaultConfig());
        assertTrue(report.isClean(), () -> "预期通过但出现违规: " + report.violations());
    }

    @Test
    void detectsCrossGenerationAndBridgeViolations(@TempDir Path tempDir) throws IOException {
        Path jar = writeJar(tempDir.resolve("broken.jar"), Map.of(
                ROOT + "/compat/irons_spellbooks/Iss4Access",
                classWithFieldType(ROOT + "/compat/irons_spellbooks/Iss4Access",
                        "Lio/redspace/ironsspellbooks/spells/AbstractSpell;"),
                ROOT + "/spell/MainUsingLegacyApi",
                classWithFieldType(ROOT + "/spell/MainUsingLegacyApi",
                        "Lio/redspace/ironsspellbooks/api/magic/MagicData;"),
                ROOT + "/compat/iss4/BadModernReferencingMainLegacy",
                classWithFieldType(ROOT + "/compat/iss4/BadModernReferencingMainLegacy",
                        "L" + ROOT + "/spell/MainUsingLegacyApi;"),
                ROOT + "/compat/iss4/BadModernReferencingLegacyApi",
                classWithFieldType(ROOT + "/compat/iss4/BadModernReferencingLegacyApi",
                        "Lio/redspace/ironsspellbooks/capabilities/magic/SyncedSpellData;"),
                ROOT + "/MainReferencingSkillcasting",
                classWithFieldType(ROOT + "/MainReferencingSkillcasting",
                        "Lio/redspace/skillcasting/cast/CastContext;")
        ));

        IronsIsolationAnalyzer.Report report = IronsIsolationAnalyzer.analyzeJar(jar, defaultConfig());
        assertFalse(report.isClean());
        assertTrue(report.violations().stream().anyMatch(v -> v.startsWith("[bridge->irons]")), report::formatSummary);
        assertTrue(report.violations().stream().anyMatch(v -> v.startsWith("[modern->legacy-class]")), report::formatSummary);
        assertTrue(report.violations().stream().anyMatch(v -> v.startsWith("[modern->legacy-api]")), report::formatSummary);
        assertTrue(report.violations().stream().anyMatch(v -> v.startsWith("[main->modern-api]")), report::formatSummary);
    }

    @Test
    void detectsMixinAnnotationDescriptorViolations(@TempDir Path tempDir) throws IOException {
        Path jar = writeJar(tempDir.resolve("mixin.jar"), Map.of(
                ROOT + "/mixin/iss4/BadModernMixin",
                mixinClassWithInjectDescriptor(
                        ROOT + "/mixin/iss4/BadModernMixin",
                        "preCast(Lio/redspace/ironsspellbooks/api/magic/MagicData;)V"
                ),
                ROOT + "/mixin/BadMainMixin",
                mixinClassWithStringTarget(
                        ROOT + "/mixin/BadMainMixin",
                        "io.redspace.skillcasting.cast.CastContext"
                )
        ));

        IronsIsolationAnalyzer.Report report = IronsIsolationAnalyzer.analyzeJar(jar, defaultConfig());
        assertFalse(report.isClean());
        assertTrue(report.violations().stream().anyMatch(v -> v.contains("BadModernMixin") && v.contains("[modern->legacy-api]")),
                report::formatSummary);
        assertTrue(report.violations().stream().anyMatch(v -> v.contains("BadMainMixin") && v.contains("[main->modern-api]")),
                report::formatSummary);
    }

    private static Path writeJar(Path path, Map<String, byte[]> classes) throws IOException {
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(path))) {
            for (Map.Entry<String, byte[]> entry : classes.entrySet()) {
                zos.putNextEntry(new ZipEntry(entry.getKey() + ".class"));
                zos.write(entry.getValue());
                zos.closeEntry();
            }
        }
        return path;
    }

    private static byte[] classWithFieldType(String internalName, String fieldDescriptor) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, internalName, null, "java/lang/Object", null);
        cw.visitField(Opcodes.ACC_PRIVATE, "ref", fieldDescriptor, null, null).visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] classImplementing(String internalName, String iface, String referencedType) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, internalName, null, "java/lang/Object", new String[]{iface});
        cw.visitField(Opcodes.ACC_PRIVATE, "ref", "L" + referencedType + ";", null, null).visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] classWithStringConstant(String internalName, String constant) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, internalName, null, "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "name", "()Ljava/lang/String;", null, null);
        mv.visitCode();
        mv.visitLdcInsn(constant);
        mv.visitInsn(Opcodes.ARETURN);
        mv.visitMaxs(1, 0);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] mixinClassWithInjectDescriptor(String internalName, String methodTarget) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, internalName, null, "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PRIVATE, "hook", "()V", null, null);
        AnnotationVisitor av = mv.visitAnnotation("Lorg/spongepowered/asm/mixin/injection/Inject;", false);
        AnnotationVisitor methodArray = av.visitArray("method");
        methodArray.visit(null, methodTarget);
        methodArray.visitEnd();
        av.visitEnd();
        mv.visitCode();
        mv.visitInsn(Opcodes.RETURN);
        mv.visitMaxs(0, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] mixinClassWithStringTarget(String internalName, String dottedTarget) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, internalName, null, "java/lang/Object", null);
        AnnotationVisitor av = cw.visitAnnotation("Lorg/spongepowered/asm/mixin/Mixin;", false);
        AnnotationVisitor targets = av.visitArray("targets");
        targets.visit(null, dottedTarget);
        targets.visitEnd();
        av.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }
}
