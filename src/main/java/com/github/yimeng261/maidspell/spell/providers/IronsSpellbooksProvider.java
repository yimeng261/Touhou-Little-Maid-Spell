package com.github.yimeng261.maidspell.spell.providers;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.inventory.handler.BaubleItemHandler;
import com.github.yimeng261.maidspell.Config;
import com.github.yimeng261.maidspell.api.ISpellBookProvider;
import com.github.yimeng261.maidspell.item.MaidSpellItems;
import com.github.yimeng261.maidspell.item.bauble.spellWhiteList.SpellWhiteList;
import com.github.yimeng261.maidspell.item.bauble.spellWhiteList.contianer.SpellWhiteListSpellManager;
import com.github.yimeng261.maidspell.item.bauble.springBloomReturn.SpringBloomReturnBauble;
import com.github.yimeng261.maidspell.spell.data.MaidIronsSpellData;

import com.github.yimeng261.maidspell.spell.manager.BaubleStateManager;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.api.spells.SpellData;
import io.redspace.ironsspellbooks.api.spells.SpellSlot;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.util.Utils;
import io.redspace.ironsspellbooks.capabilities.magic.MultiTargetEntityCastData;
import io.redspace.ironsspellbooks.capabilities.magic.PlayerRecasts;
import io.redspace.ironsspellbooks.capabilities.magic.RecastInstance;
import io.redspace.ironsspellbooks.capabilities.magic.TargetEntityCastData;
import io.redspace.ironsspellbooks.damage.DamageSources;
import io.redspace.ironsspellbooks.entity.spells.target_area.TargetedAreaEntity;
import io.redspace.ironsspellbooks.entity.spells.wall_of_fire.WallOfFireEntity;
import io.redspace.ironsspellbooks.api.item.weapons.MagicSwordItem;
import io.redspace.ironsspellbooks.spells.TargetAreaCastData;
import io.redspace.ironsspellbooks.spells.ender.StarfallSpell;
import io.redspace.ironsspellbooks.spells.ender.TeleportSpell;
import io.redspace.ironsspellbooks.spells.fire.WallOfFireSpell;
import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import com.mojang.logging.LogUtils;

import top.theillusivec4.curios.api.CuriosApi;

/**
 * 铁魔法模组的法术书提供者。包含完整施法逻辑，支持持续性法术和复杂的冷却系统，
 * 通过 {@code MaidIronsSpellData} 管理各女仆的数据。
 *
 * <p>支持的法术容器类型：{@code SpellBook}（法术书）、{@code StaffItem}（法杖，继承自 {@code CastingItem}）、
 * {@code MagicSwordItem}（带法术容器功能的魔剑），以及其他继承自 {@code CastingItem} 的物品。
 */
public class IronsSpellbooksProvider extends ISpellBookProvider<MaidIronsSpellData, SpellData> {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAID_RECAST_INTERVAL_TICKS = 10;
    /**
     * 这些法术的 recast 语义不是“继续攻击”，而是提前结束召唤/传送门等玩家态功能。
     * 女仆没有 ServerPlayer，上游 onRecastFinished 不能安全复用，所以只保留首段效果。
     */
    private static final Set<String> MAID_RECAST_FIRST_CAST_ONLY = Set.of(
        "irons_spellbooks:raise_dead",
        "irons_spellbooks:summon_swords",
        "irons_spellbooks:summon_horse",
        "irons_spellbooks:summon_vex",
        "irons_spellbooks:summon_polar_bear",
        "irons_spellbooks:portal"
    );

    /**
     * 构造函数，绑定 MaidIronsSpellData 数据类型和 SpellData 法术类型
     */
    public IronsSpellbooksProvider() {
        super(MaidIronsSpellData::getOrCreate, MaidIronsSpellData::get,
                MaidIronsSpellData::remove, MaidIronsSpellData::clearAll, SpellData.class);
    }

    @Override
    public void onMaidJoin(EntityMaid maid) {
        MaidIronsSpellData data = getData(maid);
        if (data != null) {
            data.bindSyncedSpellData(maid);
        }
    }

    @Override
    protected void releaseProviderRuntimeReferences(EntityMaid maid, MaidIronsSpellData data) {
        try {
            super.releaseProviderRuntimeReferences(maid, data);
        } finally {
            if (data != null) {
                data.releaseSyncedSpellData();
            }
        }
    }

    // === 核心方法（接受EntityMaid参数） ===

    /**
     * 从单个法术容器中收集所有法术
     * @param spellBook 法术容器物品堆栈
     * @return 该法术容器中的所有法术数据列表
     */
    @Override
    protected List<SpellData> collectSpellFromSingleSpellBook(ItemStack spellBook, EntityMaid maid) {
        List<SpellData> spells = new ArrayList<>();

        // 获取法术容器接口
        ISpellContainer spellContainer = ISpellContainer.get(spellBook);
        if (spellContainer==null || spellContainer.isEmpty()) {
            return spells;
        }

        return spellContainer.getActiveSpells().stream().map(SpellSlot::spellData).toList();
    }

    /**
     * 从女仆的curios槽位收集所有法术书中的法术
     * @param maid 女仆实体
     * @return curios槽位中所有法术数据列表
     */
    protected List<SpellData> collectSpellsFromCuriosSlots(EntityMaid maid) {
        List<SpellData> spells = new ArrayList<>();

        try {
            // 使用CuriosApi获取女仆的curios物品栏
            CuriosApi.getCuriosInventory(maid).ifPresent(handler -> {
                // 查找所有包含法术容器的物品
                handler.findCurios(ISpellContainer::isSpellContainer).forEach(slotResult -> {
                    ItemStack curiosStack = slotResult.stack();
                    if (!curiosStack.isEmpty()) {
                        // 从curios中的法术书收集法术
                        List<SpellData> curiosSpells = collectSpellFromSingleSpellBook(curiosStack, maid);
                        spells.addAll(curiosSpells);
                    }
                });
            });
        } catch (Exception e) {
            LOGGER.error("从女仆 {} 的curios槽位收集法术时出错: {}", maid.getUUID(), e.getMessage());
        }

        return spells;
    }

    /**
     * 从所有可用的法术书中收集法术（背包与 Curios 槽位的法术书均已由 SpellBookManager 统一同步至 data.getSpellBooks()）
     * @param maid 女仆实体
     * @return 收集到的所有法术列表
     */
    @Override
    protected List<SpellData> collectSpellFromAvailableSpellBooks(EntityMaid maid) {
        List<SpellData> spells = new ArrayList<>();

        for (ItemStack spellBook : getData(maid).getSpellBooks()) {
            spells.addAll(collectSpellFromSingleSpellBook(spellBook, maid));
        }

        return spells;
    }

    /**
     * 检查物品是否为法术容器
     * 支持任何包含法术容器数据的物品
     */
    @Override
    public boolean isSpellBook(ItemStack itemStack) {
        if (itemStack == null || itemStack.isEmpty()) {
            return false;
        }

        return ISpellContainer.isSpellContainer(itemStack);
    }


    /**
     * 开始施法
     */
    @Override
    public void initiateCasting(EntityMaid maid) {
        MaidIronsSpellData data = getData(maid);
        if (data == null) {
            return;
        }

        // 检查是否有可用的法术容器
        if (data.getSpellBooks().isEmpty()) {
            return;
        }

        // 从所有法术容器中收集法术
        List<SpellData> availableSpells = collectSpellFromAvailableSpellBooks(maid);

        // 过滤掉无效、冷却中或黑名单中的法术
        availableSpells.removeIf(spellData -> {
            if(spellData == null || spellData.getSpell() == null) {
                return true;
            }
            String spellId = spellData.getSpell().getSpellId();
            if (data.isSpellOnCooldown(spellId)) {
                return true;
            }
            // 检查法术是否在黑名单中（支持完整 ID 与 regex: 正则前缀）
            if (isSpellBlacklisted(spellId)) {
                LOGGER.debug("法术 {} 在黑名单中，女仆 {} 跳过施放", spellId, maid.getUUID());
                return true;
            }
            return false;
        });

        //LOGGER.debug("[MaidSpell] {} spells available, {} spellbooks added", availableSpells.size(), data.getSpellBooks().size());

        if (availableSpells.isEmpty()) {
            return;
        }

        // 随机选择一个可用的法术
        int index = (int) (Math.random() * availableSpells.size());
        SpellData spellData = availableSpells.get(index);
        //LOGGER.debug("Spell {} selected", spellData.getSpell().getSpellId());
        String selectedSpellId = spellData.getSpell().getSpellId();
        ItemStack spellWhiteList = findSpellWhiteListWithCache(maid, data);
        boolean spellWhiteListWhitelisted = !spellWhiteList.isEmpty() && SpellWhiteListSpellManager.getStoredSpellIds(spellWhiteList).contains(selectedSpellId);
        if (spellWhiteListWhitelisted) {
            LOGGER.debug("should cast to owner : {}", selectedSpellId);
            data.switchTargetToOwner(maid);
        }
        data.setCurrentSpellCanTargetPlayer(selectedSpellId, spellWhiteListWhitelisted);

        actualCasting(maid, spellData);
    }

    private ItemStack findSpellWhiteListWithCache(EntityMaid maid, MaidIronsSpellData data) {
        BaubleItemHandler baubleItemHandler = maid.getMaidBauble();
        int cachedSlot = data.getCachedSpellWhiteListSlot();
        if (isValidSpellWhiteListSlot(baubleItemHandler, cachedSlot)) {
            return baubleItemHandler.getStackInSlot(cachedSlot);
        }

        data.clearCachedSpellWhiteListSlot();
        if (!BaubleStateManager.hasBauble(maid, MaidSpellItems.SPELL_WHITE_LIST)) {
            return ItemStack.EMPTY;
        }

        for (int i = 0; i < baubleItemHandler.getSlots(); i++) {
            if (isValidSpellWhiteListSlot(baubleItemHandler, i)) {
                data.setCachedSpellWhiteListSlot(i);
                return baubleItemHandler.getStackInSlot(i);
            }
        }
        return ItemStack.EMPTY;
    }

    private boolean isValidSpellWhiteListSlot(BaubleItemHandler baubleItemHandler, int slot) {
        if (slot < 0 || slot >= baubleItemHandler.getSlots()) {
            return false;
        }
        ItemStack bauble = baubleItemHandler.getStackInSlot(slot);
        return !bauble.isEmpty() && bauble.getItem() instanceof SpellWhiteList;
    }

    /**
     * 开始施法特定法术
     */
    private void actualCasting(EntityMaid maid, SpellData spellData) {
        MaidIronsSpellData data = getData(maid);

        try {
            AbstractSpell spell = spellData.getSpell();

            // 确保女仆面向目标（特别是对于投射法术）
            forceLookAtTarget(maid, data);

            // 设置目标相关的施法数据（在checkPreCastConditions之前）
            setupSpellTargetData(maid, spell);

            MagicData magicData = data.getMagicData();

            // 检查前置条件
            if (!spell.checkPreCastConditions(maid.level(), spellData.getLevel(), maid, magicData)) {
                LOGGER.debug("spell check failed : {}", spellData.getSpell().getSpellId());
                return;
            }

            int effectiveCastTime = spell.getEffectiveCastTime(spellData.getLevel(), maid);
            CastSource castSource = getCastSource(data, spellData);
            // 缓存 CastSource，避免持续施法期间重复扫描
            data.setCachedCastSource(castSource);
            magicData.initiateCast(spell, spellData.getLevel(), effectiveCastTime, castSource, "offhand");

            // 调用施法前处理
            spell.onServerPreCast(maid.level(), spellData.getLevel(), maid, magicData);

            // 设置当前施法状态
            data.setCurrentCastingSpell(spellData);
            data.setCasting(true);
            // maid.swing(maid.getUsedItemHand());

        } catch (Exception e) {
            // 重置状态以防出错
            LOGGER.debug("[MaidSpell] error: {}",e.getMessage());
            data.resetCastingState();
        }
    }

    /**
     * 处理持续施法
     */
    @Override
    public void processContinuousCasting(EntityMaid maid) {
        MaidIronsSpellData data = getData(maid);
        if (data == null || !data.isCasting() || data.getCurrentCastingSpell() == null) {
            return;
        }

        if (data.hasRecastSession()) {
            processMaidRecastSession(maid, data);
            return;
        }

        AbstractSpell spell = data.getCurrentCastingSpell().getSpell();
        MagicData magicData = data.getMagicData();

        // 持续更新女仆朝向目标（重要：确保持续性法术始终面向目标）
        forceLookAtTarget(maid, data);

        // 更新施法持续时间
        magicData.handleCastDuration();

        // 调用法术的Tick处理
        if (magicData.isCasting()) {
            spell.onServerCastTick(maid.level(), data.getCurrentCastingSpell().getLevel(), maid, magicData);
        }

        // 检查施法是否完成
        int remaining = magicData.getCastDurationRemaining();

        if (remaining <= 0) {
            completeCasting(maid);
        } else {
            // 对于持续性法术，每隔一定时间调用onCast
            if (spell.getCastType() == CastType.CONTINUOUS) {
                // 每10tick调用一次onCast（与AbstractSpellCastingMob保持一致）
                if ((remaining + 1) % 10 == 0) {
                    // 使用缓存的 CastSource，避免每次都扫描容器
                    CastSource castSource = data.getCachedCastSource();
                    if (castSource == null) {
                        castSource = getCastSource(data, data.getCurrentCastingSpell());
                    }
                    invokeSpellOnCast(maid, data, data.getCurrentCastingSpell(), castSource);
                }
            }
        }
    }

    private void forceLookAtTarget(EntityMaid maid, MaidIronsSpellData data) {
        LivingEntity target = data.getTarget();
        if (target != null) {
            if(target==maid.getOwner()){
                LOGGER.debug("look at owner");
            }
            BehaviorUtils.lookAtEntity(maid, target);
            maid.setYRot(Mth.rotateIfNecessary(maid.getYRot(), maid.yHeadRot, 0.0F));
            maid.lookAt(Anchor.EYES, target.getEyePosition());
        }
    }

    /**
     * 停止施法
     */
    @Override
    public void stopCasting(EntityMaid maid) {
        MaidIronsSpellData data = getData(maid);
        if (data == null || !data.isCasting() || data.getCurrentCastingSpell() == null) {
            return;
        }

        // 强制完成施法（当施法被外部中断时）
        forceCompleteCasting(maid);
    }

    @Override
    public boolean shouldStopWhenTargetInvalid(EntityMaid maid) {
        MaidIronsSpellData data = getData(maid);
        return data == null || !data.hasRecastSession();
    }

    // === 私有辅助方法 ===

    /**
     * 根据法术容器类型确定施法源
     */
    private CastSource getCastSource(ItemStack spellContainer) {
        if (spellContainer == null || spellContainer.isEmpty()) {
            return CastSource.SPELLBOOK; // 默认值
        }

        // 魔剑使用SWORD源
        if (spellContainer.getItem() instanceof MagicSwordItem) {
            return CastSource.SWORD;
        }

        // 法术书和法杖等其他施法物品使用SPELLBOOK源
        return CastSource.SPELLBOOK;
    }

    /**
     * 根据当前施放的法术找到对应的容器并确定施法源
     */
    private CastSource getCastSource(MaidIronsSpellData data, SpellData currentSpell) {
        if (data == null || currentSpell == null) {
            return CastSource.SPELLBOOK;
        }

        // 在所有法术容器中查找包含当前法术的容器
        for (ItemStack container : data.getSpellBooks()) {
            if (container.isEmpty()) continue;

            ISpellContainer spellContainer = ISpellContainer.get(container);
            if (spellContainer.isEmpty()) continue;

            // 检查此容器是否包含当前法术
            for (SpellSlot spellSlot : spellContainer.getActiveSpells()) {
                SpellData spellData = spellSlot.spellData();
                if (spellData.equals(currentSpell)) {
                    return getCastSource(container);
                }
            }
        }

        // 如果找不到，返回默认值
        return CastSource.SPELLBOOK;
    }

    /**
     * 设置冷却
     */
    private void setCooldown(EntityMaid maid, AbstractSpell spell) {
        MaidIronsSpellData data = getData(maid);
        if (data == null || spell == null) return;

        double cooldownModifier = maid.getAttributeValue(AttributeRegistry.COOLDOWN_REDUCTION.get());
        int cooldownTicks = (int)(spell.getSpellCooldown() * (2 - Utils.softCapFormula(cooldownModifier)));
        String spellId = spell.getSpellId();

        data.setSpellCooldown(spellId, cooldownTicks, maid);

    }

    private void invokeSpellOnCast(EntityMaid maid, MaidIronsSpellData data, SpellData spellData, CastSource castSource) {
        AbstractSpell spell = spellData.getSpell();
        setupSpellTargetData(maid, spell);
        spell.onCast(maid.level(), spellData.getLevel(), maid, castSource, data.getMagicData());
        SpringBloomReturnBauble.onSpellCast(
            maid,
            "irons_spellbooks",
            spell.getSpellId(),
            data.getTarget()
        );
    }

    private boolean shouldStartMaidRecastSession(AbstractSpell spell) {
        return spell != null && !MAID_RECAST_FIRST_CAST_ONLY.contains(spell.getSpellId());
    }

    private boolean tryStartMaidRecastSession(EntityMaid maid, MaidIronsSpellData data, SpellData spellData, CastSource castSource) {
        AbstractSpell spell = spellData.getSpell();
        if (!shouldStartMaidRecastSession(spell)) {
            clearMaidRecast(data, spell.getSpellId());
            return false;
        }

        PlayerRecasts recasts = data.getMagicData().getPlayerRecasts();
        RecastInstance recastInstance = recasts.getRecastInstance(spell.getSpellId());
        if (recastInstance == null || !recasts.hasRecastForSpell(spell.getSpellId())) {
            return false;
        }

        data.startRecastSession(spellData, castSource, recastInstance, MAID_RECAST_INTERVAL_TICKS);
        return true;
    }

    private void processMaidRecastSession(EntityMaid maid, MaidIronsSpellData data) {
        MaidIronsSpellData.MaidRecastSession session = data.getRecastSession();
        if (session == null || session.isFinished()) {
            finishMaidRecastSession(maid, data, false);
            return;
        }

        SpellData spellData = session.getSpell();
        if (spellData == null || spellData.getSpell() == null) {
            finishMaidRecastSession(maid, data, true);
            return;
        }

        forceLookAtTarget(maid, data);
        if (!session.tickReady()) {
            return;
        }

        AbstractSpell spell = spellData.getSpell();
        try {
            invokeSpellOnCast(maid, data, spellData, session.getCastSource());
            int remaining = session.consumeRecast();
            if (remaining <= 0 || !data.getMagicData().getPlayerRecasts().hasRecastForSpell(spell.getSpellId())) {
                finishMaidRecastSession(maid, data, false);
            }
        } catch (Exception e) {
            LOGGER.debug("[MaidSpell][Irons] maid recast failed spell={} maid={}: {}",
                spell.getSpellId(), maid.getUUID(), e.getMessage());
            finishMaidRecastSession(maid, data, true);
        }
    }

    private void finishMaidRecastSession(EntityMaid maid, MaidIronsSpellData data, boolean interrupted) {
        MaidIronsSpellData.MaidRecastSession session = data.getRecastSession();
        AbstractSpell spell = data.getCurrentCastingSpell() == null ? null : data.getCurrentCastingSpell().getSpell();
        String spellId = spell == null ? null : spell.getSpellId();

        if (session != null) {
            spellId = session.getRecastInstance() == null ? spellId : session.getRecastInstance().getSpellId();
            finishMaidRecastAdapter(maid, data, session, interrupted);
            session.markFinished();
        }

        if (spellId != null) {
            clearMaidRecast(data, spellId);
        }
        if (spell != null) {
            setCooldown(maid, spell);
        }
        data.resetCastingState();
    }

    private void clearMaidRecast(MaidIronsSpellData data, String spellId) {
        if (spellId == null) {
            return;
        }
        PlayerRecasts recasts = data.getMagicData().getPlayerRecasts();
        if (recasts.getRecastInstance(spellId) == null) {
            return;
        }
        if (!removeMaidRecastWithoutPlayerCallback(recasts, spellId)) {
            LOGGER.debug("[MaidSpell][Irons] failed to clear maid recast spell={}", spellId);
        }
    }

    private boolean removeMaidRecastWithoutPlayerCallback(PlayerRecasts recasts, String spellId) {
        try {
            Field lookupField = PlayerRecasts.class.getDeclaredField("recastLookup");
            lookupField.setAccessible(true);
            Object lookup = lookupField.get(recasts);
            if (lookup instanceof Map<?, ?> recastLookup) {
                recastLookup.remove(spellId);
                return true;
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOGGER.debug("[MaidSpell][Irons] unable to access maid recast lookup for spell={}: {}", spellId, e.getMessage());
        }
        return false;
    }

    private void finishMaidRecastAdapter(EntityMaid maid, MaidIronsSpellData data, MaidIronsSpellData.MaidRecastSession session, boolean interrupted) {
        if (interrupted) {
            return;
        }
        AbstractSpell spell = session.getSpell().getSpell();
        if ("irons_spellbooks:wall_of_fire".equals(spell.getSpellId()) && spell instanceof WallOfFireSpell) {
            finishMaidWallOfFire(maid, spell, session);
        } else if ("irons_spellbooks:thunder_step".equals(spell.getSpellId())) {
            finishMaidThunderStep(maid, spell, session);
        }
    }

    private void finishMaidWallOfFire(EntityMaid maid, AbstractSpell spell, MaidIronsSpellData.MaidRecastSession session) {
        if (!(session.getCastData() instanceof WallOfFireSpell.FireWallData fireWallData) || fireWallData.anchorPoints.isEmpty()) {
            return;
        }
        Level level = maid.level();
        if (fireWallData.anchorPoints.size() == 1 && spell instanceof WallOfFireSpell wallOfFireSpell) {
            wallOfFireSpell.addAnchor(fireWallData, level, maid, session.getRecastInstance());
        }

        WallOfFireEntity fireWall = new WallOfFireEntity(level, maid, fireWallData.anchorPoints, spell.getSpellPower(session.getSpell().getLevel(), maid));
        Vec3 origin = Vec3.ZERO;
        for (Vec3 anchor : fireWallData.anchorPoints) {
            origin = origin.add(anchor);
        }
        origin = origin.scale(1.0 / fireWallData.anchorPoints.size());
        fireWall.setPos(origin);
        level.addFreshEntity(fireWall);
    }

    private void finishMaidThunderStep(EntityMaid maid, AbstractSpell spell, MaidIronsSpellData.MaidRecastSession session) {
        if (!(maid.level() instanceof ServerLevel serverLevel)
            || !(session.getCastData() instanceof MultiTargetEntityCastData targetData)
            || targetData.getTargets().isEmpty()) {
            return;
        }

        Entity orb = serverLevel.getEntity(targetData.getTargets().get(0));
        if (orb == null) {
            return;
        }

        Vec3 dest = TeleportSpell.solveTeleportDestination(serverLevel, maid, orb.blockPosition(), orb.position());
        Vec3 travel = dest.subtract(maid.position());
        if (travel.lengthSqr() < 32 * 32) {
            zapEntitiesBetween(maid, spell, session.getSpell().getLevel(), dest);
        }
        if (maid.isPassenger()) {
            maid.stopRiding();
        }
        Utils.handleSpellTeleport(spell, maid, dest);
        maid.resetFallDistance();
        orb.discard();
    }

    private void zapEntitiesBetween(LivingEntity caster, AbstractSpell spell, int spellLevel, Vec3 blockEnd) {
        Vec3 start = caster.getEyePosition();
        Vec3 end = blockEnd.add(0, caster.getEyeHeight(), 0);
        AABB range = caster.getBoundingBox().expandTowards(end.subtract(start));
        List<? extends Entity> entities = caster.level().getEntities(caster, range);
        for (Entity target : entities) {
            Vec3 height = new Vec3(0, caster.getEyeHeight(), 0);
            if (Utils.checkEntityIntersecting(target, start, end, 1f).getType() != HitResult.Type.MISS
                || Utils.checkEntityIntersecting(target, start.subtract(height), end.subtract(height), 1f).getType() != HitResult.Type.MISS) {
                DamageSources.applyDamage(target, spell.getSpellPower(spellLevel, caster), spell.getDamageSource(caster));
            }
        }
    }

    /**
     * 强制完成施法（当施法被外部中断时）
     */
    private void forceCompleteCasting(EntityMaid maid) {
        MaidIronsSpellData data = getData(maid);
        if (data == null || data.getCurrentCastingSpell() == null) return;

        if (data.hasRecastSession()) {
            finishMaidRecastSession(maid, data, true);
            return;
        }

        AbstractSpell spell = data.getCurrentCastingSpell().getSpell();
        clearMaidRecast(data, spell.getSpellId());
        discardPendingTargetArea(data.getMagicData());
        setCooldown(maid, spell);


        // 重置状态
        data.resetCastingState();
    }

    /**
     * 完成施法
     */
    private void completeCasting(EntityMaid maid) {
        MaidIronsSpellData data = getData(maid);
        if (data == null || data.getCurrentCastingSpell() == null) return;

        AbstractSpell spell = data.getCurrentCastingSpell().getSpell();
        MagicData magicData = data.getMagicData();
        SpellData currentSpell = data.getCurrentCastingSpell();

        // 根据法术类型调用相应的onCast
        if (spell.getCastType() == CastType.LONG || spell.getCastType() == CastType.INSTANT) {
            // LONG和INSTANT类型在施法完成时调用onCast
            CastSource castSource = getCastSource(data, currentSpell);
            invokeSpellOnCast(maid, data, currentSpell, castSource);
            if (tryStartMaidRecastSession(maid, data, currentSpell, castSource)) {
                spell.onServerCastComplete(maid.level(), currentSpell.getLevel(), maid, magicData, false);
                return;
            }
        }
        // CONTINUOUS类型的法术在施法过程中已经多次调用onCast，这里不需要再调用

        clearMaidRecast(data, spell.getSpellId());
        spell.onServerCastComplete(maid.level(), currentSpell.getLevel(), maid, magicData, false);

        setCooldown(maid, spell);

        // 重置施法状态
        data.resetCastingState();
    }

    /**
     * 为不同类型的法术设置目标数据
     */
    private void setupSpellTargetData(EntityMaid maid, AbstractSpell spell) {
        MaidIronsSpellData data = getData(maid);
        if (data == null) return;

        LivingEntity target = data.getTarget();
        if (target == null) return;

        MagicData magicData = data.getMagicData();
        String spellId = spell.getSpellId();

        // 传送类法术需要特殊的TeleportData
        if (spellId.equals("irons_spellbooks:teleport") || spellId.contains("step")) {
            setTeleportLocationBehindTarget(maid, target, magicData);
        }
        // 为需要目标区域的法术设置目标区域数据
        else if (spellId.equals("irons_spellbooks:starfall") ||
            spellId.equals("irons_spellbooks:scorch") ||
            spellId.contains("storm") ||
            spellId.contains("surge")) {

            // 对于范围型法术，将目标区域设置在敌人位置
            Vec3 targetPosition = target.position();

            // 对于某些法术，需要特殊的目标区域处理
            if (spellId.equals("irons_spellbooks:starfall")) {
                // Starfall需要地面目标区域
                targetPosition = Utils.moveToRelativeGroundLevel(maid.level(), targetPosition, 12);
                magicData.setAdditionalCastData(new StarfallSpell.StarfallCastData(targetPosition));
            } else if (spellId.equals("irons_spellbooks:scorch")) {
                // Scorch 需要目标区域；若已有未消费的旧 TargetedAreaEntity 则先清理，避免二次调用泄漏孤儿实体
                discardPendingTargetArea(magicData);
                float radius = 2.5f;
                TargetedAreaEntity area = TargetedAreaEntity.createTargetAreaEntity(
                    maid.level(), targetPosition, radius, Utils.packRGB(spell.getTargetingColor()));
                magicData.setAdditionalCastData(new TargetAreaCastData(targetPosition, area));
            }
        }
        // 其它法术直接设置目标实体，即使该法术不需要目标实体
        // 如果不设置目标实体，则施放需要目标实体的法术时会基于女仆视线进行射线检测，可能会锁定到非目标实体（#23）
        // 另见 UtilsMixin
        else {
            magicData.setAdditionalCastData(new TargetEntityCastData(target));
        }
    }

    private static boolean isSpellBlacklisted(String spellId) {
        List<String> blacklist = Config.ironsSpellBlacklist;
        if (spellId == null || blacklist == null || blacklist.isEmpty()) {
            return false;
        }
        for (String entry : blacklist) {
            if (entry == null || entry.isEmpty()) {
                continue;
            }
            if (entry.startsWith("regex:")) {
                try {
                    if (java.util.regex.Pattern.matches(entry.substring("regex:".length()), spellId)) {
                        return true;
                    }
                } catch (java.util.regex.PatternSyntaxException ignored) {
                    // 忽略无效正则配置
                }
            } else if (entry.equals(spellId)) {
                return true;
            }
        }
        return false;
    }

    private static void discardPendingTargetArea(MagicData magicData) {
        if (magicData != null && magicData.getAdditionalCastData() instanceof TargetAreaCastData oldArea) {
            TargetedAreaEntity entity = oldArea.getCastingEntity();
            if (entity != null && !entity.isRemoved()) {
                entity.discard();
            }
        }
    }

    /**
     * 为传送法术设置目标位置在敌人后方
     * 参考AbstractSpellCastingMob.setTeleportLocationBehindTarget方法
     */
    private void setTeleportLocationBehindTarget(EntityMaid maid, LivingEntity target, MagicData magicData) {
        if (target == null || maid == null) {
            return;
        }

        // 根据法术类型确定传送距离
        int distance = 10; // 默认距离
        Vec3 teleportPos = target.position();
        boolean validPositionFound = false;

        // 尝试在目标后方找到合适传送位置
        for (int i = 0; i < 24; i++) {
            Vec3 randomness = Utils.getRandomVec3(.15f * i).multiply(1, 0, 1);
            teleportPos = Utils.moveToRelativeGroundLevel(
                maid.level(),
                target.position().subtract(new Vec3(0, 0, distance / (float) (i / 7 + 1))
                    .yRot(-(target.getYRot() + i * 45) * Mth.DEG_TO_RAD))
                    .add(randomness),
                5
            );
            teleportPos = new Vec3(teleportPos.x, teleportPos.y + .1f, teleportPos.z);

            var reposBB = maid.getBoundingBox().move(teleportPos.subtract(maid.position()));
            if (!maid.level().collidesWithSuffocatingBlock(maid, reposBB.inflate(-.05f))) {
                validPositionFound = true;
                break;
            }
        }

        if (!validPositionFound) {
            teleportPos = target.position();
        }

        magicData.setAdditionalCastData(new TeleportSpell.TeleportData(teleportPos));
    }
}
