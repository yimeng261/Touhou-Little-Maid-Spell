package com.github.yimeng261.maidspell.compat.spell_engine;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.api.MaidSpellHooks;
import net.minecraft.core.Holder;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.level.Level;
import net.spell_engine.api.spell.Spell;
import net.spell_engine.fx.ReleaseFx;
import net.spell_engine.internals.SpellExecution;
import net.spell_engine.internals.SpellParameters;
import net.spell_engine.internals.casting.SpellCast;
import net.spell_engine.internals.delivery.SpellDelivery;
import net.spell_engine.internals.target.SpellIntents;
import net.spell_engine.internals.target.SpellTarget;
import net.spell_engine.utils.SoundHelper;
import net.spell_power.api.SpellPower;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * 女仆的 Spell Engine 施法控制器，一只女仆一个。
 * <p>
 * Spell Engine 的玩家施法入口只认玩家，这里按女仆的节奏自己走完一次施法：瞬发直接生效，
 * 吟唱等读条走完再生效，引导在读条期间按法术声明的次数分批生效。不扣符文、耐久与饥饿，
 * 冷却写进本模组的冷却表。
 */
public final class MaidSpellEngineCastController {
    /** 冷却的下限，也是这次施放没有打出任何效果时写入的冷却，免得女仆每个攻击间隔都重放同一个法术 */
    public static final int MINIMUM_COOLDOWN_TICKS = 20;

    private enum Stage {
        IDLE,
        /** 吟唱读条，走完后生效一次 */
        WIND_UP,
        /** 引导，读条期间分批生效 */
        CHANNEL
    }

    private final BiConsumer<EntityMaid, LivingEntity> orientation;

    private Stage stage = Stage.IDLE;
    @Nullable
    private MaidCastPlan plan;
    @Nullable
    private SpellCast.Process process;
    private int pulsesFired;
    private int pulsesLanded;
    /** 上一次索敌的结果，带粘性瞄准的法术在视线落空时沿用 */
    private SpellTarget.SearchResult lastTargets = SpellTarget.SearchResult.empty();

    /**
     * @param orientation 把女仆的朝向立刻对准某个实体；法术按施法者的视线索敌和发射
     */
    public MaidSpellEngineCastController(BiConsumer<EntityMaid, LivingEntity> orientation) {
        this.orientation = orientation;
    }

    public boolean isCasting() {
        return stage != Stage.IDLE;
    }

    /** 正在进行的施法进程，空闲时为空 */
    @Nullable
    public SpellCast.Process process() {
        return process;
    }

    @Nullable
    public MaidCastPlan plan() {
        return plan;
    }

    /**
     * 开始一次施法。瞬发法术在本次调用里生效并结束；需要读条的法术进入施法状态，之后每刻调用 {@link #tick}。
     */
    public void begin(EntityMaid maid, MaidCastPlan newPlan) {
        if (isCasting()) {
            return;
        }
        plan = newPlan;
        pulsesFired = 0;
        pulsesLanded = 0;
        lastTargets = SpellTarget.SearchResult.empty();
        Holder<Spell> entry = newPlan.spell();
        Spell spell = entry.value();
        faceSubject(maid);

        boolean channeled = SpellParameters.isChanneled(spell);
        SpellCast.Duration duration = SpellParameters.getCastTimeDetails(maid, spell);
        if (duration.length() <= 0 || (!channeled && SpellParameters.isInstantCast(entry, maid))) {
            fireOnce(maid);
            reset(maid);
            return;
        }

        process = new SpellCast.Process(maid, entry, null, duration.speed(), duration.length(), maid.level().getGameTime());
        stage = channeled ? Stage.CHANNEL : Stage.WIND_UP;
        MaidCastProcessSync.declare(maid, process.fastSyncJSON());
        SoundHelper.playSound(maid.level(), maid, spell.active.cast.start_sound);
    }

    /** 推进一刻读条；施法对象失效时中断 */
    public void tick(EntityMaid maid) {
        if (!isCasting() || plan == null || process == null) {
            return;
        }
        if (!subjectStillValid(maid)) {
            interrupt(maid);
            return;
        }
        faceSubject(maid);
        long now = maid.level().getGameTime();
        boolean elapsed = process.progress(now).ratio() >= 1F;
        if (stage == Stage.CHANNEL) {
            // 生效间隔可以短于一刻，同一刻里到期的批次都要放出去
            while (isCasting() && process.isDue(now)) {
                process.markDue();
                firePulse(maid);
            }
            if (isCasting() && elapsed) {
                finishChannel(maid, 1F);
            }
        } else if (elapsed) {
            fireOnce(maid);
            reset(maid);
        }
    }

    /** 外部中断：已经打出过效果的引导仍然按进度进入冷却，没生效的吟唱不计冷却 */
    public void interrupt(EntityMaid maid) {
        if (!isCasting()) {
            return;
        }
        if (stage == Stage.CHANNEL && pulsesLanded > 0 && process != null) {
            finishChannel(maid, process.progress(maid.level().getGameTime()).ratio());
        } else {
            reset(maid);
        }
    }

    private boolean subjectStillValid(EntityMaid maid) {
        LivingEntity subject = plan.subject();
        return subject == maid || (subject.isAlive() && !subject.isRemoved() && subject.level() == maid.level());
    }

    private void faceSubject(EntityMaid maid) {
        LivingEntity subject = plan.subject();
        if (subject != maid) {
            BehaviorUtils.lookAtEntity(maid, subject);
            orientation.accept(maid, subject);
        }
    }

    /** 瞬发或吟唱完成：整份效果一次打出，投送成功才算一次有效施法 */
    private void fireOnce(EntityMaid maid) {
        MaidCastPlan firedPlan = plan;
        Holder<Spell> entry = firedPlan.spell();
        Level level = maid.level();
        boolean[] reported = {false};
        deliver(maid, 1F, 0, completion -> {
            reported[0] = true;
            if (completion.success()) {
                ReleaseFx.send(level, maid, entry, 1F);
                maid.swing(InteractionHand.MAIN_HAND);
                MaidSpellHooks.onSpellCast(maid, SpellEngineBridge.MOD_ID, firedPlan.spellId(), hookTarget(maid, firedPlan));
                applyCooldown(maid, firedPlan, 1F);
            } else {
                applyMinimumCooldown(maid, firedPlan);
            }
        });
        if (!reported[0]) {
            // 投送没有发生（必须瞄到实体的法术没瞄到目标），或者带延迟、结果稍后才回报：先垫上最短冷却
            applyMinimumCooldown(maid, firedPlan);
        }
    }

    /** 引导的一批：整份效果按批数摊开，间隔短于一刻时把少放的批次补进倍率 */
    private void firePulse(EntityMaid maid) {
        MaidCastPlan firedPlan = plan;
        Holder<Spell> entry = firedPlan.spell();
        Spell spell = entry.value();
        Level level = maid.level();
        float multiplier = SpellParameters.channelValueMultiplier(spell);
        float interval = process.channelInterval(maid);
        if (interval > 0 && interval < 1) {
            multiplier /= interval;
        }
        int pulseIndex = pulsesFired++;
        // 带延迟的投送稍后才回报结果，那时这次引导可能已经结束，接受投送就先记为生效
        boolean delayed = spell.deliver.delay > 0;
        faceSubject(maid);
        boolean accepted = deliver(maid, multiplier, pulseIndex, completion -> {
            if (!completion.success()) {
                return;
            }
            if (!delayed && plan == firedPlan) {
                pulsesLanded++;
            }
            if (spell.active.cast.channelReleaseFx()) {
                ReleaseFx.send(level, maid, entry, 1F);
            }
            MaidSpellHooks.onSpellCast(maid, SpellEngineBridge.MOD_ID, firedPlan.spellId(), hookTarget(maid, firedPlan));
        });
        if (delayed && accepted && plan == firedPlan) {
            pulsesLanded++;
        }
    }

    private void finishChannel(EntityMaid maid, float progress) {
        MaidCastPlan finishedPlan = plan;
        Holder<Spell> entry = finishedPlan.spell();
        if (pulsesLanded > 0) {
            if (!entry.value().active.cast.channelReleaseFx()) {
                ReleaseFx.send(maid.level(), maid, entry, 1F);
            }
            maid.swing(InteractionHand.MAIN_HAND);
            applyCooldown(maid, finishedPlan, progress);
        } else {
            applyMinimumCooldown(maid, finishedPlan);
        }
        reset(maid);
    }

    private boolean deliver(EntityMaid maid, float channelMultiplier, int pulseIndex,
                            Consumer<SpellExecution.DeliveryCompletion> completion) {
        Holder<Spell> entry = plan.spell();
        Spell spell = entry.value();
        SpellTarget.SearchResult targets = resolveTargets(maid);
        SpellExecution.ImpactContext context = new SpellExecution.ImpactContext(
                channelMultiplier, 1F, null,
                SpellPower.getSpellPower(spell.school, maid),
                SpellIntents.focusMode(spell),
                pulseIndex);
        return SpellDelivery.resolveAndDeliver(maid.level(), maid, entry, targets, context, completion);
    }

    /**
     * 伤害法术沿女仆视线索敌，由 Spell Engine 的敌我表筛掉不该打的；
     * 瞄准型辅助法术直接指定受益者，免得视线上恰好站着别的友方。
     */
    private SpellTarget.SearchResult resolveTargets(EntityMaid maid) {
        Holder<Spell> entry = plan.spell();
        Spell spell = entry.value();
        SpellTarget.SearchResult result;
        if (!plan.harmful() && spell.target.type == Spell.Target.Type.AIM) {
            result = SpellTarget.SearchResult.of(List.<Entity>of(plan.subject()));
        } else {
            result = SpellTarget.findTargets(maid, entry, lastTargets, true);
        }
        int cap = spell.target.cap;
        if (cap > 0 && result.entities().size() > cap) {
            List<Entity> nearest = result.entities().stream()
                    .sorted(Comparator.comparingDouble(maid::distanceToSqr))
                    .limit(cap)
                    .toList();
            result = new SpellTarget.SearchResult(nearest, result.location());
        }
        lastTargets = result;
        return result;
    }

    @Nullable
    private static LivingEntity hookTarget(EntityMaid maid, MaidCastPlan firedPlan) {
        return firedPlan.subject() == maid ? null : firedPlan.subject();
    }

    /** 法术自带的冷却（按比例冷却的法术乘以读条进度），连同它所在的共享冷却组一起写入 */
    private static void applyCooldown(EntityMaid maid, MaidCastPlan castPlan, float progress) {
        writeCooldown(maid, castPlan, cooldownTicks(maid, castPlan.spell(), progress));
    }

    /**
     * 一次生效的施法该写入的冷却。法术自己没有冷却时拿它的吟唱时长顶上：这类法术对玩家靠读条限速，
     * 所以取 Spell Engine 给读条算出的时长，与玩家一样计入施法者的急速属性。
     *
     * @param progress 读条走完的比例，只影响按比例冷却的法术
     */
    public static int cooldownTicks(LivingEntity caster, Holder<Spell> entry, float progress) {
        Spell spell = entry.value();
        float seconds = SpellParameters.getCooldownDuration(caster, entry);
        int ticks = 0;
        if (seconds > 0) {
            if (spell.cost.cooldown.proportional) {
                seconds *= Math.clamp(progress, 0F, 1F);
            }
            ticks = Math.round(seconds * 20F);
        } else if (spell.active != null && spell.active.cast != null) {
            ticks = SpellParameters.getCastTimeDetails(caster, spell).length();
        }
        return Math.max(ticks, MINIMUM_COOLDOWN_TICKS);
    }

    private static void applyMinimumCooldown(EntityMaid maid, MaidCastPlan castPlan) {
        writeCooldown(maid, castPlan, MINIMUM_COOLDOWN_TICKS);
    }

    private static void writeCooldown(EntityMaid maid, MaidCastPlan castPlan, int ticks) {
        MaidSpellHooks.applyCooldown(maid, SpellEngineBridge.MOD_ID, castPlan.spellId(), ticks);
        String groupKey = SpellEngineBridge.cooldownGroupKey(castPlan.spell().value());
        if (groupKey != null) {
            MaidSpellHooks.applyCooldown(maid, SpellEngineBridge.MOD_ID, groupKey, ticks);
        }
    }

    private void reset(EntityMaid maid) {
        boolean declared = process != null;
        stage = Stage.IDLE;
        plan = null;
        process = null;
        pulsesFired = 0;
        pulsesLanded = 0;
        lastTargets = SpellTarget.SearchResult.empty();
        if (declared) {
            MaidCastProcessSync.declare(maid, null);
        }
    }
}
