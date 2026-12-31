package com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.winefox;

import com.github.yimeng261.maidspell.Global;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.MobRecasts;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.capabilities.magic.SummonManager;
import io.redspace.ironsspellbooks.capabilities.magic.SyncedSpellData;
import io.redspace.ironsspellbooks.capabilities.magic.TargetEntityCastData;
import io.redspace.ironsspellbooks.entity.mobs.IMagicSummon;
import io.redspace.ironsspellbooks.network.casting.SyncEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** 星之魔女在铁魔法 3.x 下的施法、重施、召唤清理与同步桥接。 */
public final class WinefoxCastBridge {
    private final MagicalWinefoxBossEntity boss;
    private final @Nullable MobRecasts mobRecasts;

    private boolean wasCasting;
    private boolean wasSwordCombo;
    private String castingSpellId = "";
    private int castTicksRemaining;

    public WinefoxCastBridge(MagicalWinefoxBossEntity boss) {
        this.boss = boss;
        this.mobRecasts = boss.level().isClientSide ? null : new MobRecasts(boss, boss.getMagicData());
    }

    public boolean startSpell(AbstractSpell spell, int spellLevel, @Nullable LivingEntity selected,
                              boolean needsTargetData, boolean copy) {
        MagicData magicData = boss.getMagicData();
        if (!copy && needsTargetData && selected != null) {
            // 必须在 initiateCastSpell 之前写入，供其内部的 onServerPreCast 读取。
            magicData.setAdditionalCastData(new TargetEntityCastData(selected));
        }
        boss.initiateCastSpell(spell, spellLevel);
        if (!boss.isCasting()) {
            return false;
        }
        if (!copy) {
            return true;
        }
        try {
            spell.onCast(boss.level(), spellLevel, boss, CastSource.MOB, magicData);
            if (spell.getCastType() == CastType.CONTINUOUS) {
                // 部分 3.x 持续法术（如烈焰风暴）只在服务端施法刻里生效，需要补推首个施法刻。
                magicData.handleCastDuration();
                spell.onServerCastTick(boss.level(), spellLevel, boss, magicData);
            }
        } finally {
            if (mobRecasts != null) {
                mobRecasts.remove(spell.getSpellId());
            }
            boss.castComplete();
        }
        return true;
    }

    public void beforeCustomServerAiStep() {
        if (mobRecasts != null) {
            mobRecasts.tick();
        }
        wasCasting = boss.isCasting();
        wasSwordCombo = boss.isSwordPrisonComboActive();
        castingSpellId = boss.getMagicData().getCastingSpellId();
        castTicksRemaining = boss.getMagicData().getCastDurationRemaining();
    }

    public void afterCustomServerAiStep() {
        if (wasCasting && !boss.isCasting() && castTicksRemaining <= 1) {
            if (mobRecasts != null) {
                mobRecasts.released(castingSpellId);
            }
            if (boss.isBattleActive() && !boss.isTransitioning()) {
                boss.onSpellReleased(castingSpellId, wasSwordCombo, false);
            }
        }
    }

    public void onCancelCast() {
        // 3.x 只在 castingSpell 非空时复位，读档残影需要额外清除同步标志。
        clearStaleCasting("cancel");
    }

    public void clearStaleCasting(String reason) {
        if (boss.level().isClientSide || !boss.isCasting()) {
            return;
        }
        SyncedSpellData synced = boss.getMagicData().getSyncedData();
        synced.setIsCasting(false, synced.getCastingSpellId(), synced.getCastingSpellLevel(),
                synced.getCastingEquipmentSlot());
        boss.recordStaleCastClear();
        Global.LOGGER.warn("Cleared stale Winefox cast ({}): {} level={} entity={}",
                reason, synced.getCastingSpellId(), synced.getCastingSpellLevel(), boss.getUUID());
    }

    public void resetCastingOnLoad() {
        if (!boss.level().isClientSide && boss.isCasting()) {
            boss.getMagicData().resetCastingState();
        }
    }

    /** 3.x 只在状态变化时同步施法，新追踪者需要主动补发当前状态。 */
    public void resendCastingStateTo(ServerPlayer player) {
        if (boss.level().isClientSide || !boss.isCasting()) {
            return;
        }
        PacketDistributor.sendToPlayer(player, new SyncEntityDataPacket(boss.getMagicData().getSyncedData(), boss));
    }

    public void clearSummonsAndRecasts(ServerLevel serverLevel) {
        for (UUID uuid : SummonManager.getSummons(boss)) {
            Entity summon = serverLevel.getEntity(uuid);
            if (summon instanceof IMagicSummon magicSummon) {
                magicSummon.onUnSummon();
            } else if (summon != null) {
                summon.discard();
            }
        }
        if (mobRecasts != null) {
            mobRecasts.clear();
        }
    }
}
