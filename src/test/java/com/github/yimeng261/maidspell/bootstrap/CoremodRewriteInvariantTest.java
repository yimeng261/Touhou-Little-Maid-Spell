package com.github.yimeng261.maidspell.bootstrap;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.IincInsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.LookupSwitchInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.MultiANewArrayInsnNode;
import org.objectweb.asm.tree.TableSwitchInsnNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.AnalyzerException;
import org.objectweb.asm.tree.analysis.BasicVerifier;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 对开发运行时的全部模组 jar 与 Create、Sable 跑 coremod 的扫描与改写，逐方法检查：
 * 原指令按原顺序都还在，没有插入别的模组可能当作 mixin 注入点的方法调用、字段访问、对象创建或常量载入，
 * 且改写后的方法能通过基本字节码校验。
 *
 * <p>mixin 在 coremod 之后应用，原指令一旦被替换或多出同名调用，别的模组按调用定位或按序号定位的注入就会失败。
 */
@DisplayName("coremod 改写保留其他模组 mixin 的注入点")
class CoremodRewriteInvariantTest {
    private static final String HOOK_PACKAGE = "com/github/yimeng261/maidspell/coremod/";
    private static final String ANCHOR_LINK_OWNER = HOOK_PACKAGE + "AnchorWriteHooks";
    private static final String HURT_DESC = "(Lnet/minecraft/world/damagesource/DamageSource;F)Z";
    /** 这些类要是没被选中，说明扫描范围变了，下面的检查就没覆盖到这次要防的情形。 */
    private static final Set<String> EXPECTED_ANCHOR_WRITERS = Set.of(
            "com.simibubi.create.content.contraptions.AbstractContraptionEntity",
            "com.github.yimeng261.maidspell.stagewright.support.CoremodRewriteFixture");

    private static final HurtHeadCoreMod.HierarchyScan SCAN = new HurtHeadCoreMod.HierarchyScan();
    private static final Map<String, Path> CLASS_FILES = new HashMap<>();

    @BeforeAll
    static void scanSamples() throws IOException {
        String samples = System.getProperty("maidspell.coremodSamples");
        assertTrue(samples != null && !samples.isEmpty(), "缺少系统属性 maidspell.coremodSamples");
        for (String entry : samples.split(File.pathSeparator)) {
            Path path = Path.of(entry);
            if (!Files.exists(path)) continue;
            Path root = Files.isDirectory(path) ? path : FileSystems.newFileSystem(path).getRootDirectories().iterator().next();
            SCAN.scanRoot(root);
            try (Stream<Path> files = Files.walk(root)) {
                files.filter(file -> file.toString().endsWith(".class") && !file.toString().contains("META-INF/"))
                        .forEach(file -> {
                            String name = root.relativize(file).toString().replace(File.separatorChar, '/');
                            CLASS_FILES.putIfAbsent(name.substring(0, name.length() - ".class".length()).replace('/', '.'), file);
                        });
            }
        }
    }

    @DisplayName("实体索引站点改写：只插入检查，VarHandle 访问与反射查找之外的原指令都保留")
    @Test
    void anchorRewriteKeepsOriginalInstructions() {
        for (String expected : EXPECTED_ANCHOR_WRITERS) {
            assertTrue(SCAN.anchorWriters.contains(expected), "扫描没有选中 " + expected);
        }
        List<String> failures = new ArrayList<>();
        for (String className : SCAN.anchorWriters) {
            ClassNode original = read(className);
            ClassNode rewritten = AnchorWriteSites.rewrite(read(className));
            for (int i = 0; i < original.methods.size(); i++) {
                compare(original.name, original.methods.get(i), rewritten.methods.get(i),
                        CoremodRewriteInvariantTest::replacedByLink, failures);
            }
        }
        assertTrue(failures.isEmpty(), report(failures));
    }

    @DisplayName("hurt 头部插桩：只插入对钩子的调用，原指令都保留")
    @Test
    void hurtInstrumentationKeepsOriginalInstructions() {
        Set<String> targets = SCAN.findTargets();
        assertTrue(targets.contains("net.minecraft.world.entity.LivingEntity"), "扫描没有选中 LivingEntity");
        List<String> failures = new ArrayList<>();
        for (String className : targets) {
            ClassNode original = read(className);
            ClassNode instrumented = read(className);
            for (int i = 0; i < original.methods.size(); i++) {
                MethodNode method = instrumented.methods.get(i);
                if (method.name.equals("hurt") && method.desc.equals(HURT_DESC) && HurtHeadCoreMod.instrumentHurt(method)) {
                    compare(original.name, original.methods.get(i), method, insn -> false, failures);
                }
            }
        }
        assertTrue(failures.isEmpty(), report(failures));
    }

    private static ClassNode read(String className) {
        Path file = CLASS_FILES.get(className);
        assertTrue(file != null, "找不到 " + className + " 的类文件");
        try {
            ClassNode node = new ClassNode();
            new ClassReader(Files.readAllBytes(file)).accept(node, 0);
            return node;
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private static void compare(String owner, MethodNode before, MethodNode after,
                                Predicate<AbstractInsnNode> replaceable, List<String> failures) {
        String where = owner + "." + before.name + before.desc;
        List<AbstractInsnNode> original = real(before);
        List<AbstractInsnNode> rewritten = real(after);

        int cursor = 0;
        for (AbstractInsnNode insn : original) {
            String key = key(insn);
            boolean mayBeReplaced = replaceable.test(insn);
            while (cursor < rewritten.size() && !key.equals(key(rewritten.get(cursor)))
                    && !(mayBeReplaced && isLinkReplacementOf(rewritten.get(cursor), (MethodInsnNode) insn))) {
                cursor++;
            }
            if (cursor == rewritten.size()) {
                failures.add(where + "：原指令 " + key + " 不见了");
                return;
            }
            cursor++;
        }

        List<String> anchorsBefore = anchors(original, replaceable);
        List<String> anchorsAfter = anchors(rewritten, replaceable.or(CoremodRewriteInvariantTest::callsOwnHook));
        if (!anchorsBefore.equals(anchorsAfter)) {
            List<String> added = new ArrayList<>(anchorsAfter);
            anchorsBefore.forEach(added::remove);
            failures.add(where + "：多出可作注入点的指令 " + added);
        }

        try {
            new Analyzer<>(new BasicVerifier()).analyze(owner, before);
        } catch (AnalyzerException ignored) {
            return; // 原方法本身就过不了基本校验时不追究改写
        }
        try {
            new Analyzer<>(new BasicVerifier()).analyze(owner, after);
        } catch (AnalyzerException exception) {
            failures.add(where + "：改写后校验失败 " + exception.getMessage());
        }
    }

    private static List<AbstractInsnNode> real(MethodNode method) {
        return Arrays.stream(method.instructions.toArray()).filter(insn -> insn.getOpcode() >= 0).toList();
    }

    /** mixin 的 INVOKE、FIELD、NEW、CONSTANT 等注入点按这些指令匹配并计序号。 */
    private static List<String> anchors(List<AbstractInsnNode> insns, Predicate<AbstractInsnNode> skipped) {
        return insns.stream()
                .filter(insn -> insn instanceof MethodInsnNode || insn instanceof FieldInsnNode || insn instanceof TypeInsnNode
                        || insn instanceof MultiANewArrayInsnNode || insn instanceof LdcInsnNode || insn instanceof IntInsnNode
                        || insn.getOpcode() >= 1 && insn.getOpcode() <= 15)
                .filter(skipped.negate())
                .map(CoremodRewriteInvariantTest::key)
                .toList();
    }

    /** VarHandle 访问是签名多态的，反射查找要拿到结果才能登记，这两类整条换成 invokedynamic。 */
    private static boolean replacedByLink(AbstractInsnNode insn) {
        return insn instanceof MethodInsnNode call && (call.owner.equals("java/lang/invoke/VarHandle")
                || call.owner.equals("java/lang/invoke/MethodHandles$Lookup")
                && (call.name.equals("findVarHandle") || call.name.equals("unreflectVarHandle")));
    }

    private static boolean isLinkReplacementOf(AbstractInsnNode insn, MethodInsnNode call) {
        return insn instanceof InvokeDynamicInsnNode indy && indy.bsm.getOwner().equals(ANCHOR_LINK_OWNER)
                && call.owner.equals(indy.bsmArgs[1]) && call.name.equals(indy.bsmArgs[2]);
    }

    private static boolean callsOwnHook(AbstractInsnNode insn) {
        return insn instanceof MethodInsnNode call && call.owner.startsWith(HOOK_PACKAGE);
    }

    private static String key(AbstractInsnNode insn) {
        String opcode = String.valueOf(insn.getOpcode());
        return switch (insn) {
            case MethodInsnNode call -> opcode + " " + call.owner + "." + call.name + call.desc;
            case FieldInsnNode field -> opcode + " " + field.owner + "." + field.name + ":" + field.desc;
            case TypeInsnNode type -> opcode + " " + type.desc;
            case LdcInsnNode ldc -> opcode + " " + ldc.cst;
            case VarInsnNode var -> opcode + " " + var.var;
            case IincInsnNode iinc -> opcode + " " + iinc.var + " " + iinc.incr;
            case IntInsnNode value -> opcode + " " + value.operand;
            case MultiANewArrayInsnNode array -> opcode + " " + array.desc + " " + array.dims;
            case InvokeDynamicInsnNode indy -> opcode + " " + indy.bsm + " " + indy.name + indy.desc + " " + Arrays.toString(indy.bsmArgs);
            case TableSwitchInsnNode table -> opcode + " " + table.min + ".." + table.max;
            case LookupSwitchInsnNode lookup -> opcode + " " + lookup.keys;
            default -> opcode;
        };
    }

    private static String report(List<String> failures) {
        return failures.size() + " 处问题：\n" + String.join("\n", failures.subList(0, Math.min(30, failures.size())));
    }
}
