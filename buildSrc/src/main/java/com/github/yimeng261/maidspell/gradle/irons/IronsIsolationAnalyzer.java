package com.github.yimeng261.maidspell.gradle.irons;

import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.TypePath;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** 基于 ASM 字节码分析检查成品 JAR 中铁魔法 3.x 与 4.x 适配层的类引用隔离。 */
public final class IronsIsolationAnalyzer {
    private static final String MIXIN_ANNOTATION_PREFIX = "Lorg/spongepowered/asm/mixin/";
    private static final String MIXIN_ANNOTATION = "Lorg/spongepowered/asm/mixin/Mixin;";
    private static final Pattern DESCRIPTOR_CLASS_PATTERN = Pattern.compile("L([A-Za-z0-9_/$]+);");
    private static final Pattern INTERNAL_NAME_PATTERN = Pattern.compile("([a-z][A-Za-z0-9_]*(?:/[A-Za-z0-9_$]+)+)");

    public record Config(
            String rootPackage,
            Map<String, String> packageMappings,
            String bridgeClass,
            Set<String> extraLegacyClasses,
            Set<String> legacyApiPrefixes,
            Set<String> modernApiPrefixes,
            Set<String> bridgeForbiddenPrefixes
    ) {
    }

    public record Report(
            int totalClasses,
            int modernClasses,
            int legacyClasses,
            int bridgeClasses,
            List<String> violations
    ) {
        public boolean isClean() {
            return violations.isEmpty();
        }

        public String formatSummary() {
            StringBuilder sb = new StringBuilder();
            sb.append("status=").append(isClean() ? "PASSED" : "FAILED").append('\n');
            sb.append("totalClasses=").append(totalClasses).append('\n');
            sb.append("modernClasses=").append(modernClasses).append('\n');
            sb.append("legacyClasses=").append(legacyClasses).append('\n');
            sb.append("bridgeClasses=").append(bridgeClasses).append('\n');
            sb.append("violations=").append(violations.size()).append('\n');
            for (String violation : violations) {
                sb.append("  - ").append(violation).append('\n');
            }
            return sb.toString();
        }
    }

    private IronsIsolationAnalyzer() {
    }

    public static Report analyzeJar(Path jarPath, Config config) throws IOException {
        String rootPrefix = normalizePrefix(config.rootPackage());
        Map<String, Set<String>> classReferences = new TreeMap<>();

        try (ZipFile zip = new ZipFile(jarPath.toFile())) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String entryName = entry.getName();
                if (!entry.isDirectory() && entryName.startsWith(rootPrefix) && entryName.endsWith(".class")) {
                    String internalName = entryName.substring(0, entryName.length() - ".class".length());
                    try (InputStream in = zip.getInputStream(entry)) {
                        classReferences.put(internalName, collectReferencedTypes(in.readAllBytes(), internalName));
                    }
                }
            }
        }
        return analyzeClasses(classReferences, config);
    }

    public static Report analyzeClasses(Map<String, Set<String>> classReferences, Config config) {
        String rootPrefix = normalizePrefix(config.rootPackage());
        Set<String> legacyPackagePrefixes = new LinkedHashSet<>();
        Set<String> modernPackagePrefixes = new LinkedHashSet<>();
        for (Map.Entry<String, String> entry : config.packageMappings().entrySet()) {
            legacyPackagePrefixes.add(rootPrefix + normalizePrefix(entry.getKey()));
            modernPackagePrefixes.add(rootPrefix + normalizePrefix(entry.getValue()));
        }

        String bridgeFullName = rootPrefix + normalizeClassName(config.bridgeClass());
        Set<String> extraLegacyFullNames = new LinkedHashSet<>();
        for (String extra : config.extraLegacyClasses()) {
            extraLegacyFullNames.add(rootPrefix + normalizeClassName(extra));
        }

        Set<String> modernClasses = new TreeSet<>();
        Set<String> bridgeClasses = new TreeSet<>();
        Set<String> legacyClasses = new TreeSet<>();

        for (Map.Entry<String, Set<String>> entry : classReferences.entrySet()) {
            String className = entry.getKey();
            Set<String> refs = entry.getValue();
            if (matchesAnyPrefix(className, modernPackagePrefixes)) {
                modernClasses.add(className);
            } else if (matchesClassOrNested(className, bridgeFullName)) {
                bridgeClasses.add(className);
            } else if (matchesAnyPrefix(className, legacyPackagePrefixes)
                    || matchesAnyClassOrNested(className, extraLegacyFullNames)
                    || referencesAny(refs, config.legacyApiPrefixes())) {
                legacyClasses.add(className);
            }
        }

        Set<String> violations = new TreeSet<>();
        for (Map.Entry<String, Set<String>> entry : classReferences.entrySet()) {
            String className = entry.getKey();
            Set<String> refs = entry.getValue();

            if (modernClasses.contains(className)) {
                for (String ref : refs) {
                    if (matchesAnyRule(ref, config.legacyApiPrefixes())) {
                        violations.add("[modern->legacy-api] " + className + " -> " + ref);
                    } else if (legacyClasses.contains(ref)) {
                        violations.add("[modern->legacy-class] " + className + " -> " + ref);
                    }
                }
            } else {
                for (String ref : refs) {
                    if (matchesAnyRule(ref, config.modernApiPrefixes())) {
                        violations.add("[main->modern-api] " + className + " -> " + ref);
                    } else if (modernClasses.contains(ref) || matchesAnyPrefix(ref, modernPackagePrefixes)) {
                        violations.add("[main->modern-class] " + className + " -> " + ref);
                    }
                }
            }

            if (bridgeClasses.contains(className)) {
                for (String ref : refs) {
                    if (matchesAnyRule(ref, config.bridgeForbiddenPrefixes())) {
                        violations.add("[bridge->irons] " + className + " -> " + ref);
                    }
                }
            }
        }

        return new Report(
                classReferences.size(),
                modernClasses.size(),
                legacyClasses.size(),
                bridgeClasses.size(),
                Collections.unmodifiableList(new ArrayList<>(violations))
        );
    }

    public static Set<String> collectReferencedTypes(byte[] bytecode, String selfInternalName) {
        Set<String> references = new TreeSet<>();
        Remapper collector = new Remapper() {
            @Override
            public String map(String internalName) {
                if (internalName != null && !internalName.equals(selfInternalName)) {
                    references.add(internalName);
                }
                return internalName;
            }
        };
        ClassReader reader = new ClassReader(bytecode);
        ClassVisitor mixinScanner = new MixinAnnotationReferenceVisitor(references, selfInternalName);
        reader.accept(new ClassRemapper(mixinScanner, collector), 0);
        return references;
    }

    private static boolean referencesAny(Set<String> refs, Set<String> rules) {
        for (String ref : refs) {
            if (matchesAnyRule(ref, rules)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesAnyRule(String internalName, Set<String> rules) {
        for (String rule : rules) {
            if (rule.endsWith("/")) {
                if (internalName.startsWith(rule)) {
                    return true;
                }
            } else if (matchesClassOrNested(internalName, rule)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesAnyPrefix(String internalName, Set<String> prefixes) {
        for (String prefix : prefixes) {
            if (internalName.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesAnyClassOrNested(String internalName, Set<String> targetClasses) {
        for (String target : targetClasses) {
            if (matchesClassOrNested(internalName, target)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesClassOrNested(String internalName, String targetClass) {
        return internalName.equals(targetClass) || internalName.startsWith(targetClass + "$");
    }

    private static String normalizePrefix(String path) {
        String normalized = normalizeClassName(path);
        return normalized.isEmpty() ? "" : normalized + "/";
    }

    private static String normalizeClassName(String path) {
        String unix = path.replace('\\', '/').replace('.', '/');
        while (unix.startsWith("/")) {
            unix = unix.substring(1);
        }
        while (unix.endsWith("/")) {
            unix = unix.substring(0, unix.length() - 1);
        }
        return unix;
    }

    /** 提取 Mixin 注解字符串参数（如 @Mixin(targets=...) 与 @Inject(method=...)）中引用的类型名。 */
    private static final class MixinAnnotationReferenceVisitor extends ClassVisitor {
        private final Set<String> references;
        private final String selfInternalName;

        private MixinAnnotationReferenceVisitor(Set<String> references, String selfInternalName) {
            super(Opcodes.ASM9);
            this.references = references;
            this.selfInternalName = selfInternalName;
        }

        @Override
        public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
            return createAnnotationScanner(descriptor);
        }

        @Override
        public AnnotationVisitor visitTypeAnnotation(int typeRef, TypePath typePath, String descriptor, boolean visible) {
            return createAnnotationScanner(descriptor);
        }

        @Override
        public FieldVisitor visitField(int access, String name, String descriptor, String signature, Object value) {
            return new FieldVisitor(Opcodes.ASM9) {
                @Override
                public AnnotationVisitor visitAnnotation(String desc, boolean visible) {
                    return createAnnotationScanner(desc);
                }
            };
        }

        @Override
        public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
            return new MethodVisitor(Opcodes.ASM9) {
                @Override
                public AnnotationVisitor visitAnnotation(String desc, boolean visible) {
                    return createAnnotationScanner(desc);
                }
            };
        }

        private AnnotationVisitor createAnnotationScanner(String descriptor) {
            if (descriptor == null || !descriptor.startsWith(MIXIN_ANNOTATION_PREFIX)) {
                return null;
            }
            boolean isMixinAnnotation = MIXIN_ANNOTATION.equals(descriptor);
            return new StringScanningAnnotationVisitor(references, selfInternalName, isMixinAnnotation, null);
        }
    }

    private static final class StringScanningAnnotationVisitor extends AnnotationVisitor {
        private final Set<String> references;
        private final String selfInternalName;
        private final boolean isMixinAnnotation;
        private final String parentAttribute;

        private StringScanningAnnotationVisitor(
                Set<String> references,
                String selfInternalName,
                boolean isMixinAnnotation,
                String parentAttribute
        ) {
            super(Opcodes.ASM9);
            this.references = references;
            this.selfInternalName = selfInternalName;
            this.isMixinAnnotation = isMixinAnnotation;
            this.parentAttribute = parentAttribute;
        }

        @Override
        public void visit(String name, Object value) {
            if (value instanceof String str) {
                String attrName = name != null ? name : parentAttribute;
                if (isMixinAnnotation && "targets".equals(attrName)) {
                    addReference(str.replace('.', '/'));
                }
                Matcher descMatcher = DESCRIPTOR_CLASS_PATTERN.matcher(str);
                while (descMatcher.find()) {
                    addReference(descMatcher.group(1));
                }
                Matcher internalMatcher = INTERNAL_NAME_PATTERN.matcher(str);
                while (internalMatcher.find()) {
                    addReference(internalMatcher.group(1));
                }
            }
        }

        @Override
        public AnnotationVisitor visitAnnotation(String name, String descriptor) {
            return new StringScanningAnnotationVisitor(references, selfInternalName, MIXIN_ANNOTATION.equals(descriptor), name);
        }

        @Override
        public AnnotationVisitor visitArray(String name) {
            return new StringScanningAnnotationVisitor(references, selfInternalName, isMixinAnnotation, name);
        }

        private void addReference(String internalName) {
            if (internalName != null && !internalName.isEmpty() && !internalName.equals(selfInternalName)) {
                references.add(internalName);
            }
        }
    }
}
