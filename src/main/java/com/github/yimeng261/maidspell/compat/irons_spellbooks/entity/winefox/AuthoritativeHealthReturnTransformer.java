package com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.winefox;

import com.github.yimeng261.maidspell.Config;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;
import java.util.Set;
import net.minecraft.world.entity.LivingEntity;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Keeps the public health view aligned with this entity's authoritative health. */
public final class AuthoritativeHealthReturnTransformer implements ClassFileTransformer {
    private static final Logger LOGGER = LoggerFactory.getLogger(AuthoritativeHealthReturnTransformer.class);
    private static final String TARGET = MagicalWinefoxBossEntity.class.getName().replace('.', '/');
    private static final String LIVING_ENTITY = LivingEntity.class.getName().replace('.', '/');
    private static final String AUTHORITY = "com/github/yimeng261/maidspell/api/IAuthoritativeHealth";
    private static final String RAW_HEALTH_METHOD = "maidspell$authoritativeHealth";
    private static final Set<String> HEALTH_METHOD_NAMES = Set.of("getHealth", "m_21223_");
    private static boolean installed;
    private static boolean attempted;

    private boolean transformedHealth;
    private boolean transformedMaxHealth;

    private AuthoritativeHealthReturnTransformer() {
    }

    public static synchronized void install() {
        if (installed || attempted) {
            return;
        }
        if (!Config.winefoxAuthoritativeHealthAgentEnabled) {
            attempted = true;
            LOGGER.info("Authoritative health return guard disabled by configuration");
            return;
        }
        attempted = true;
        Instrumentation instrumentation;
        try {
            instrumentation = ByteBuddyAgentInstaller.install();
        } catch (Throwable exception) {
            LOGGER.warn("Could not install the authoritative health return guard", exception);
            return;
        }
        if (!instrumentation.isRetransformClassesSupported()
                || !instrumentation.isModifiableClass(MagicalWinefoxBossEntity.class)
                || !instrumentation.isModifiableClass(LivingEntity.class)) {
            LOGGER.warn("The JVM does not support retransformation of the boss health view");
            return;
        }

        AuthoritativeHealthReturnTransformer transformer = new AuthoritativeHealthReturnTransformer();
        try {
            instrumentation.addTransformer(transformer, true);
            instrumentation.retransformClasses(MagicalWinefoxBossEntity.class);
            instrumentation.retransformClasses(LivingEntity.class);
            if (!transformer.transformedHealth || !transformer.transformedMaxHealth) {
                throw new IllegalStateException("Boss health view methods were not transformed");
            }
            installed = true;
            LOGGER.info("Installed authoritative health return guard");
        } catch (Throwable exception) {
            instrumentation.removeTransformer(transformer);
            rollbackPartialRetransform(instrumentation, transformer);
            LOGGER.error("Could not transform the boss health view", exception);
        }
    }

    private static void rollbackPartialRetransform(Instrumentation instrumentation,
                                                   AuthoritativeHealthReturnTransformer transformer) {
        if (transformer.transformedHealth) {
            try {
                instrumentation.retransformClasses(MagicalWinefoxBossEntity.class);
            } catch (Throwable rollbackError) {
                LOGGER.warn("Could not roll back MagicalWinefoxBossEntity transformation", rollbackError);
            }
        }
        if (transformer.transformedMaxHealth) {
            try {
                instrumentation.retransformClasses(LivingEntity.class);
            } catch (Throwable rollbackError) {
                LOGGER.warn("Could not roll back LivingEntity transformation", rollbackError);
            }
        }
    }

    @Override
    public byte[] transform(ClassLoader loader, String className, Class<?> classBeingRedefined,
                            ProtectionDomain protectionDomain, byte[] classfileBuffer) {
        if (!TARGET.equals(className) && !LIVING_ENTITY.equals(className)) {
            return null;
        }
        if (LIVING_ENTITY.equals(className)) {
            return transformMaxHealth(loader, classfileBuffer);
        }
        try {
            ClassReader reader = new ClassReader(classfileBuffer);
            ClassWriter writer = new LoaderAwareClassWriter(reader, loader);
            boolean[] found = {false};
            reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor,
                                                 String signature, String[] exceptions) {
                    MethodVisitor method = super.visitMethod(access, name, descriptor, signature, exceptions);
                    if (!"()F".equals(descriptor) || !HEALTH_METHOD_NAMES.contains(name)) {
                        return method;
                    }
                    found[0] = true;
                    return new MethodVisitor(Opcodes.ASM9, method) {
                        @Override
                        public void visitInsn(int opcode) {
                            if (opcode == Opcodes.FRETURN) {
                                super.visitInsn(Opcodes.POP);
                                super.visitVarInsn(Opcodes.ALOAD, 0);
                                super.visitMethodInsn(Opcodes.INVOKEVIRTUAL, TARGET,
                                        RAW_HEALTH_METHOD, "()F", false);
                            }
                            super.visitInsn(opcode);
                        }
                    };
                }
            }, ClassReader.EXPAND_FRAMES);
            if (!found[0]) {
                LOGGER.error("Boss getHealth method was not found during retransformation");
                return null;
            }
            this.transformedHealth = true;
            return writer.toByteArray();
        } catch (Throwable exception) {
            LOGGER.error("Failed to transform the boss health return", exception);
            return null;
        }
    }

    private byte[] transformMaxHealth(ClassLoader loader, byte[] classfileBuffer) {
        try {
            ClassReader reader = new ClassReader(classfileBuffer);
            ClassWriter writer = new LoaderAwareClassWriter(reader, loader);
            boolean[] found = {false};
            reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor,
                                                 String signature, String[] exceptions) {
                    MethodVisitor method = super.visitMethod(access, name, descriptor, signature, exceptions);
                    if (!"()F".equals(descriptor)
                            || (!"getMaxHealth".equals(name) && !"m_21233_".equals(name))) {
                        return method;
                    }
                    found[0] = true;
                    return new MethodVisitor(Opcodes.ASM9, method) {
                        @Override
                        public void visitCode() {
                            super.visitCode();
                            Label original = new Label();
                            super.visitVarInsn(Opcodes.ALOAD, 0);
                            super.visitTypeInsn(Opcodes.INSTANCEOF, AUTHORITY);
                            super.visitJumpInsn(Opcodes.IFEQ, original);
                            super.visitVarInsn(Opcodes.ALOAD, 0);
                            super.visitTypeInsn(Opcodes.CHECKCAST, AUTHORITY);
                            super.visitMethodInsn(Opcodes.INVOKEINTERFACE, AUTHORITY,
                                    "maidspell$authoritativeMaxHealth", "()F", true);
                            super.visitInsn(Opcodes.FRETURN);
                            super.visitLabel(original);
                        }
                    };
                }
            }, ClassReader.EXPAND_FRAMES);
            if (!found[0]) {
                LOGGER.error("LivingEntity getMaxHealth method was not found during retransformation");
                return null;
            }
            this.transformedMaxHealth = true;
            return writer.toByteArray();
        } catch (Throwable exception) {
            LOGGER.error("Failed to transform the maximum health return", exception);
            return null;
        }
    }

    private static final class LoaderAwareClassWriter extends ClassWriter {
        private final ClassLoader loader;

        private LoaderAwareClassWriter(ClassReader reader, ClassLoader loader) {
            super(reader, ClassWriter.COMPUTE_FRAMES);
            this.loader = loader != null ? loader : AuthoritativeHealthReturnTransformer.class.getClassLoader();
        }

        @Override
        protected String getCommonSuperClass(String type1, String type2) {
            try {
                Class<?> class1 = Class.forName(type1.replace('/', '.'), false, this.loader);
                Class<?> class2 = Class.forName(type2.replace('/', '.'), false, this.loader);
                if (class1.isAssignableFrom(class2)) {
                    return type1;
                }
                if (class2.isAssignableFrom(class1)) {
                    return type2;
                }
                if (class1.isInterface() || class2.isInterface()) {
                    return "java/lang/Object";
                }
                do {
                    class1 = class1.getSuperclass();
                } while (class1 != null && !class1.isAssignableFrom(class2));
                return class1 == null ? "java/lang/Object" : class1.getName().replace('.', '/');
            } catch (Throwable ignored) {
                return "java/lang/Object";
            }
        }
    }
}
