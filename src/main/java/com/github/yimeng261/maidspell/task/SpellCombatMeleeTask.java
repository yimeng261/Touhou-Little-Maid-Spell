package com.github.yimeng261.maidspell.task;

import com.github.yimeng261.maidspell.utils.MaidSuppressionZone;
import com.github.tartaricacid.touhoulittlemaid.api.entity.IMaid;
import com.github.tartaricacid.touhoulittlemaid.api.task.IRangedAttackTask;
import com.github.tartaricacid.touhoulittlemaid.api.task.IAttackTask;
import com.github.tartaricacid.touhoulittlemaid.compat.gun.common.GunCommonUtil;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.brain.task.MaidRangedWalkToTarget;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.init.InitSounds;
import com.github.tartaricacid.touhoulittlemaid.util.SoundUtil;
import com.github.yimeng261.maidspell.compat.MaidSpellAllyResolver;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.IronsSpellbooksCompat;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.IronsSpellbooksDataBridge;
import com.github.yimeng261.maidspell.api.IAuthoritativeHealth;
import com.github.yimeng261.maidspell.item.MaidSpellItems;
import com.github.yimeng261.maidspell.spell.SimplifiedSpellCaster;
import com.github.yimeng261.maidspell.spell.manager.BaubleStateManager;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.Lists;
import com.mojang.datafixers.util.Pair;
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
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * 法术战斗任务 - 统一的索敌和战斗管理
 * 实现IRangedAttackTask接口，为女仆提供法术攻击能力和混合战斗模式
 * 负责统一的目标搜索、验证和管理
 */
public class SpellCombatMeleeTask implements IRangedAttackTask {
    @SuppressWarnings("unused")
    private static final Logger LOGGER = LogUtils.getLogger();
    @SuppressWarnings("removal")
    public static final ResourceLocation UID = new ResourceLocation("maidspell", "spell_combat_melee");
    private static final MutableComponent NAME = Component.translatable("task.maidspell.spell_combat");
    private static float SPELL_RANGE;

    public static void setSpellRange(Float range){
        SPELL_RANGE = range;
    }

    @Override
    public boolean enableLookAndRandomWalk(@NotNull EntityMaid maid) {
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



    @Override
    public @NotNull List<Pair<Integer, BehaviorControl<? super EntityMaid>>> createBrainTasks(@NotNull EntityMaid maid) {
        // 使用自定义索敌方法，排除自己召唤的 Goety 召唤物
        BehaviorControl<EntityMaid> supplementedTask = StartAttacking.create(this::hasSpellBook, this::findValidAttackTarget);
        BehaviorControl<EntityMaid> findTargetTask = StopAttackingIfTargetInvalid.create(target -> farAway(target, maid) || !SpellCombatMeleeTask.isValidSpellCombatTarget(maid, target));
        BehaviorControl<EntityMaid> moveToTargetTask = MaidRangedWalkToTarget.create(0.6f);
        BehaviorControl<EntityMaid> spellCastingTask = createSpellCastingBehavior(false);
        BehaviorControl<EntityMaid> strafingTask = createStrafingBehavior();
        // 添加高优先级的视线控制任务，阻止女仆看向玩家
        BehaviorControl<EntityMaid> lookControlTask = new CombatLookControlTask();

        List<Pair<Integer, BehaviorControl<? super EntityMaid>>> tasks = Lists.newArrayList(
                Pair.of(1, lookControlTask),      // 最高优先级，控制视线
                Pair.of(2, supplementedTask),     // 提高战斗行为优先级
                Pair.of(2, findTargetTask),
                Pair.of(2, moveToTargetTask),
                Pair.of(2, spellCastingTask),
                Pair.of(2, strafingTask)
        );
        if (GunCommonUtil.isInstalled()) {
            // Let the spell behavior start casting before the gun behavior checks the casting state.
            tasks.add(Pair.of(5, new SpellCombatGunBehavior(this)));
        }
        return tasks;
    }

    protected BehaviorControl<EntityMaid> createStrafingBehavior() {
        return new SpellStrafingTask();
    }

    /**
     * Sitting or riding maids normally use Touhou Little Maid's ride-work
     * activity, which does not include the regular work behaviors. Add a
     * stationary combat set for the range table while keeping movement disabled.
     */
    @Override
    public @NotNull List<Pair<Integer, BehaviorControl<? super EntityMaid>>> createRideBrainTasks(@NotNull EntityMaid maid) {
        BehaviorControl<EntityMaid> supplementedTask = StartAttacking.create(this::canCastWhileRiding, this::findValidAttackTarget);
        BehaviorControl<EntityMaid> findTargetTask = StopAttackingIfTargetInvalid.create(target ->
                !isRideSpellcastingEnabled(maid)
                    || farAway(target, maid)
                    || !SpellCombatMeleeTask.isValidSpellCombatTarget(maid, target));
        BehaviorControl<EntityMaid> spellCastingTask = createSpellCastingBehavior(true);
        BehaviorControl<EntityMaid> lookControlTask = new CombatLookControlTask(true);

        return Lists.newArrayList(
            Pair.of(1, lookControlTask),
            Pair.of(2, supplementedTask),
            Pair.of(2, findTargetTask),
            Pair.of(2, spellCastingTask)
        );
    }

    protected BehaviorControl<EntityMaid> createSpellCastingBehavior(boolean rideActivity) {
        return new SpellCombatBehavior(rideActivity);
    }

    protected static boolean isRideSpellcastingEnabled(EntityMaid maid) {
        return (maid.isMaidInSittingPose() || maid.isPassenger())
            && BaubleStateManager.hasBauble(maid, MaidSpellItems.SPELL_RANGE_TABLE);
    }

    private boolean canCastWhileRiding(EntityMaid maid) {
        return isRideSpellcastingEnabled(maid) && hasSpellBook(maid);
    }
    
    /**
     * 自定义索敌方法，排除女仆自己召唤的 Goety 召唤物
     */
    protected Optional<? extends LivingEntity> findValidAttackTarget(EntityMaid maid) {
        return IAttackTask.findFirstValidAttackTarget(maid)
                .filter(target -> isValidSpellCombatTarget(maid, target));
    }

    protected static boolean isValidSpellCombatTarget(EntityMaid maid, LivingEntity target) {
        if (maid == null || target == null || target instanceof Player) {
            return false;
        }
        // 压制区里的女仆不参与战斗。
        if (MaidSuppressionZone.suppresses(maid)) {
            return false;
        }
        // 坐姿待机中的 IMaid（待机中的星之魔女就是这种）不是战斗目标：
        // 待机只认玩家递来的邀战物，女仆主动索敌会把她提前叫起来。
        // 事件那边也拦了一道（见 WinefoxNonLethalGuard）；这里挡进谓词里，
        // 索敌才会继续去找下一个目标，而不是被最近的那一个卡住。
        if (target instanceof IMaid sitting && sitting.isMaidInSittingPose()) {
            return false;
        }
        return !MaidSpellAllyResolver.areFriendly(maid, target);
    }

    @Override
    public void performRangedAttack(@NotNull EntityMaid shooter, @NotNull LivingEntity target, float distanceFactor) {
    }


    @Override
    public boolean canSee(EntityMaid maid, @NotNull LivingEntity target) {
        if (!isValidSpellCombatTarget(maid, target)) {
            return false;
        }
        double maxRange = SPELL_RANGE * 1.2D;
        return maid.distanceToSqr(target) <= maxRange * maxRange && maid.hasLineOfSight(target);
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
        return hasSpellBook(maid) && target instanceof LivingEntity livingTarget && isValidSpellCombatTarget(maid, livingTarget) && maid.distanceTo(target) <= SPELL_RANGE;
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
        private final boolean rideActivity;

        public SpellCombatBehavior() {
            this(false);
        }

        protected SpellCombatBehavior(boolean rideActivity) {
            super(Map.of(
                MemoryModuleType.ATTACK_TARGET, MemoryStatus.VALUE_PRESENT,
                MemoryModuleType.LOOK_TARGET, MemoryStatus.REGISTERED
            ));
            this.rideActivity = rideActivity;
        }

        @Override
        protected boolean checkExtraStartConditions(@NotNull ServerLevel level, EntityMaid maid) {
            if (rideActivity && !isRideSpellcastingEnabled(maid)) {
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
     * 特殊情况：当女仆释放标记的铁魔法法术时，允许看向主人
     */
    static class CombatLookControlTask extends Behavior<EntityMaid> {
        private final boolean rideActivity;

        CombatLookControlTask() {
            this(false);
        }

        CombatLookControlTask(boolean rideActivity) {
            super(Map.of(
                MemoryModuleType.ATTACK_TARGET, MemoryStatus.VALUE_PRESENT,
                MemoryModuleType.LOOK_TARGET, MemoryStatus.REGISTERED
            ));
            this.rideActivity = rideActivity;
        }

        @Override
        protected boolean checkExtraStartConditions(@NotNull ServerLevel level, EntityMaid maid) {
            if (rideActivity && !isRideSpellcastingEnabled(maid)) {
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
            if (rideActivity && !isRideSpellcastingEnabled(maid)) {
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
