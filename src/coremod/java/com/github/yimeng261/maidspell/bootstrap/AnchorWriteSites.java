package com.github.yimeng261.maidspell.bootstrap;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.Map;
import java.util.Set;

/**
 * 实体索引写入站点表：识别模组代码里直接读写实体索引字段、经 VarHandle 或集合方法改动这些索引的指令，
 * 在它们前后插入以 {@code AnchorWriteHooks.link} 为引导方法的 invokedynamic，由钩子做锚定检查或登记。
 *
 * <p>字段读写与集合调用保留原指令：mixin 在这些转换器之后才应用，别的模组按原调用或字段定位的注入点必须还在。
 */
final class AnchorWriteSites {
    private static final String VAR_HANDLE_OWNER = "java/lang/invoke/VarHandle";
    private static final String LOOKUP_OWNER = "java/lang/invoke/MethodHandles$Lookup";
    private static final Handle LINK = new Handle(Opcodes.H_INVOKESTATIC,
            "com/github/yimeng261/maidspell/coremod/AnchorWriteHooks", "link",
            "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;ILjava/lang/String;Ljava/lang/String;)Ljava/lang/invoke/CallSite;", false);

    private static final Map<String, Set<String>> FIELDS = Map.ofEntries(
            Map.entry("net/minecraft/world/entity/Entity", Set.of("removalReason", "levelCallback")),
            Map.entry("net/minecraft/world/level/entity/EntityTickList", Set.of("active", "passive", "iterated")),
            Map.entry("net/minecraft/world/level/entity/EntityLookup", Set.of("byId", "byUuid")),
            Map.entry("net/minecraft/world/level/entity/EntitySection", Set.of("storage")),
            Map.entry("net/minecraft/util/ClassInstanceMultiMap", Set.of("allInstances", "byClass")),
            Map.entry("net/minecraft/world/level/entity/EntitySectionStorage", Set.of("sections", "sectionIds")),
            Map.entry("net/minecraft/world/level/entity/PersistentEntitySectionManager", Set.of("knownUuids", "visibleEntityStorage", "sectionStorage")),
            Map.entry("net/minecraft/world/level/entity/TransientEntitySectionManager", Set.of("entityStorage", "sectionStorage")),
            Map.entry("net/minecraft/server/level/ChunkMap", Set.of("entityMap")),
            Map.entry("net/minecraft/server/level/ServerLevel", Set.of("entityTickList", "entityManager", "navigatingMobs")),
            Map.entry("net/minecraft/client/multiplayer/ClientLevel", Set.of("tickingEntities", "entityStorage")));
    private static final Set<String> VAR_HANDLE_READS = Set.of(
            "get", "getVolatile", "getAcquire", "getOpaque");
    private static final Set<String> VAR_HANDLE_WRITES = Set.of(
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
        if (call.desc.equals("()V") && call.name.equals("onClientRemoval")) return "clientRemoval";
        if (LOOKUP_OWNER.equals(call.owner) && (call.name.equals("findVarHandle") || call.name.equals("unreflectVarHandle"))) return "lookup";
        if (VAR_HANDLE_OWNER.equals(call.owner)) {
            if (VAR_HANDLE_READS.contains(call.name)) return "handleRead";
            if (VAR_HANDLE_WRITES.contains(call.name)) return "handleWrite";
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
        // 原版自己的写入就是生命周期的权威；库和本模组自己的钩子不改写，测试类除外。
        return !name.startsWith("net/minecraft/") && !name.startsWith("net/neoforged/")
                && !name.startsWith("java/") && !name.startsWith("javax/") && !name.startsWith("jdk/")
                && !name.startsWith("it/unimi/") && !name.startsWith("org/spongepowered/")
                && !name.startsWith("org/objectweb/")
                && (!name.startsWith("com/github/yimeng261/maidspell/") || name.startsWith("com/github/yimeng261/maidspell/stagewright/"));
    }

    static ClassNode rewrite(ClassNode node) {
        // invokedynamic 要求类文件版本不低于 Java 7（V1_7 = 51）。
        if ((node.version & 0xFFFF) < Opcodes.V1_7) {
            return node;
        }
        for (MethodNode method : node.methods) {
            boolean rewritten = false;
            int scratch = method.maxLocals;
            for (var insn : method.instructions.toArray()) {
                String kind = kind(insn, method.name.equals("<init>"));
                if (kind == null) continue;
                if (insn instanceof FieldInsnNode field) {
                    if (kind.equals("fieldRead")) observeFieldRead(method, field);
                    else guardFieldWrite(method, field);
                    rewritten = true;
                } else if (insn instanceof MethodInsnNode call && call.getOpcode() != Opcodes.INVOKESPECIAL) {
                    switch (kind) {
                        case "view" -> observeView(method, call, scratch);
                        case "mutation", "clientRemoval" -> guardCall(method, call, kind, scratch);
                        // VarHandle 的访问方法是签名多态的，反射查找要拿到结果才能登记，这两类只能整条换掉。
                        default -> method.instructions.set(call, new InvokeDynamicInsnNode(kind,
                                "(L" + call.owner + ";" + call.desc.substring(1), LINK, call.getOpcode(), call.owner, call.name));
                    }
                    rewritten = true;
                }
            }
            // 站点前后多压了接收者副本；写出时上限会重算，但之后的 mixin 读的是这里的值。
            if (rewritten) method.maxStack += 2;
        }
        return node;
    }

    /** 保留原 GETFIELD：先复制对象，读到的值连同对象交给钩子登记，栈上只留下值。 */
    private static void observeFieldRead(MethodNode method, FieldInsnNode field) {
        method.instructions.insertBefore(field, new InsnNode(Opcodes.DUP));
        method.instructions.insert(field, new InvokeDynamicInsnNode("fieldRead",
                "(L" + field.owner + ";" + field.desc + ")" + field.desc, LINK, field.getOpcode(), field.owner, field.name));
    }

    /** [对象, 值]：钩子否决时弹掉两者跳过原 PUTFIELD，否则照常执行它。 */
    private static void guardFieldWrite(MethodNode method, FieldInsnNode field) {
        LabelNode skip = new LabelNode();
        LabelNode end = new LabelNode();
        InsnList check = new InsnList();
        check.add(new InsnNode(Opcodes.DUP2));
        check.add(new InvokeDynamicInsnNode("fieldWrite", "(L" + field.owner + ";" + field.desc + ")Z",
                LINK, field.getOpcode(), field.owner, field.name));
        check.add(new JumpInsnNode(Opcodes.IFEQ, skip));
        method.instructions.insertBefore(field, check);
        InsnList rest = new InsnList();
        rest.add(new JumpInsnNode(Opcodes.GOTO, end));
        rest.add(skip);
        rest.add(new InsnNode(Opcodes.POP2));
        rest.add(end);
        method.instructions.insert(field, rest);
    }

    /** 保留原调用，调用前把接收者多复制一份，返回的视图连同接收者交给钩子登记。 */
    private static void observeView(MethodNode method, MethodInsnNode call, int scratch) {
        Type[] arguments = Type.getArgumentTypes(call.desc);
        String result = Type.getReturnType(call.desc).getDescriptor();
        method.instructions.insertBefore(call, duplicateReceiver(method, arguments, scratch));
        method.instructions.insert(call, new InvokeDynamicInsnNode("view", "(L" + call.owner + ";" + result + ")" + result,
                LINK, call.getOpcode(), call.owner, call.name));
    }

    /** 保留原调用，调用前用同一组接收者与实参问钩子；被否决时跳过原调用，按返回类型压入默认值。 */
    private static void guardCall(MethodNode method, MethodInsnNode call, String kind, int scratch) {
        Type[] arguments = Type.getArgumentTypes(call.desc);
        Type result = Type.getReturnType(call.desc);
        int[] slots = argumentSlots(method, arguments, scratch);
        LabelNode skip = new LabelNode();
        LabelNode end = new LabelNode();
        InsnList check = new InsnList();
        for (int i = arguments.length - 1; i >= 0; i--) check.add(new VarInsnNode(arguments[i].getOpcode(Opcodes.ISTORE), slots[i]));
        check.add(new InsnNode(Opcodes.DUP));
        for (int i = 0; i < arguments.length; i++) check.add(new VarInsnNode(arguments[i].getOpcode(Opcodes.ILOAD), slots[i]));
        check.add(new InvokeDynamicInsnNode(kind, "(L" + call.owner + ";" + call.desc.substring(1, call.desc.indexOf(')')) + ")Z",
                LINK, call.getOpcode(), call.owner, call.name));
        check.add(new JumpInsnNode(Opcodes.IFEQ, skip));
        for (int i = 0; i < arguments.length; i++) check.add(new VarInsnNode(arguments[i].getOpcode(Opcodes.ILOAD), slots[i]));
        method.instructions.insertBefore(call, check);
        InsnList rest = new InsnList();
        rest.add(new JumpInsnNode(Opcodes.GOTO, end));
        rest.add(skip);
        rest.add(new InsnNode(Opcodes.POP));
        // 默认值也经 invokedynamic 取：插一条常量指令会让别的模组按常量定位的注入多匹配一处。
        if (result.getSort() != Type.VOID) rest.add(new InvokeDynamicInsnNode("defaultValue", "()" + result.getDescriptor(),
                LINK, call.getOpcode(), call.owner, call.name));
        rest.add(end);
        method.instructions.insert(call, rest);
    }

    /** [接收者, 实参…] → [接收者, 接收者, 实参…]；没有实参时一条 DUP，否则经新开的局部变量倒腾。 */
    private static InsnList duplicateReceiver(MethodNode method, Type[] arguments, int scratch) {
        InsnList list = new InsnList();
        if (arguments.length == 0) {
            list.add(new InsnNode(Opcodes.DUP));
            return list;
        }
        int[] slots = argumentSlots(method, arguments, scratch);
        for (int i = arguments.length - 1; i >= 0; i--) list.add(new VarInsnNode(arguments[i].getOpcode(Opcodes.ISTORE), slots[i]));
        list.add(new InsnNode(Opcodes.DUP));
        for (int i = 0; i < arguments.length; i++) list.add(new VarInsnNode(arguments[i].getOpcode(Opcodes.ILOAD), slots[i]));
        return list;
    }

    /** 每个站点的实参只在站点内部存取，各站点共用原有局部变量之后新开的同一段槽位。 */
    private static int[] argumentSlots(MethodNode method, Type[] arguments, int scratch) {
        int[] slots = new int[arguments.length];
        int next = scratch;
        for (int i = 0; i < arguments.length; i++) {
            slots[i] = next;
            next += arguments[i].getSize();
        }
        method.maxLocals = Math.max(method.maxLocals, next);
        return slots;
    }
}
