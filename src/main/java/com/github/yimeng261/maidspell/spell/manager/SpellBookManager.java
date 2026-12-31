package com.github.yimeng261.maidspell.spell.manager;

import com.github.yimeng261.maidspell.compat.irons_spellbooks.Iss4Access;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.api.IAuthoritativeHealth;
import com.github.yimeng261.maidspell.api.ISpellBookProvider;
import com.github.yimeng261.maidspell.api.RegisterSpellBookProvidersEvent;
import com.github.yimeng261.maidspell.compat.curios.CuriosCompat;
import com.mojang.logging.LogUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.fml.ModLoader;
import net.neoforged.neoforge.items.wrapper.CombinedInvWrapper;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 法术书管理器
 * 用于管理和调用不同模组的法术书系统
 */
public class SpellBookManager {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final int UNLOAD_RETENTION_TICKS = 100;
    private static final SpellBookManager INSTANCE = new SpellBookManager();
    private static final Map<UUID, Long> pendingRemovalDeadlines = new ConcurrentHashMap<>();

    private static final Map<String, ISpellBookProvider<?, ?>> providerMap = new ConcurrentHashMap<>();
    
    // 提供者列表的不可变视图，避免每次调用 getProviders 时创建新列表
    private static volatile List<ISpellBookProvider<?, ?>> immutableProviders = null;

    public static final List<String> loadedMods = new ArrayList<>();

    /** provider 表已装填完毕；此前读取 provider 表视为时机错误 */
    private static volatile boolean frozen = false;
    private static volatile boolean warnedEarlyAccess = false;

    /**
     * 装填 provider 表：先装内置 provider，再发 {@link RegisterSpellBookProvidersEvent} 让附属模组注册或替换，然后冻结。
     * 在通用初始化阶段的主线程上调用，客户端与服务端各一次。
     */
    public static synchronized void finishRegistration() {
        if (frozen) {
            return;
        }
        initializeProviderFactories();
        RegisterSpellBookProvidersEvent event = new RegisterSpellBookProvidersEvent(providerMap.keySet());
        ModLoader.postEvent(event);
        for (RegisterSpellBookProvidersEvent.ProviderRegistration registration : event.registrations()) {
            applyRegistration(registration);
        }
        for (RegisterSpellBookProvidersEvent.ProviderOverride override : event.overrides()) {
            applyOverride(override);
        }
        immutableProviders = null;
        frozen = true;
        LOGGER.info("Spell book providers: {}", providerMap.keySet());
    }

    private static void applyRegistration(RegisterSpellBookProvidersEvent.ProviderRegistration registration) {
        String modId = registration.modId();
        if (providerMap.containsKey(modId)) {
            LOGGER.error("Spell book provider for {} is already registered; use override to replace it", modId);
            return;
        }
        try {
            ISpellBookProvider<?, ?> provider = Objects.requireNonNull(registration.factory().get(), "provider");
            providerMap.put(modId, provider);
            loadedMods.add(modId);
        } catch (Exception | LinkageError e) {
            LOGGER.error("Failed to register spell book provider for {}", modId, e);
        }
    }

    private static void applyOverride(RegisterSpellBookProvidersEvent.ProviderOverride override) {
        String modId = override.modId();
        ISpellBookProvider<?, ?> original = providerMap.get(modId);
        if (original == null) {
            LOGGER.debug("Skipping spell book provider override for {}: no provider registered", modId);
            return;
        }
        try {
            ISpellBookProvider<?, ?> replacement = Objects.requireNonNull(override.replacer().apply(original), "replacement");
            providerMap.put(modId, replacement);
            LOGGER.info("Spell book provider for {} replaced by {}", modId, replacement.getClass().getName());
        } catch (Exception | LinkageError e) {
            LOGGER.error("Failed to override spell book provider for {}; keeping {}", modId, original.getClass().getName(), e);
        }
    }

    private static void checkFrozen() {
        if (!frozen && !warnedEarlyAccess) {
            warnedEarlyAccess = true;
            LOGGER.error("Spell book providers accessed before registration finished; the provider table is incomplete",
                    new IllegalStateException("early access"));
        }
    }

    /**
     * 内置 provider 名单
     */
    private static void initializeProviderFactories() {
        LOGGER.info("Initializing spell book provider factories...");

        registerProviderFactory("irons_spellbooks", "IronsSpellbooksProvider", Iss4Access.enabled()
                ? "com.github.yimeng261.maidspell.compat.iss4.MaidCasting"
                : "com.github.yimeng261.maidspell.spell.providers.IronsSpellbooksProvider");
        registerProviderFactory("ars_nouveau", "ArsNouveauProvider", "com.github.yimeng261.maidspell.spell.providers.ArsNouveauProvider");
        registerProviderFactory("psi", "PsiProvider", "com.github.yimeng261.maidspell.spell.providers.PsiProvider");
        registerProviderFactory("goety", "GoetyProvider", "com.github.yimeng261.maidspell.spell.providers.GoetyProvider");
        registerProviderFactory("usefulmagic", "UsefulMagicProvider", "com.github.yimeng261.maidspell.spell.providers.UsefulMagicProvider");
        registerProviderFactory("slashblade", "SlashBladeProvider", "com.github.yimeng261.maidspell.spell.providers.SlashBladeProvider");
        registerProviderFactory("omnira", "OmniraProvider", "com.github.yimeng261.maidspell.spell.providers.OmniraProvider");
        registerProviderFactory("spell_engine", "SpellEngineProvider", "com.github.yimeng261.maidspell.spell.providers.SpellEngineProvider");
        // 妖怪们的归家的弹幕与符卡只有 1.21 非官方移植版有（内嵌 danmaku_api），官方 1.21 版没有，靠 danmaku_api 区分
        if (ModList.get().isLoaded("danmaku_api")) {
            registerProviderFactory("youkaishomecoming", "YoukaiHomecomingProvider", "com.github.yimeng261.maidspell.spell.providers.YoukaiHomecomingProvider");
        }
    }

    /**
     * 通过类名安全注册提供者工厂
     * 这个方法避免了在静态初始化时直接引用可能不存在的类
     *
     * @param modId 模组ID
     * @param providerName 提供者名称（用于日志）
     * @param providerClass 提供者类
     */
    private static void registerProviderFactory(String modId, String providerName, String providerClassName) {
        try {
            if (ModList.get().isLoaded(modId)) {
                Class<?> providerClass = Class.forName(providerClassName);
                ISpellBookProvider<?, ?> provider = (ISpellBookProvider<?, ?>) providerClass.getConstructor().newInstance();
                providerMap.put(modId, provider);
                loadedMods.add(modId);
                LOGGER.debug("Mod {} loaded, finished {} registration", modId, providerName);
            }

        } catch (Exception | LinkageError e) {
            LOGGER.error("Failed to register provider factory for mod {}: {}", modId, e.getMessage());
        }
    }


    private SpellBookManager() {
    }

    /**
     * 兼容入口，管理器不再按女仆保存状态，所有女仆共用同一实例
     *
     * @param maid 女仆实体
     * @return 该女仆对应的SpellBookManager实例
     */
    public static SpellBookManager getOrCreateManager(EntityMaid maid) {
        return INSTANCE;
    }

    public static void clearAll() {
        pendingRemovalDeadlines.clear();
        for (ISpellBookProvider<?, ?> provider : INSTANCE.getProviders()) {
            try {
                provider.clearAllData();
            } catch (Exception e) {
                LOGGER.warn("Failed to clear spell provider {}", provider.getClass().getSimpleName(), e);
            }
        }
    }

    public void onMaidJoin(EntityMaid maid) {
        pendingRemovalDeadlines.remove(maid.getUUID());
        initSpellBooks(maid);
        for (ISpellBookProvider<?, ?> provider : getProviders()) {
            try {
                provider.onMaidJoin(maid);
            } catch (Exception e) {
                LOGGER.warn("Failed to bind spell provider {} for maid {}",
                        provider.getClass().getSimpleName(), maid.getUUID(), e);
            }
        }
    }

    public void onMaidLeave(EntityMaid maid, MinecraftServer server) {
        releaseMaidRuntimeReferences(maid);
        UUID maidId = maid.getUUID();
        if (hasMaidData(maidId)) {
            pendingRemovalDeadlines.put(maidId, (long) server.getTickCount() + UNLOAD_RETENTION_TICKS);
        }
    }

    public void removeMaidData(EntityMaid maid) {
        UUID maidId = maid.getUUID();
        pendingRemovalDeadlines.remove(maidId);
        releaseMaidRuntimeReferences(maid);
        removeMaidData(maidId);
    }

    public static void tickPendingRemovals(MinecraftServer server) {
        long currentTick = server.getTickCount();
        pendingRemovalDeadlines.forEach((maidId, deadline) -> {
            if (deadline <= currentTick && pendingRemovalDeadlines.remove(maidId, deadline)) {
                INSTANCE.removeMaidData(maidId);
            }
        });
    }

    public void releaseMaidRuntimeReferences(EntityMaid maid) {
        for (ISpellBookProvider<?, ?> provider : getProviders()) {
            try {
                provider.releaseRuntimeReferences(maid);
            } catch (Exception e) {
                LOGGER.warn("Failed to release runtime state for provider {} and maid {}",
                        provider.getClass().getSimpleName(), maid.getUUID(), e);
            }
        }
    }

    private boolean hasMaidData(UUID maidId) {
        for (ISpellBookProvider<?, ?> provider : getProviders()) {
            try {
                if (provider.hasData(maidId)) {
                    return true;
                }
            } catch (Exception e) {
                LOGGER.warn("Failed to inspect spell provider {} for maid {}",
                        provider.getClass().getSimpleName(), maidId, e);
            }
        }
        return false;
    }

    private void removeMaidData(UUID maidId) {
        for (ISpellBookProvider<?, ?> provider : getProviders()) {
            try {
                provider.removeData(maidId);
            } catch (Exception e) {
                LOGGER.warn("Failed to remove spell provider {} data for maid {}",
                        provider.getClass().getSimpleName(), maidId, e);
            }
        }
    }


    /**
     * 执行法术：占用施法槽的 provider 在别的占槽 provider 施法中或持有优先权时本轮让出。
     * 每个 provider 出手前都重新判断，同一轮里先起手的会挡住后面的
     */
    public void castSpell(EntityMaid maid) {
        checkFrozen();
        UUID maidId = maid.getUUID();
        for (Map.Entry<String, ISpellBookProvider<?, ?>> entry : providerMap.entrySet()) {
            ISpellBookProvider<?, ?> provider = entry.getValue();
            if (!provider.hasData(maidId)) {
                continue;
            }
            if (provider.occupiesCastingSlot() && isCastingSlotOccupiedByOthers(maid, entry.getKey())) {
                continue;
            }
            provider.castSpell(maid);
        }
    }

    /**
     * 除 {@code selfModId} 外，是否有占用施法槽的 provider 正在施法或持有施法优先权。
     * {@code selfModId} 自己也持有优先权时只看别人是否正在施法：双方都持有优先权时先起手的占槽，免得互相让出谁都不施法
     */
    public static boolean isCastingSlotOccupiedByOthers(EntityMaid maid, String selfModId) {
        ISpellBookProvider<?, ?> self = providerMap.get(selfModId);
        boolean selfHoldsPriority = self != null && self.holdsCastPriority(maid);
        for (Map.Entry<String, ISpellBookProvider<?, ?>> entry : providerMap.entrySet()) {
            ISpellBookProvider<?, ?> provider = entry.getValue();
            if (entry.getKey().equals(selfModId) || !provider.occupiesCastingSlot()) {
                continue;
            }
            if (provider.isCasting(maid) || (!selfHoldsPriority && provider.holdsCastPriority(maid))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 获取当前实例的提供者列表
     * 返回不可变列表，避免每次调用都创建新的 ArrayList
     */
    public List<ISpellBookProvider<?, ?>> getProviders() {
        if (!frozen) {
            // 装填完之前不缓存快照，免得冻结后仍拿到不全的表
            checkFrozen();
            return List.copyOf(providerMap.values());
        }
        if (immutableProviders == null) {
            synchronized (SpellBookManager.class) {
                if (immutableProviders == null) {
                    immutableProviders = Collections.unmodifiableList(new ArrayList<>(providerMap.values()));
                }
            }
        }
        return immutableProviders;
    }

    public static ISpellBookProvider<?, ?> getProvider(String modId) {
        checkFrozen();
        return providerMap.get(modId);
    }

    public static List<String> getLoadedMods() {
        checkFrozen();
        return new ArrayList<>(providerMap.keySet());
    }


    public boolean isCasting(EntityMaid maid) {
        for (ISpellBookProvider<?, ?> provider : getProviders()) {
            if (provider.isCasting(maid)) {
                return true;
            }
        }
        return false;
    }

    public void stopAllCasting(EntityMaid maid) {
        for (ISpellBookProvider<?, ?> provider : getProviders()) {
            try {
                if (provider.isCasting(maid)) {
                    provider.stopCasting(maid);
                }
            } catch (Exception e) {
                LOGGER.warn("Failed to stop provider {} for maid {}",
                        provider.getClass().getSimpleName(), maid.getUUID(), e);
            }
        }
    }


    /**
     * 更新法术冷却：每次一 tick
     */
    public void updateCooldown(EntityMaid maid){
        UUID maidId = maid.getUUID();
        for (ISpellBookProvider<?, ?> provider : getProviders()) {
            if (provider.hasData(maidId)) {
                provider.updateCooldown(maid);
            }
        }
    }

    public void refundCooldowns(EntityMaid maid, double refundRatio) {
        UUID maidId = maid.getUUID();
        for (ISpellBookProvider<?, ?> provider : getProviders()) {
            if (provider.hasData(maidId)) {
                provider.refundCooldowns(maid, refundRatio);
            }
        }
    }


    public void tick(EntityMaid maid){
        // 冷却先走，下面清理失效目标时会提前返回
        updateCooldown(maid);

        // provider tick 之前先清理失效的 ATTACK_TARGET，避免持续施法/连段对死亡或被移除的实体生效。
        LivingEntity attackTarget = maid.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
        if (attackTarget != null && !isValidTarget(attackTarget)) {
            maid.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
            maid.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            stopAllCasting(maid);
            return;
        }

        // 处理持续性施法：跳过从未持有对应法术书（无惰性数据）的 provider
        UUID maidId = maid.getUUID();
        for (ISpellBookProvider<?, ?> provider : getProviders()) {
            if (!provider.hasData(maidId)) {
                continue;
            }
            LivingEntity providerTarget = provider.getTarget(maid);
            if(providerTarget != null){
                if (isValidTarget(providerTarget)) {
                    providerTarget.invulnerableTime = 0;
                } else {
                    // 即使 provider 没在施法，也必须清理旧 target；否则每 tick 都会重复看到同一个死亡实体。
                    provider.setTarget(maid, null);
                    if (provider.isCasting(maid)) {
                        if (provider.shouldStopWhenTargetInvalid(maid)) {
                            provider.stopCasting(maid);
                            continue;
                        }
                    } else {
                        continue;
                    }
                }
            }
            provider.processContinuousCasting(maid);
        }
    }

    private static boolean isValidTarget(LivingEntity target) {
        return IAuthoritativeHealth.validCombatTarget(target);
    }

    public void initSpellBooks(EntityMaid maid){
        CombinedInvWrapper wrapper = maid.getAvailableInv(true);
        List<ItemStack> curioStacks = collectCurioStacks(maid);
        for (ISpellBookProvider<?, ?> provider : getProviders()) {
            try {
                provider.clearSpellItems(maid);
                for (int slot = 0; slot < wrapper.getSlots(); slot++) {
                    ItemStack itemStack = wrapper.getStackInSlot(slot);
                    provider.handleItemStack(maid, itemStack, true);
                }
                for (ItemStack curioStack : curioStacks) {
                    provider.handleItemStack(maid, curioStack, true);
                }
            } catch (Exception e) {
                LOGGER.warn("Failed to rebuild spell books for provider {} and maid {}",
                        provider.getClass().getSimpleName(), maid.getUUID(), e);
            }
        }
    }

    private static List<ItemStack> collectCurioStacks(EntityMaid maid) {
        List<ItemStack> stacks = new ArrayList<>();
        try {
            CuriosCompat.forEachMatchingCurio(maid, stack -> !stack.isEmpty(), stacks::add);
        } catch (Exception e) {
            LOGGER.warn("Failed to collect Curios items for maid {}", maid.getUUID(), e);
        }
        return stacks;
    }

    public void removeSpellItem(EntityMaid maid, ItemStack itemStack) {
        LOGGER.debug("Removing spell item for maid {}", maid.getUUID());
        for(ISpellBookProvider<?,?> provider : getProviders()) {
            LOGGER.debug("Removing spell item for provider: {}", provider);
            provider.handleItemStack(maid, itemStack, false);
        }
    }

    public void addSpellItem(EntityMaid maid, ItemStack itemStack) {
        for(ISpellBookProvider<?,?> provider : getProviders()) {
            provider.handleItemStack(maid, itemStack, true);
        }
    }

}
