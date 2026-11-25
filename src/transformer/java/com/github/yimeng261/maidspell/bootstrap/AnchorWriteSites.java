package com.github.yimeng261.maidspell.bootstrap;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;

import java.util.Map;
import java.util.Set;

final class AnchorWriteSites {
    private static final String VH = "java/lang/invoke/VarHandle";
    private static final String LOOKUP = "java/lang/invoke/MethodHandles$Lookup";
    private static final Handle LINK = new Handle(Opcodes.H_INVOKESTATIC,
            "com/github/yimeng261/maidspell/coremod/AnchorWriteHooks", "link",
            "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;ILjava/lang/String;Ljava/lang/String;)Ljava/lang/invoke/CallSite;", false);

    private static final Map<String, Set<String>> FIELDS = Map.ofEntries(
            Map.entry("net/minecraft/world/entity/Entity", Set.of("removalReason", "f_146795_", "levelCallback", "f_146801_")),
            Map.entry("net/minecraft/world/level/entity/EntityTickList", Set.of("active", "passive", "iterated", "f_156903_", "f_156904_", "f_156905_")),
            Map.entry("net/minecraft/world/level/entity/EntityLookup", Set.of("byId", "byUuid", "f_156807_", "f_156808_")),
            Map.entry("net/minecraft/world/level/entity/EntitySection", Set.of("storage", "f_156827_")),
            Map.entry("net/minecraft/util/ClassInstanceMultiMap", Set.of("allInstances", "f_13529_", "byClass", "f_13527_")),
            Map.entry("net/minecraft/world/level/entity/EntitySectionStorage", Set.of("sections", "f_156852_", "sectionIds", "f_156853_")),
            Map.entry("net/minecraft/world/level/entity/PersistentEntitySectionManager", Set.of("knownUuids", "visibleEntityStorage", "sectionStorage", "f_157491_", "f_157494_", "f_157495_")),
            Map.entry("net/minecraft/world/level/entity/TransientEntitySectionManager", Set.of("entityStorage", "sectionStorage", "f_157637_", "f_157638_")),
            Map.entry("net/minecraft/server/level/ChunkMap", Set.of("entityMap", "f_140150_")),
            Map.entry("net/minecraft/server/level/ServerLevel", Set.of("entityTickList", "entityManager", "navigatingMobs", "f_143243_", "f_143244_", "f_143246_")),
            Map.entry("net/minecraft/client/multiplayer/ClientLevel", Set.of("tickingEntities", "entityStorage", "f_171630_", "f_171631_")));
    private static final Set<String> VH_READS = Set.of(
            "get", "getVolatile", "getAcquire", "getOpaque");
    private static final Set<String> VH_WRITES = Set.of(
            "set", "setVolatile", "setRelease", "setOpaque",
            "compareAndSet", "compareAndExchange", "compareAndExchangeAcquire", "compareAndExchangeRelease",
            "weakCompareAndSetPlain", "weakCompareAndSet", "weakCompareAndSetAcquire", "weakCompareAndSetRelease",
            "getAndSet", "getAndSetAcquire", "getAndSetRelease",
            "getAndAdd", "getAndAddAcquire", "getAndAddRelease",
            "getAndBitwiseOr", "getAndBitwiseOrAcquire", "getAndBitwiseOrRelease",
            "getAndBitwiseAnd", "getAndBitwiseAndAcquire", "getAndBitwiseAndRelease",
            "getAndBitwiseXor", "getAndBitwiseXorAcquire", "getAndBitwiseXorRelease");
    private static final Set<String> MUTATORS = Set.of("add", "addAll", "remove", "removeFirst", "removeLast",
            "removeFirstInt", "removeLastInt", "removeFirstLong", "removeLastLong", "rem", "removeAll", "removeIf", "retainAll", "clear", "put", "putAll",
            "putIfAbsent", "putAndMoveToFirst", "putAndMoveToLast", "replace", "replaceAll", "compute", "computeIfAbsent",
            "computeIfPresent", "merge", "setValue", "set");
    private static final Set<String> VIEWS = Set.of("keySet", "entrySet", "values", "int2ObjectEntrySet",
            "long2ObjectEntrySet", "iterator", "fastIterator", "next", "previous", "subList", "listIterator", "subSet", "headSet", "tailSet");

    private AnchorWriteSites() {}

    static boolean selectsClass(String kind) {
        return kind != null && !kind.equals("mutation") && !kind.equals("view");
    }

    static boolean indexesReferencedBy(String descriptor) {
        return FIELDS.keySet().stream().anyMatch(owner -> descriptor.contains("L" + owner + ";"));
    }

    static boolean indexesOwnedBy(String owner) {
        return FIELDS.containsKey(owner);
    }

    static String kind(AbstractInsnNode insn, boolean inConstructor) {
        if (insn instanceof FieldInsnNode field && FIELDS.getOrDefault(field.owner, Set.of()).contains(field.name)) {
            if (field.getOpcode() == Opcodes.GETFIELD && field.desc.startsWith("L")) return "fieldRead";
            if (!inConstructor && field.getOpcode() == Opcodes.PUTFIELD) return "fieldWrite";
        }
        if (!(insn instanceof MethodInsnNode call) || call.getOpcode() == Opcodes.INVOKESTATIC) return null;
        if (call.desc.equals("()V") && (call.name.equals("onClientRemoval") || call.name.equals("m_142036_"))) return "clientRemoval";
        if (LOOKUP.equals(call.owner) && (call.name.equals("findVarHandle") || call.name.equals("unreflectVarHandle"))) return "lookup";
        if (VH.equals(call.owner)) {
            if (VH_READS.contains(call.name)) return "handleRead";
            if (VH_WRITES.contains(call.name)) return "handleWrite";
            return null;
        }
        if (call.owner.startsWith("java/util/") || call.owner.startsWith("it/unimi/dsi/fastutil/")
                || call.owner.equals("net/minecraft/util/ClassInstanceMultiMap")) {
            if (MUTATORS.contains(call.name)) return "mutation";
            if (VIEWS.contains(call.name) && Type.getReturnType(call.desc).getSort() == Type.OBJECT) return "view";
        }
        return null;
    }

    static boolean isCandidateClass(String name) {
        // Vanilla's own writes are the lifecycle authority. Do not weave libraries or our hooks.
        return !name.startsWith("net/minecraft/") && !name.startsWith("net/minecraftforge/")
                && !name.startsWith("java/") && !name.startsWith("javax/") && !name.startsWith("jdk/")
                && !name.startsWith("it/unimi/") && !name.startsWith("org/spongepowered/")
                && !name.startsWith("org/objectweb/")
                && (!name.startsWith("com/github/yimeng261/maidspell/") || name.startsWith("com/github/yimeng261/maidspell/gametest/"));
    }

    static ClassNode rewrite(ClassNode node) {
        // INVOKEDYNAMIC requires class file version >= Java 7 (V1_7 = 51).
        if ((node.version & 0xFFFF) < Opcodes.V1_7) {
            return node;
        }
        node.methods.forEach(method -> {
            for (var insn : method.instructions.toArray()) {
                String kind = kind(insn, method.name.equals("<init>"));
                if (kind == null) continue;
                if (insn instanceof FieldInsnNode field) {
                    String receiver = "L" + field.owner + ";";
                    String desc = kind.equals("fieldRead") ? "(" + receiver + ")" + field.desc : "(" + receiver + field.desc + ")V";
                    method.instructions.set(insn, new InvokeDynamicInsnNode(kind, desc, LINK,
                            field.getOpcode(), field.owner, field.name));
                } else if (insn instanceof MethodInsnNode call && call.getOpcode() != Opcodes.INVOKESPECIAL) {
                    method.instructions.set(insn, new InvokeDynamicInsnNode(kind,
                            "(L" + call.owner + ";" + call.desc.substring(1), LINK, call.getOpcode(), call.owner, call.name));
                }
            }
        });
        return node;
    }
}
