package com.github.yimeng261.maidspell.compat;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.scores.Team;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Central friendly-fire and target-alliance resolver for player/maid summon ecosystems.
 */
public final class MaidSpellAllyResolver {
    private static final int OWNER_TRACE_LIMIT = 8;

    private static final String IRONS_MAGIC_SUMMON = "io.redspace.ironsspellbooks.entity.mobs.MagicSummon";
    private static final String ARS_SUMMON = "com.hollingsworth.arsnouveau.api.entity.ISummon";
    private static final String GOETY_OWNED = "com.Polarice3.Goety.api.entities.IOwned";
    private static final String SLASHBLADE_SHOOTABLE = "mods.flammpfeil.slashblade.entity.IShootable";
    private static final String WIZARDRY_SERVICES = "com.binaris.wizardry.core.platform.Services";

    private static final Map<String, Optional<Class<?>>> OPTIONAL_TYPES = new ConcurrentHashMap<>();
    private static final Map<MethodKey, Optional<Method>> METHODS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Boolean> OWNER_CAPABLE_CACHE = new ConcurrentHashMap<>();
    private static final Optional<Object> WIZARDRY_OBJECT_DATA = loadStaticField(WIZARDRY_SERVICES, "OBJECT_DATA");
    private static final Optional<Method> WIZARDRY_GET_MINION_DATA = resolveWizardryGetMinionDataMethod();

    private MaidSpellAllyResolver() {
    }

    public static boolean areFriendly(@Nullable Entity first, @Nullable Entity second) {
        if (first == null || second == null || first == second) {
            return first != null && first == second;
        }
        if (hasExplicitTeamAlliance(first, second)) {
            return true;
        }
        if (!couldHaveOwner(first) && !couldHaveOwner(second)) {
            return false;
        }

        // 零分配快路径：大多数普通生物（即使安装了 Wizardry）无任何归属，先检查首跳归属避免分配 4 个 HashSet。
        DirectOwner firstDirect = resolveDirectOwner(first);
        DirectOwner secondDirect = resolveDirectOwner(second);
        if (firstDirect.isEmpty() && secondDirect.isEmpty()) {
            return false;
        }
        if (matchesDirectOwner(firstDirect, second) || matchesDirectOwner(secondDirect, first)) {
            return true;
        }
        if (firstDirect.isEmpty() && secondDirect.owner == null) {
            return false;
        }
        if (secondDirect.isEmpty() && firstDirect.owner == null) {
            return false;
        }

        Set<UUID> firstOwners = collectAffinityIds(first, firstDirect);
        Set<UUID> secondOwners = collectAffinityIds(second, secondDirect);
        if (firstOwners.isEmpty() || secondOwners.isEmpty()) {
            return false;
        }
        for (UUID id : firstOwners) {
            if (secondOwners.contains(id)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasExplicitTeamAlliance(Entity first, Entity second) {
        Team firstTeam = first.getTeam();
        Team secondTeam = second.getTeam();
        if (firstTeam == null || secondTeam == null) {
            return false;
        }
        return first.isAlliedTo(second) || second.isAlliedTo(first);
    }

    public static boolean isFriendlyDamage(LivingEntity target, @Nullable Entity causing, @Nullable Entity direct) {
        // Preserve normal damage rules for player attacks.
        if (causing instanceof Player || direct instanceof Player) {
            return false;
        }
        if (causing != null && areFriendly(target, causing)) {
            return true;
        }
        if (direct == null || direct == causing) {
            return false;
        }
        return areFriendly(target, direct)
                || resolveResponsibleEntity(direct).map(owner -> areFriendly(target, owner)).orElse(false);
    }

    /**
     * owner 链上（含它自己）有没有哪一节是 {@code type}。
     * <p>和 {@link #resolveResponsibleEntity} 的区别是"看整条链"而不是"只要链尾"：后者一路走到没有主人为止，
     * 所以女仆的召唤物解出来的是女仆的主人那个玩家，拿它去问「这是不是女仆打的」永远得到否。
     * <p>不分配集合：{@link #OWNER_TRACE_LIMIT} 已经把深度封死了，环也就多走几步，而这个方法挂在受击事件上，每次伤害都要问。
     */
    public static boolean isOwnedBy(@Nullable Entity entity, Class<?> type) {
        Entity current = entity;
        for (int depth = 0; depth < OWNER_TRACE_LIMIT && current != null; depth++) {
            if (type.isInstance(current)) {
                return true;
            }
            current = getDirectOwner(current);
        }
        return false;
    }

    /**
     * 主人链上有女仆、且链上有一位在线玩家时，返回那位玩家；否则返回 {@code null}。
     *
     * <p>给「玩家派出来的东西先动手」这类判定用：女仆本人、她的召唤物与弹体都算，
     * 它们的主人是同一位玩家。链上先遇到玩家的那一节就算数。
     *
     * <p>与 {@link #collectAffinityIds} 的区别是这里只要玩家本人、而且**必须在线**：
     * 主人离线时链走不到底，返回 {@code null}，这种女仆算不算普通生物由调用方决定。
     */
    @Nullable
    public static Player maidOwningPlayer(@Nullable Entity entity) {
        EntityMaid maid = null;
        Entity current = entity;
        for (int depth = 0; depth < OWNER_TRACE_LIMIT && current != null; depth++) {
            if (current instanceof EntityMaid found) {
                maid = found;
            } else if (current instanceof Player player) {
                return player;
            }
            current = getDirectOwner(current);
        }
        if (maid == null) {
            return null;
        }
        UUID ownerId = maid.getOwnerUUID();
        // 女仆那边的 getOwner() 走的是 PlayerList，与关卡自己那份玩家表并不总是同一份
        // （测试用的假玩家、以及别的模组手搓的玩家都只在后者里）。回到 UUID 再找一遍，
        // 只有主人真的不在线时才返回 null。
        return ownerId == null ? null : maid.level().getPlayerByUUID(ownerId);
    }

    public static Optional<Entity> resolveResponsibleEntity(@Nullable Entity entity) {
        if (entity == null) {
            return Optional.empty();
        }
        Set<UUID> visited = new HashSet<>();
        Entity current = entity;
        for (int depth = 0; depth < OWNER_TRACE_LIMIT && current != null && visited.add(current.getUUID()); depth++) {
            Entity owner = getDirectOwner(current);
            if (owner == null) {
                return current == entity ? Optional.empty() : Optional.of(current);
            }
            current = owner;
        }
        return current == null || current == entity ? Optional.empty() : Optional.of(current);
    }

    public static Set<UUID> collectAffinityIds(@Nullable Entity entity) {
        Set<UUID> ids = new HashSet<>();
        collectAffinityIds(entity, null, ids, new HashSet<>(), 0);
        return ids;
    }

    private static Set<UUID> collectAffinityIds(Entity entity, DirectOwner precomputedDirect) {
        Set<UUID> ids = new HashSet<>();
        collectAffinityIds(entity, precomputedDirect, ids, new HashSet<>(), 0);
        return ids;
    }

    private static void collectAffinityIds(@Nullable Entity entity, @Nullable DirectOwner precomputedDirect,
                                           Set<UUID> ids, Set<UUID> visited, int depth) {
        if (entity == null || depth > OWNER_TRACE_LIMIT || !visited.add(entity.getUUID())) {
            return;
        }
        ids.add(entity.getUUID());

        DirectOwner direct = precomputedDirect != null ? precomputedDirect : resolveDirectOwner(entity);
        if (direct.owner != null) {
            collectAffinityIds(direct.owner, null, ids, visited, depth + 1);
        }

        if (direct.ownerId != null) {
            ids.add(direct.ownerId);
            if (direct.owner == null || !direct.ownerId.equals(direct.owner.getUUID())) {
                Entity resolved = findEntity(entity, direct.ownerId);
                if (resolved != null) {
                    collectAffinityIds(resolved, null, ids, visited, depth + 1);
                }
            }
        }

        if (entity instanceof EntityMaid maid) {
            UUID maidOwnerId = maid.getOwnerUUID();
            if (maidOwnerId != null) {
                ids.add(maidOwnerId);
                collectAffinityIds(maid.getOwner(), null, ids, visited, depth + 1);
            }
        }
    }

    private static boolean matchesDirectOwner(DirectOwner direct, Entity other) {
        return direct.owner == other || (direct.ownerId != null && direct.ownerId.equals(other.getUUID()));
    }

    private static DirectOwner resolveDirectOwner(Entity entity) {
        if (entity instanceof Player) {
            return DirectOwner.EMPTY;
        }
        if (entity instanceof EntityMaid maid) {
            Entity owner = maid.getOwner();
            UUID ownerId = maid.getOwnerUUID();
            if (owner == null && ownerId == null) {
                return DirectOwner.EMPTY;
            }
            return new DirectOwner(owner, ownerId);
        }
        if (isOptionalInstance(entity, IRONS_MAGIC_SUMMON)) {
            Entity owner = invokeOptionalEntity(entity, IRONS_MAGIC_SUMMON, "getSummoner");
            return owner == null ? DirectOwner.EMPTY : new DirectOwner(owner, owner.getUUID());
        }
        if (isOptionalInstance(entity, GOETY_OWNED)) {
            Entity owner = invokeOptionalEntity(entity, GOETY_OWNED, "getTrueOwner");
            if (owner == null) {
                owner = invokeOptionalEntity(entity, GOETY_OWNED, "getMasterOwner");
            }
            UUID ownerId = owner != null ? owner.getUUID() : invokeOptionalUuid(entity, GOETY_OWNED, "getOwnerId");
            return (owner == null && ownerId == null) ? DirectOwner.EMPTY : new DirectOwner(owner, ownerId);
        }
        if (isOptionalInstance(entity, ARS_SUMMON)) {
            Entity owner = invokeOptionalEntity(entity, ARS_SUMMON, "getOwnerAlt");
            UUID ownerId = invokeOptionalUuid(entity, ARS_SUMMON, "getOwnerUUID");
            if (owner == null && ownerId != null) {
                owner = findEntity(entity, ownerId);
            }
            return (owner == null && ownerId == null) ? DirectOwner.EMPTY : new DirectOwner(owner, ownerId);
        }
        if (entity instanceof OwnableEntity ownable) {
            // OwnableEntity 必须在 Mob 之前检查，避免所有继承 Mob 的狼/猫/鹦鹉等驯服生物被 Mob 分支遮蔽。
            Entity owner = ownable.getOwner();
            UUID ownerId = ownable.getOwnerUUID();
            if (owner != null || ownerId != null) {
                return new DirectOwner(owner, ownerId != null ? ownerId : owner.getUUID());
            }
        }
        if (isOptionalInstance(entity, SLASHBLADE_SHOOTABLE)) {
            Entity owner = invokeOptionalEntity(entity, SLASHBLADE_SHOOTABLE, "getShooter");
            return owner == null ? DirectOwner.EMPTY : new DirectOwner(owner, owner.getUUID());
        }
        if (entity instanceof Mob mob) {
            return getWizardryMinionDirectOwner(mob);
        }
        if (entity instanceof Projectile projectile) {
            Entity owner = projectile.getOwner();
            return owner == null ? DirectOwner.EMPTY : new DirectOwner(owner, owner.getUUID());
        }
        return DirectOwner.EMPTY;
    }

    @Nullable
    private static Entity getDirectOwner(Entity entity) {
        return resolveDirectOwner(entity).owner;
    }

    @Nullable
    private static UUID getDirectOwnerId(Entity entity) {
        return resolveDirectOwner(entity).ownerId;
    }

    private record DirectOwner(@Nullable Entity owner, @Nullable UUID ownerId) {
        private static final DirectOwner EMPTY = new DirectOwner(null, null);

        private boolean isEmpty() {
            return owner == null && ownerId == null;
        }
    }

    private static boolean isOptionalInstance(Entity entity, String className) {
        return OPTIONAL_TYPES.computeIfAbsent(className, MaidSpellAllyResolver::loadOptionalType)
                .map(type -> type.isInstance(entity))
                .orElse(false);
    }

    private static Optional<Class<?>> loadOptionalType(String className) {
        try {
            return Optional.of(Class.forName(className, false, MaidSpellAllyResolver.class.getClassLoader()));
        } catch (ClassNotFoundException | RuntimeException | LinkageError ignored) {
            return Optional.empty();
        }
    }

    private static Optional<Object> loadStaticField(String className, String fieldName) {
        try {
            Class<?> type = Class.forName(className, false, MaidSpellAllyResolver.class.getClassLoader());
            return Optional.ofNullable(type.getField(fieldName).get(null));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            return Optional.empty();
        }
    }

    private static Optional<Method> resolveWizardryGetMinionDataMethod() {
        if (WIZARDRY_OBJECT_DATA.isEmpty()) {
            return Optional.empty();
        }
        return findMethod(new MethodKey(WIZARDRY_OBJECT_DATA.get().getClass(), "getMinionData", null, Mob.class));
    }

    private static DirectOwner getWizardryMinionDirectOwner(Mob mob) {
        Object data = getWizardryMinionData(mob);
        if (data == null || !invokeBoolean(data, "isSummoned")) {
            return DirectOwner.EMPTY;
        }
        Object rawOwner = invokeNoArg(data, "getOwner");
        UUID ownerId = invokeUuid(data, "getOwnerUUID");
        Entity owner = rawOwner instanceof Entity entity ? entity : findEntity(mob, ownerId);
        if (owner == null && ownerId == null) {
            return DirectOwner.EMPTY;
        }
        return new DirectOwner(owner, ownerId != null ? ownerId : owner.getUUID());
    }

    @Nullable
    private static Object getWizardryMinionData(Mob mob) {
        if (WIZARDRY_OBJECT_DATA.isEmpty() || WIZARDRY_GET_MINION_DATA.isEmpty()) {
            return null;
        }
        try {
            return WIZARDRY_GET_MINION_DATA.get().invoke(WIZARDRY_OBJECT_DATA.get(), mob);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            return null;
        }
    }

    @Nullable
    private static Entity invokeOptionalEntity(Entity entity, String className, String methodName) {
        Object value = invokeOptionalNoArg(entity, className, methodName, Entity.class);
        return value instanceof Entity owner ? owner : null;
    }

    @Nullable
    private static UUID invokeOptionalUuid(Entity entity, String className, String methodName) {
        Object value = invokeOptionalNoArg(entity, className, methodName, UUID.class);
        return value instanceof UUID uuid ? uuid : null;
    }

    @Nullable
    private static UUID invokeUuid(Object target, String methodName) {
        Object value = invokeNoArg(target, methodName, UUID.class);
        return value instanceof UUID uuid ? uuid : null;
    }

    @Nullable
    private static Object invokeOptionalNoArg(Object target, String className, String methodName, @Nullable Class<?> returnType) {
        Optional<Class<?>> type = OPTIONAL_TYPES.computeIfAbsent(className, MaidSpellAllyResolver::loadOptionalType);
        if (type.isEmpty() || !type.get().isInstance(target)) {
            return null;
        }
        Optional<Method> cached = METHODS.computeIfAbsent(new MethodKey(type.get(), methodName, returnType, null), MaidSpellAllyResolver::findPublicNoArgMethod);
        if (cached.isEmpty()) {
            return null;
        }
        try {
            return cached.get().invoke(target);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            return null;
        }
    }

    private static boolean invokeBoolean(Object target, String methodName) {
        Object value = invokeNoArg(target, methodName, Boolean.class);
        return value instanceof Boolean result && result;
    }

    @Nullable
    private static Object invokeNoArg(Object target, String methodName) {
        return invokeNoArg(target, methodName, null);
    }

    @Nullable
    private static Object invokeNoArg(Object target, String methodName, @Nullable Class<?> returnType) {
        Optional<Method> cached = METHODS.computeIfAbsent(new MethodKey(target.getClass(), methodName, returnType, null), MaidSpellAllyResolver::findNoArgMethod);
        if (cached.isEmpty()) {
            return null;
        }
        try {
            return cached.get().invoke(target);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            return null;
        }
    }

    @Nullable
    private static Object invokeNoArg(Object target, String methodName, Class<?> parameterType, Object parameter) {
        Optional<Method> cached = METHODS.computeIfAbsent(new MethodKey(target.getClass(), methodName, null, parameterType), MaidSpellAllyResolver::findMethod);
        if (cached.isEmpty()) {
            return null;
        }
        try {
            return cached.get().invoke(target, parameter);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            return null;
        }
    }

    private static Optional<Method> findNoArgMethod(MethodKey key) {
        return findMethod(key);
    }

    private static Optional<Method> findPublicNoArgMethod(MethodKey key) {
        try {
            Method method = key.type().getMethod(key.name());
            if (isUsableMethod(method, key)) {
                return Optional.of(method);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
        }
        return Optional.empty();
    }

    private static Optional<Method> findMethod(MethodKey key) {
        return findExactMethod(key);
    }

    private static Optional<Method> findExactMethod(MethodKey key) {
        Class<?> type = key.type();
        while (type != null && type != Object.class) {
            try {
                Method method = key.parameterType() == null ? type.getDeclaredMethod(key.name()) : type.getDeclaredMethod(key.name(), key.parameterType());
                if (isUsableMethod(method, key)) {
                    return Optional.of(method);
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            }
            type = type.getSuperclass();
        }
        return Optional.empty();
    }

    private static boolean isUsableMethod(Method method, MethodKey key) {
        if (key.parameterType() == null) {
            if (method.getParameterCount() != 0) {
                return false;
            }
        } else if (method.getParameterCount() != 1 || !method.getParameterTypes()[0].isAssignableFrom(key.parameterType())) {
            return false;
        }
        Class<?> returnType = key.returnType();
        if (returnType != null && !isReturnTypeCompatible(returnType, method.getReturnType())) {
            return false;
        }
        if (!Modifier.isPublic(method.getModifiers()) || !Modifier.isPublic(method.getDeclaringClass().getModifiers())) {
            method.setAccessible(true);
        }
        return true;
    }

    private static boolean isReturnTypeCompatible(Class<?> expected, Class<?> actual) {
        if (expected.isAssignableFrom(actual)) {
            return true;
        }
        return (expected == Boolean.class && actual == Boolean.TYPE)
                || (expected == Integer.class && actual == Integer.TYPE)
                || (expected == Long.class && actual == Long.TYPE)
                || (expected == Float.class && actual == Float.TYPE)
                || (expected == Double.class && actual == Double.TYPE);
    }

    @Nullable
    private static Entity findEntity(Entity context, @Nullable UUID id) {
        if (id == null || !(context.level() instanceof ServerLevel serverLevel)) {
            return null;
        }
        Entity entity = serverLevel.getEntity(id);
        if (entity == null && context instanceof EntityMaid maid && maid.getOwner() != null && id.equals(maid.getOwnerUUID())) {
            return maid.getOwner();
        }
        if (entity == null) {
            Player player = serverLevel.getPlayerByUUID(id);
            if (player != null) {
                return player;
            }
        }
        return entity;
    }

    private static boolean couldHaveOwner(Entity entity) {
        return OWNER_CAPABLE_CACHE.computeIfAbsent(entity.getClass(), MaidSpellAllyResolver::checkOwnerCapable);
    }

    private static boolean checkOwnerCapable(Class<?> clazz) {
        if (EntityMaid.class.isAssignableFrom(clazz)
                || OwnableEntity.class.isAssignableFrom(clazz)
                || Projectile.class.isAssignableFrom(clazz)
                || Player.class.isAssignableFrom(clazz)) {
            return true;
        }
        if (isTypeAssignableTo(clazz, IRONS_MAGIC_SUMMON)
                || isTypeAssignableTo(clazz, GOETY_OWNED)
                || isTypeAssignableTo(clazz, ARS_SUMMON)
                || isTypeAssignableTo(clazz, SLASHBLADE_SHOOTABLE)) {
            return true;
        }
        if (WIZARDRY_OBJECT_DATA.isPresent() && Mob.class.isAssignableFrom(clazz)) {
            return true;
        }
        return false;
    }

    private static boolean isTypeAssignableTo(Class<?> clazz, String interfaceName) {
        return OPTIONAL_TYPES.computeIfAbsent(interfaceName, MaidSpellAllyResolver::loadOptionalType)
                .map(type -> type.isAssignableFrom(clazz))
                .orElse(false);
    }

    private record MethodKey(Class<?> type, String name, @Nullable Class<?> returnType, @Nullable Class<?> parameterType) {
    }
}
