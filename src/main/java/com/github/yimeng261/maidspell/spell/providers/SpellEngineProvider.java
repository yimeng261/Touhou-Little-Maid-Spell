package com.github.yimeng261.maidspell.spell.providers;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.Config;
import com.github.yimeng261.maidspell.api.ISpellBookProvider;
import com.github.yimeng261.maidspell.compat.spell_engine.MaidCastPlan;
import com.github.yimeng261.maidspell.compat.spell_engine.MaidSpellEngineCastController;
import com.github.yimeng261.maidspell.compat.spell_engine.SpellEngineBridge;
import com.github.yimeng261.maidspell.spell.data.MaidSpellEngineSpellData;
import com.github.yimeng261.maidspell.utils.IdMatcher;
import com.mojang.logging.LogUtils;
import net.minecraft.core.Holder;
import net.minecraft.world.item.ItemStack;
import net.spell_engine.api.spell.Spell;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Spell Engine 的法术提供者：女仆带着有法术容器的物品（法杖、剑、法术书等）时施放容器里的主动法术。
 * 支持瞬发、吟唱与引导，不施放蓄力法术；不扣符文与耐久，冷却取法术自带的冷却值，法术没有冷却时按它的吟唱时长折算。
 */
public class SpellEngineProvider extends ISpellBookProvider<MaidSpellEngineSpellData, Holder<Spell>> {
    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * 本模组调用的是 Spell Engine 的内部实现，它改版后可能对不上；出错后整个提供者停用，免得每次施法都抛错
     */
    private volatile boolean disabled = false;

    /** 按配置列表实例缓存的黑名单；重载配置时列表会整个换掉，据此失效 */
    private List<String> blacklistSource;
    private IdMatcher blacklist = IdMatcher.empty();

    @SuppressWarnings("unchecked")
    public SpellEngineProvider() {
        super(MaidSpellEngineSpellData::getOrCreate, MaidSpellEngineSpellData::get,
                MaidSpellEngineSpellData::remove, MaidSpellEngineSpellData::clearAll,
                (Class<Holder<Spell>>) (Class<?>) Holder.class);
    }

    @Override
    protected List<Holder<Spell>> collectSpellFromSingleSpellBook(ItemStack spellBook, EntityMaid maid) {
        if (disabled) {
            return List.of();
        }
        try {
            return SpellEngineBridge.castableSpells(spellBook, maid.level());
        } catch (LinkageError e) {
            disable(maid, e);
            return List.of();
        }
    }

    @Override
    public boolean isSpellBook(ItemStack itemStack) {
        if (disabled || itemStack == null || itemStack.isEmpty()) {
            return false;
        }
        try {
            return SpellEngineBridge.hasSpellContainer(itemStack);
        } catch (LinkageError e) {
            disable(null, e);
            return false;
        }
    }

    @Override
    protected void initiateCasting(EntityMaid maid) {
        if (disabled) {
            return;
        }
        MaidSpellEngineSpellData data = getData(maid);
        try {
            List<MaidCastPlan> plans = castablePlans(maid, data);
            if (plans.isEmpty()) {
                return;
            }
            MaidCastPlan plan = plans.get(maid.getRandom().nextInt(plans.size()));
            controllerOf(data).begin(maid, plan);
        } catch (LinkageError e) {
            disable(maid, e);
        } catch (RuntimeException e) {
            abortCast(maid, data, e);
        }
    }

    /** 这一轮可以施放的法术及其对象：去重、去掉黑名单与冷却中的，再按意图与射程筛选 */
    private List<MaidCastPlan> castablePlans(EntityMaid maid, MaidSpellEngineSpellData data) {
        List<MaidCastPlan> plans = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Holder<Spell> entry : collectSpellFromAvailableSpellBooks(maid)) {
            String spellId = SpellEngineBridge.spellId(entry);
            if (spellId.isEmpty() || !seen.add(spellId) || isBlacklisted(spellId) || data.isSpellOnCooldown(spellId)) {
                continue;
            }
            String groupKey = SpellEngineBridge.cooldownGroupKey(entry.value());
            if (groupKey != null && data.isSpellOnCooldown(groupKey)) {
                continue;
            }
            MaidCastPlan plan = SpellEngineBridge.plan(maid, entry, data.getTarget());
            if (plan != null) {
                plans.add(plan);
            }
        }
        return plans;
    }

    private MaidSpellEngineCastController controllerOf(MaidSpellEngineSpellData data) {
        MaidSpellEngineCastController controller = data.getController();
        if (controller == null) {
            controller = new MaidSpellEngineCastController(this::updatePreciseOrientation);
            data.setController(controller);
        }
        return controller;
    }

    @Override
    public void processContinuousCasting(EntityMaid maid) {
        MaidSpellEngineSpellData data = getExistingData(maid);
        if (data == null || disabled || !data.isCasting()) {
            return;
        }
        try {
            data.getController().tick(maid);
        } catch (LinkageError e) {
            disable(maid, e);
        } catch (RuntimeException e) {
            abortCast(maid, data, e);
        }
    }

    @Override
    public void stopCasting(EntityMaid maid) {
        MaidSpellEngineSpellData data = getExistingData(maid);
        if (data == null || !data.isCasting()) {
            return;
        }
        try {
            data.getController().interrupt(maid);
        } catch (LinkageError e) {
            disable(maid, e);
        } catch (RuntimeException e) {
            abortCast(maid, data, e);
        }
    }

    /** 对自己或主人施放的辅助法术不该随敌人倒下而中断；伤害法术的锁定对象失效由控制器自己判断 */
    @Override
    public boolean shouldStopWhenTargetInvalid(EntityMaid maid) {
        MaidSpellEngineSpellData data = getExistingData(maid);
        MaidSpellEngineCastController controller = data == null ? null : data.getController();
        MaidCastPlan plan = controller == null ? null : controller.plan();
        return plan == null || plan.harmful();
    }

    private boolean isBlacklisted(String spellId) {
        List<String> source = Config.ironsSpellBlacklist;
        if (source != blacklistSource) {
            blacklist = IdMatcher.from(source);
            blacklistSource = source;
        }
        return blacklist.matches(spellId);
    }

    private void disable(EntityMaid maid, LinkageError error) {
        disabled = true;
        LOGGER.error("Spell Engine compatibility disabled: the installed Spell Engine does not match the version "
                + "this mod was built against (maid {})", maid == null ? "n/a" : maid.getUUID(), error);
    }

    private static void abortCast(EntityMaid maid, MaidSpellEngineSpellData data, RuntimeException error) {
        MaidSpellEngineCastController controller = data.getController();
        if (controller != null && controller.isCasting()) {
            try {
                controller.interrupt(maid);
            } catch (RuntimeException | LinkageError secondary) {
                // 收尾本身也出错时换一个新的控制器，丢掉卡住的读条
                data.setController(null);
            }
        }
        LOGGER.warn("Spell Engine cast aborted for maid {}", maid.getUUID(), error);
    }
}
