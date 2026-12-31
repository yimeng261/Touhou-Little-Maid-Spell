package com.github.yimeng261.maidspell.mixin.omnira;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.api.MaidSpellAllies;
import com.github.yimeng261.maidspell.compat.omnira.OmniraSpellOwnership;
import com.mcmagic.omnira.spell.SpellCasting;
import com.mcmagic.omnira.spell.entity.SpellEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 女仆的万象爆发不推开、不伤害友军和女仆自己：万象的爆发对范围内所有实体（含施法者）一视同仁。
 * 不含伤害的载荷照常作用于友军，治疗爆发仍能奶到主人
 */
@Mixin(SpellCasting.class)
public abstract class SpellCastingMixin {
    @Inject(method = "pushBurst", at = @At("HEAD"), cancellable = true)
    private static void maidspell$spareAllies(ServerLevel level, Entity entity, Vec3 center, double radius,
                                              SpellEntity burst, CallbackInfo ci) {
        OmniraSpellOwnership ownership = (OmniraSpellOwnership) burst;
        EntityMaid maid = ownership.maidspell$maidOwner();
        if (maid == null || !MaidSpellAllies.areFriendly(maid, entity)) {
            return;
        }
        if (!ownership.maidspell$harmfulPayload()) {
            burst.applyEffects(entity);
        }
        ci.cancel();
    }
}
