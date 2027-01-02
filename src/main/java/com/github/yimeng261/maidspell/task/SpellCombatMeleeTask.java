package com.github.yimeng261.maidspell.task;

import com.github.tartaricacid.touhoulittlemaid.api.entity.IMaid;
import com.github.tartaricacid.touhoulittlemaid.api.task.IAttackTask;
import com.github.tartaricacid.touhoulittlemaid.api.task.IRangedAttackTask;
import com.github.tartaricacid.touhoulittlemaid.compat.gun.common.GunCommonUtil;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.brain.task.MaidRangedWalkToTarget;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.init.InitSounds;
import com.github.tartaricacid.touhoulittlemaid.util.SoundUtil;
import com.github.yimeng261.maidspell.Config;
import com.github.yimeng261.maidspell.api.IAuthoritativeHealth;
import com.github.yimeng261.maidspell.api.SpellCombatTargets;
import com.github.yimeng261.maidspell.compat.MaidSpellAllyResolver;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.IronsSpellbooksDataBridge;
import com.github.yimeng261.maidspell.item.MaidSpellItems;
import com.github.yimeng261.maidspell.spell.SimplifiedSpellCaster;
import com.github.yimeng261.maidspell.spell.manager.BaubleStateManager;
import com.github.yimeng261.maidspell.utils.MaidSuppressionZone;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.Lists;
import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.*;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.IronsSpellbooksCompat;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/**
 * 法术战斗任务 - 统一的索敌和战斗管理
 * 实现IRangedAttackTask接口，为女仆提供法术攻击能力和混合战斗模式
 * 负责统一的目标搜索、验证和管理
 */
public class SpellCombatMeleeTask implements IRangedAttackTask {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final ResourceLocation UID = ResourceLocation.fromNamespaceAndPath("maidspell", "spell_combat_melee");
    private static final MutableComponent NAME = Component.translatable("task.maidspell.spell_combat");
    private static float SPELL_RANGE;
    /** 视线控制行为的优先级 */
    public static final int LOOK_PRIORITY = 1;
    /** 战斗行为的优先级，附属模组加入的战斗行为宜用同一优先级 */
    public static final int COMBAT_PRIORITY = 2;
    /** 枪械行为排在施法行为之后，同一刻施法先起手，枪械行为再据此判断是否让出 */
    private static final int GUN_PRIORITY = 5;

    public static void setSpellRange(Float range){
        SPELL_RANGE = range;
    }

    @Override
    public boolean enableLookAndRandomWalk(@NotNull EntityMaid maid) {
        // 有攻击目标时专注战斗，没有目标时才随意走动和张望
        return !maid.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET);
    }

    @Override
    public @NotNull ResourceLocation getUid() {
        return UID;
    }

    @Override
    public @NotNull MutableComponent getName() {
        return NAME;
    }

    @Override
    public @NotNull ItemStack getIcon() {
        return MaidSpellItems.MELEE_TASK_ICON.get().getDefaultInstance();
    }

    @Override
    public SoundEvent getAmbientSound(@NotNull EntityMaid maid) {
        // 使用女仆远程攻击音效
        return SoundUtil.attackSound(maid, InitSounds.MAID_RANGE_ATTACK.get(), 0.5f);
    }

    @Override
    public boolean isEnable(@NotNull EntityMaid maid) {
        return true;
    }



    /*
     * 行为表注入点：以下 create*Behavior 与 finishBrainTasks 的方法名和签名保持稳定，附属模组可用 mixin 挂在返回处替换或包装。
     * 远程任务继承本类，只覆写了 createSpellCastingBehavior 与 createStrafingBehavior，挂这两个方法时两个类都要挂。
     */

    @Override
    public @NotNull List<Pair<Integer, BehaviorControl<? super EntityMaid>>> createBrainTasks(@NotNull EntityMaid maid) {
        List<Pair<Integer, BehaviorControl<? super EntityMaid>>> tasks = Lists.newArrayList(
                Pair.of(LOOK_PRIORITY, createLookBehavior(maid, false)),
                Pair.of(COMBAT_PRIORITY, createStartAttackingBehavior(maid, false)),
                Pair.of(COMBAT_PRIORITY, createStopAttackingBehavior(maid, false)),
                Pair.of(COMBAT_PRIORITY, createWalkToTargetBehavior(maid)),
                Pair.of(COMBAT_PRIORITY, createSpellCastingBehavior(false)),
                Pair.of(COMBAT_PRIORITY, createStrafingBehavior(maid))
        );
        if (GunCommonUtil.isInstalled()) {
            tasks.add(Pair.of(GUN_PRIORITY, new SpellCombatGunBehavior(this)));
        }
        return finishBrainTasks(maid, false, tasks);
    }

    /**
     * 坐下和骑乘的女仆都走 TLM 的 RIDE_WORK 活动，不带常规战斗行为；佩戴法术射表时补一套不走位的定点施法行为。
     */
    @Override
    public List<Pair<Integer, BehaviorControl<? super EntityMaid>>> createRideBrainTasks(EntityMaid maid) {
        return finishBrainTasks(maid, true, Lists.newArrayList(
                Pair.of(LOOK_PRIORITY, createLookBehavior(maid, true)),
                Pair.of(COMBAT_PRIORITY, createStartAttackingBehavior(maid, true)),
                Pair.of(COMBAT_PRIORITY, createStopAttackingBehavior(maid, true)),
                Pair.of(COMBAT_PRIORITY, createSpellCastingBehavior(true))
        ));
    }

    /** 视线控制：战斗中只看攻击目标，不看向玩家（注入点） */
    protected BehaviorControl<EntityMaid> createLookBehavior(EntityMaid maid, boolean ridePose) {
        return new CombatLookControlTask(ridePose);
    }

    /** 索敌并锁定攻击目标（注入点） */
    protected BehaviorControl<EntityMaid> createStartAttackingBehavior(EntityMaid maid, boolean ridePose) {
        return StartAttacking.create(ridePose ? this::canCastInRidePose : this::hasSpellBook, this::findValidAttackTarget);
    }

    /** 目标失效或走远时放弃（注入点） */
    protected BehaviorControl<EntityMaid> createStopAttackingBehavior(EntityMaid maid, boolean ridePose) {
        return StopAttackingIfTargetInvalid.create(target -> (ridePose && !isRidePoseSpellcastingEnabled(maid))
                || farAway(target, maid)
                || !SpellCombatMeleeTask.isValidSpellCombatTarget(maid, target));
    }

    /** 走向目标，只在普通姿态（注入点） */
    protected BehaviorControl<EntityMaid> createWalkToTargetBehavior(EntityMaid maid) {
        return MaidRangedWalkToTarget.create(0.6f);
    }

    /** 施法（注入点；远程任务覆写） */
    protected BehaviorControl<EntityMaid> createSpellCastingBehavior(boolean ridePose) {
        return new SpellCombatBehavior(ridePose);
    }

    /** 绕目标走位并保持距离，只在普通姿态（注入点；远程任务覆写） */
    protected BehaviorControl<EntityMaid> createStrafingBehavior(EntityMaid maid) {
        return new SpellStrafingTask();
    }

    /**
     * 组装完的行为表经此返回，普通与坐下/骑乘都经过这里；要增删行为的附属模组挂在这里（注入点）
     */
    protected List<Pair<Integer, BehaviorControl<? super EntityMaid>>> finishBrainTasks(
            EntityMaid maid, boolean ridePose, List<Pair<Integer, BehaviorControl<? super EntityMaid>>> tasks) {
        return tasks;
    }

    /** 近战任务的站位距离带 {@code {min, max}}，与本任务走位一致，已按最大施法距离截断 */
    public static double[] meleeEngageBand() {
        double max = Config.maxSpellRange;
        return new double[]{Math.min(Math.max(0, Config.meleeRange - 1), max), Math.min(Config.meleeRange + 0.5, max)};
    }

    /** 坐下或骑乘中的女仆只有佩戴法术射表才索敌施法。 */
    protected static boolean isRidePoseSpellcastingEnabled(EntityMaid maid) {
        return (maid.isMaidInSittingPose() || maid.isPassenger())
                && BaubleStateManager.hasBauble(maid, MaidSpellItems.SPELL_RANGE_TABLE);
    }

    private boolean canCastInRidePose(EntityMaid maid) {
        return isRidePoseSpellcastingEnabled(maid) && hasSpellBook(maid);
    }

    /**
     * 自定义索敌方法：TLM 默认索敌的条件（{@link IAttackTask#findFirstValidAttackTarget}）之外再加法术战斗的过滤。
     * 过滤放在取最近目标的谓词里，最近的实体被排除时继续找下一个，而不是整轮索敌落空。
     * 子类可覆写此方法添加更多过滤逻辑
     */
    protected Optional<? extends LivingEntity> findValidAttackTarget(EntityMaid maid) {
        return maid.getBrain().getMemory(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES)
                .flatMap(entities -> entities.findClosest(target -> maid.canAttack(target)
                        && maid.isWithinRestriction(target.blockPosition())
                        && isValidSpellCombatTarget(maid, target)));
    }

    public static boolean isValidSpellCombatTarget(EntityMaid maid, LivingEntity target) {
        if (maid == null || target == null || target instanceof Player) {
            return false;
        }
        // 压制区里的女仆不参与战斗。
        if (MaidSuppressionZone.suppresses(maid)) {
            return false;
        }
        // 坐姿待机中的 IMaid（待机中的星之魔女就是这种）不是战斗目标：待机只认玩家递来的邀战物。
        // 事件那边也会拦（WinefoxNonLethalGuard），但挡在谓词里索敌才会继续找下一个目标，不会被最近的那一个卡住。
        if (target instanceof IMaid sitting && sitting.isMaidInSittingPose()) {
            return false;
        }
        return !MaidSpellAllyResolver.areFriendly(maid, target) && passesTargetFilters(maid, target);
    }

    private static final List<BiPredicate<EntityMaid, LivingEntity>> TARGET_FILTERS = new CopyOnWriteArrayList<>();
    private static final Set<BiPredicate<EntityMaid, LivingEntity>> FAILED_TARGET_FILTERS = ConcurrentHashMap.newKeySet();

    /** 外部模组请经 {@link SpellCombatTargets#addTargetFilter} 注册 */
    public static void addTargetFilter(BiPredicate<EntityMaid, LivingEntity> filter) {
        TARGET_FILTERS.add(Objects.requireNonNull(filter, "filter"));
    }

    /** 已注册的过滤器全部放行；过滤器抛异常时记一次警告并视为放行 */
    private static boolean passesTargetFilters(EntityMaid maid, LivingEntity target) {
        for (BiPredicate<EntityMaid, LivingEntity> filter : TARGET_FILTERS) {
            try {
                if (!filter.test(maid, target)) {
                    return false;
                }
            } catch (RuntimeException e) {
                if (FAILED_TARGET_FILTERS.add(filter)) {
                    LOGGER.warn("Spell combat target filter {} threw; ignoring it", filter.getClass().getName(), e);
                }
            }
        }
        return true;
    }

    @Override
    public void performRangedAttack(@NotNull EntityMaid shooter, @NotNull LivingEntity target, float distanceFactor) {
    }


    @Override
    public boolean canSee(EntityMaid maid, @NotNull LivingEntity target) {
        // 先比距离：射程外的目标不必跑压制区查询、友军解析和外部过滤器。
        double maxRange = SPELL_RANGE * 1.2D;
        return maid.distanceToSqr(target) <= maxRange * maxRange
            && isValidSpellCombatTarget(maid, target)
            && maid.hasLineOfSight(target);
    }

    @Override
    public @NotNull AABB searchDimension(EntityMaid maid) {
        float searchRange = SPELL_RANGE;
        return maid.hasRestriction()
            ? new AABB(maid.getRestrictCenter()).inflate(searchRange)
            : maid.getBoundingBox().inflate(searchRange);
    }

    @Override
    public float searchRadius(@NotNull EntityMaid maid) {
        return SPELL_RANGE;
    }

    @Override
    public boolean hasExtraAttack(@NotNull EntityMaid maid, @NotNull Entity target) {
        return hasSpellBook(maid) && target instanceof LivingEntity livingTarget && maid.distanceTo(target) <= SPELL_RANGE && isValidSpellCombatTarget(maid, livingTarget);
    }

    @Override
    public @NotNull List<Pair<String, Predicate<EntityMaid>>> getConditionDescription(@NotNull EntityMaid maid) {
        return Lists.newArrayList(
                Pair.of("spell_book", this::hasSpellBook)
        );
    }

    @Override
    public boolean isWeapon(@NotNull EntityMaid maid, @NotNull ItemStack stack) {
        // 法术书和近战武器都被认为是武器
        return true;
    }

    /**
     * 检查女仆是否装备了法术书（检查副手、主手和背包）
     */
    boolean hasSpellBook(EntityMaid maid) {
        return true;
    }

    /**
     * 检查目标是否距离过远
     */
    boolean farAway(LivingEntity target, EntityMaid maid) {
        return maid.distanceTo(target) > this.searchRadius(maid);
    }

    protected static LivingEntity resolveIronsSpellbooksOwnerCastTarget(EntityMaid maid, LivingEntity fallbackTarget) {
        if (fallbackTarget != maid.getOwner() || !IronsSpellbooksCompat.isLoaded()) {
            return fallbackTarget;
        }
        LivingEntity origin = IronsSpellbooksDataBridge.getOriginTarget(maid);
        return origin instanceof LivingEntity ? origin : fallbackTarget;
    }

    protected static boolean isIronsSpellbooksSpecialCase(EntityMaid maid) {
        if (!IronsSpellbooksCompat.isLoaded()) {
            return false;
        }
        return IronsSpellbooksDataBridge.isSpecialOwnerCastCase(maid);
    }

    /**
     * 统一的法术战斗行为控制器
     * 负责管理SimplifiedSpellCaster，并确保目标同步
     */
    static class SpellCombatBehavior extends Behavior<EntityMaid> {
        private SimplifiedSpellCaster currentSpellCaster;
        private final boolean ridePose;

        protected SpellCombatBehavior(boolean ridePose) {
            super(Map.of(
                MemoryModuleType.ATTACK_TARGET, MemoryStatus.VALUE_PRESENT,
                MemoryModuleType.LOOK_TARGET, MemoryStatus.REGISTERED
            ));
            this.ridePose = ridePose;
        }

        @Override
        protected boolean checkExtraStartConditions(@NotNull ServerLevel level, EntityMaid maid) {
            if (ridePose && !isRidePoseSpellcastingEnabled(maid)) {
                return false;
            }
            LivingEntity target = maid.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
            if (!IAuthoritativeHealth.combatAlive(target)
                    || !SpellCombatMeleeTask.isValidSpellCombatTarget(maid, target)) {
                return false;
            }

            double distance = maid.distanceTo(target);
            return distance <= SPELL_RANGE;
        }

        @Override
        protected boolean canStillUse(@NotNull ServerLevel level, @NotNull EntityMaid maid, long gameTime) {
            return checkExtraStartConditions(level, maid);
        }

        @Override
        protected void start(@NotNull ServerLevel level, @NotNull EntityMaid maid, long gameTime) {
            // 不再清理LookTarget，让CombatLookControlTask处理
            // SimplifiedSpellCaster.clearLookTarget(maid);

            // 创建SpellCaster并设置初始目标
            this.currentSpellCaster = new SimplifiedSpellCaster(maid);

            LivingEntity target = maid.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
            target = resolveIronsSpellbooksOwnerCastTarget(maid, target);
            if (!(target instanceof Player)) {
                this.currentSpellCaster.setTarget(target);
            }
        }


        @Override
        protected void tick(@NotNull ServerLevel level, @NotNull EntityMaid maid, long gameTime) {
            // 不再主动清理LookTarget，让CombatLookControlTask统一管理
            // SimplifiedSpellCaster.clearLookTarget(maid);
            if (currentSpellCaster != null) {
                // 确保目标同步 - 这是唯一的目标更新点
                LivingEntity currentTarget = maid.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
                if (!(currentTarget instanceof Player)) {
                    currentSpellCaster.setTarget(currentTarget);
                    currentSpellCaster.melee_tick();
                }
            }
        }

        @Override
        protected void stop(@NotNull ServerLevel level, @NotNull EntityMaid maid, long gameTime) {
            // 停止和清理SpellCaster
            if (currentSpellCaster != null) {
                currentSpellCaster = null;
            }
        }
    }

    /**
     * 战斗状态下的视线控制任务
     * 高优先级任务，确保女仆在战斗时只看向攻击目标，不会看向玩家
     * 特殊情况：当女仆释放蓝色音符标记的铁魔法法术时，允许看向主人
     */
    static class CombatLookControlTask extends Behavior<EntityMaid> {
        private final boolean ridePose;

        CombatLookControlTask(boolean ridePose) {
            super(Map.of(
                MemoryModuleType.ATTACK_TARGET, MemoryStatus.VALUE_PRESENT,
                MemoryModuleType.LOOK_TARGET, MemoryStatus.REGISTERED
            ));
            this.ridePose = ridePose;
        }

        @Override
        protected boolean checkExtraStartConditions(@NotNull ServerLevel level, EntityMaid maid) {
            if (ridePose && !isRidePoseSpellcastingEnabled(maid)) {
                return false;
            }
            LivingEntity target = maid.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
            // 如果是铁魔法特殊情况（目标是主人），也允许启动
            if (target instanceof Player && isIronSpellSpecialCase(maid)) {
                return true;
            }
            return IAuthoritativeHealth.combatAlive(target)
                && SpellCombatMeleeTask.isValidSpellCombatTarget(maid, target);
        }

        @Override
        protected boolean canStillUse(@NotNull ServerLevel level, @NotNull EntityMaid maid, long gameTime) {
            return checkExtraStartConditions(level, maid);
        }

        @Override
        protected void tick(@NotNull ServerLevel level, EntityMaid maid, long gameTime) {
            if (ridePose && !isRidePoseSpellcastingEnabled(maid)) {
                return;
            }
            LivingEntity target = maid.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
            if (IAuthoritativeHealth.combatAlive(target)) {
                // 检查是否是铁魔法特殊情况
                if (target instanceof Player && isIronSpellSpecialCase(maid)) {
                    BehaviorUtils.lookAtEntity(maid, target);
                    maid.setYRot(Mth.rotateIfNecessary(maid.getYRot(), maid.yHeadRot, 0.0F));
                    maid.lookAt(EntityAnchorArgument.Anchor.EYES, target.getEyePosition());
                } else if (!(target instanceof Player)) {
                    maid.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
                    BehaviorUtils.lookAtEntity(maid, target);
                    maid.setYRot(Mth.rotateIfNecessary(maid.getYRot(), maid.yHeadRot, 0.0F));
                    maid.lookAt(EntityAnchorArgument.Anchor.EYES, target.getEyePosition());
                }
            }
        }


        @Override
        protected void start(@NotNull ServerLevel level, EntityMaid maid, long gameTime) {
            // 开始时，只有在非特殊情况下才清除干扰视线目标
            LivingEntity target = maid.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
            if (!(target instanceof Player && isIronSpellSpecialCase(maid))) {
                maid.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
            }
        }

        @Override
        protected void stop(@NotNull ServerLevel level, @NotNull EntityMaid maid, long gameTime) {
            // 战斗结束时不做特殊处理，让其他系统接管
        }

        /**
         * 检查是否是铁魔法特殊情况（蓝色音符标记的法术）
         * 这种情况下女仆需要对主人施法，因此应该看向主人
         */
        private boolean isIronSpellSpecialCase(EntityMaid maid) {
            return SpellCombatMeleeTask.isIronsSpellbooksSpecialCase(maid);
        }
    }

    static class SpellStrafingTask extends Behavior<EntityMaid> {
        protected boolean strafingClockwise;
        protected boolean strafingBackwards;
        protected int strafingTime = -1;
        private final double optimalMinDistance = SimplifiedSpellCaster.MELEE_RANGE - 1; // 最佳最小距离
        private final double maxAttackDistance = SPELL_RANGE;
        private final double rangeRange = 1.5;

        public SpellStrafingTask() {
            super(ImmutableMap.of(MemoryModuleType.WALK_TARGET, MemoryStatus.VALUE_ABSENT,
                            MemoryModuleType.LOOK_TARGET, MemoryStatus.REGISTERED,
                            MemoryModuleType.ATTACK_TARGET, MemoryStatus.VALUE_PRESENT,
                            MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES, MemoryStatus.VALUE_PRESENT),
                    1200);
        }


        @Override
        protected boolean checkExtraStartConditions(@NotNull ServerLevel worldIn, EntityMaid maid) {
            LivingEntity target = maid.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
            return IAuthoritativeHealth.combatAlive(target)
                && SpellCombatMeleeTask.isValidSpellCombatTarget(maid, target);
        }

        @Override
        protected void tick(@NotNull ServerLevel worldIn, EntityMaid maid, long gameTime) {
            // 如果女仆处于坐下状态，不执行走位逻辑
            if (maid.isOrderedToSit()) {
                return;
            }

            maid.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).ifPresent((target) -> {
                if(!SpellCombatMeleeTask.isValidSpellCombatTarget(maid, target)) {
                    stop(worldIn, maid, gameTime);
                    return;
                }
                double distance = maid.distanceTo(target);
                double optimalMaxDistance = this.optimalMinDistance + this.rangeRange; // 最佳最大距离

                // 如果在攻击距离内且能看到目标，开始计时
                if (distance < this.maxAttackDistance && maid.canSee(target)) {
                    ++this.strafingTime;
                } else {
                    this.strafingTime = -1;
                }

                // 随机改变走位方向，增加不可预测性
                if (this.strafingTime >= 20) {
                    if (maid.getRandom().nextFloat() < 0.3) {
                        this.strafingClockwise = !this.strafingClockwise;
                    }
                    if (maid.getRandom().nextFloat() < 0.3) {
                        this.strafingBackwards = !this.strafingBackwards;
                    }
                    this.strafingTime = 0;
                }

                // 执行走位逻辑
                if (this.strafingTime > -1) {
                    if (distance > optimalMaxDistance) {
                        this.strafingBackwards = false;
                    } else if (distance < optimalMinDistance) {
                        this.strafingBackwards = true;
                    }

                    float forwardSpeed = this.strafingBackwards ? -0.7F : 0.7F;
                    float strafeSpeed = this.strafingClockwise ? 0.7F : -0.7F;

                    maid.getMoveControl().strafe(forwardSpeed, strafeSpeed);
                    maid.setYRot(Mth.rotateIfNecessary(maid.getYRot(), maid.yHeadRot, 0.0F));
                }


            });
        }

        @Override
        protected void start(@NotNull ServerLevel worldIn, EntityMaid entityIn, long gameTimeIn) {
            entityIn.setSwingingArms(true);
        }

        @Override
        protected void stop(@NotNull ServerLevel worldIn, EntityMaid entityIn, long gameTimeIn) {
            entityIn.setSwingingArms(false);
            entityIn.getMoveControl().strafe(0, 0);
        }

        @Override
        protected boolean canStillUse(@NotNull ServerLevel worldIn, @NotNull EntityMaid entityIn, long gameTimeIn) {
            return this.checkExtraStartConditions(worldIn, entityIn);
        }
    }
}
