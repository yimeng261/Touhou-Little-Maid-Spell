package com.github.yimeng261.maidspell.compat.irons_spellbooks;

import com.github.yimeng261.maidspell.mixin.iss.accessor.MagicDataAccessor;
import com.github.yimeng261.maidspell.mixin.iss.accessor.PlayerRecastsAccessor;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.util.Utils;
import io.redspace.ironsspellbooks.capabilities.magic.MultiTargetEntityCastData;
import io.redspace.ironsspellbooks.capabilities.magic.PlayerRecasts;
import io.redspace.ironsspellbooks.capabilities.magic.RecastInstance;
import io.redspace.ironsspellbooks.damage.DamageSources;
import io.redspace.ironsspellbooks.entity.spells.wall_of_fire.WallOfFireEntity;
import io.redspace.ironsspellbooks.spells.ender.TeleportSpell;
import io.redspace.ironsspellbooks.spells.fire.WallOfFireSpell;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Iron's 3.x only. A mob must never call the final recast callback with a null ServerPlayer. */
public final class MobRecasts {
    /**
     * 这些法术的 recast 语义不是“继续攻击”，而是提前结束召唤/传送门等玩家态功能。
     * 女仆没有 ServerPlayer，上游 onRecastFinished 不能安全复用，所以只保留首段效果。
     */
    private static final Set<String> FIRST_CAST_ONLY = Set.of(
        "irons_spellbooks:raise_dead",
        "irons_spellbooks:summon_swords",
        "irons_spellbooks:summon_horse",
        "irons_spellbooks:summon_vex",
        "irons_spellbooks:summon_polar_bear",
        "irons_spellbooks:portal"
    );

    public static boolean canRepeat(String id) {
        return !FIRST_CAST_ONLY.contains(id);
    }

    private final LivingEntity caster;
    private final PlayerRecasts recasts;
    private final Map<String, Long> expiry = new HashMap<>();

    public MobRecasts(LivingEntity caster, MagicData data) {
        this.caster = caster;
        ((MagicDataAccessor) data).maidspell$setMob(false);
        this.recasts = data.getPlayerRecasts();
    }

    public void released(String id) {
        var window = recasts.getRecastInstance(id);
        if (window == null) return;
        if (!canRepeat(id)) {
            remove(id);
            return;
        }
        // A new RecastInstance already deducted the initial release.
        if (expiry.containsKey(id)) {
            if (window.getRemainingRecasts() <= 1) {
                remove(id);
                finish(caster, SpellRegistry.getSpell(id), window);
                return;
            }
            recasts.decrementRecastCount(id);
        }
        expiry.put(id, caster.level().getGameTime() + window.getTicksToLive());
    }

    public void tick() {
        if (expiry.isEmpty()) return;
        long now = caster.level().getGameTime();
        var it = expiry.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            if (now < entry.getValue()) continue;
            it.remove();
            var window = lookup().remove(entry.getKey());
            if (window != null) finish(caster, SpellRegistry.getSpell(entry.getKey()), window);
        }
    }

    public void remove(String id) {
        lookup().remove(id);
        expiry.remove(id);
    }

    public void clear() {
        lookup().clear();
        expiry.clear();
    }

    private Map<String, RecastInstance> lookup() {
        return ((PlayerRecastsAccessor) recasts).maidspell$getRecastLookup();
    }

    public static void finish(LivingEntity caster, AbstractSpell spell, RecastInstance recast) {
        if (spell instanceof WallOfFireSpell wall) {
            finishWallOfFire(caster, wall, recast);
        } else if ("irons_spellbooks:thunder_step".equals(spell.getSpellId())) {
            finishThunderStep(caster, spell, recast);
        }
    }

    private static void finishWallOfFire(LivingEntity caster, WallOfFireSpell spell, RecastInstance recast) {
        if (!(recast.getCastData() instanceof WallOfFireSpell.FireWallData fireWallData) || fireWallData.anchorPoints.isEmpty()) {
            return;
        }
        Level level = caster.level();
        if (fireWallData.anchorPoints.size() == 1) {
            spell.addAnchor(fireWallData, level, caster, recast);
        }

        WallOfFireEntity fireWall = new WallOfFireEntity(level, caster, fireWallData.anchorPoints, spell.getSpellPower(recast.getSpellLevel(), caster));
        Vec3 origin = Vec3.ZERO;
        for (Vec3 anchor : fireWallData.anchorPoints) {
            origin = origin.add(anchor);
        }
        origin = origin.scale(1.0 / fireWallData.anchorPoints.size());
        fireWall.setPos(origin);
        level.addFreshEntity(fireWall);
    }

    private static void finishThunderStep(LivingEntity caster, AbstractSpell spell, RecastInstance recast) {
        if (!(caster.level() instanceof ServerLevel serverLevel)
            || !(recast.getCastData() instanceof MultiTargetEntityCastData targetData)
            || targetData.getTargets().isEmpty()) {
            return;
        }

        Entity orb = serverLevel.getEntity(targetData.getTargets().get(0));
        if (orb == null) {
            return;
        }

        Vec3 dest = TeleportSpell.solveTeleportDestination(serverLevel, caster, orb.blockPosition(), orb.position());
        Vec3 travel = dest.subtract(caster.position());
        if (travel.lengthSqr() < 32 * 32) {
            zapEntitiesBetween(caster, spell, recast.getSpellLevel(), dest);
        }
        if (caster.isPassenger()) {
            caster.stopRiding();
        }
        Utils.handleSpellTeleport(spell, caster, dest);
        caster.resetFallDistance();
        orb.discard();
    }

    private static void zapEntitiesBetween(LivingEntity caster, AbstractSpell spell, int spellLevel, Vec3 blockEnd) {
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
}
