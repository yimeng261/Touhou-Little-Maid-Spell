package com.github.yimeng261.maidspell.mixin.omnira;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.api.MaidSpellAllies;
import com.github.yimeng261.maidspell.compat.omnira.OmniraSpellOwnership;
import com.mcmagic.omnira.spell.SpellPayload;
import com.mcmagic.omnira.spell.entity.SpellEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

/**
 * 女仆放出的万象弹射物与环绕球穿过友军：万象只排除所有者本人，会命中挡在路上的主人和其他女仆
 */
@Mixin(SpellEntity.class)
public abstract class SpellEntityMixin implements OmniraSpellOwnership {
    @Shadow
    private UUID ownerId;

    @Shadow
    private SpellPayload payload;

    @Override
    @Nullable
    public EntityMaid maidspell$maidOwner() {
        SpellEntity self = (SpellEntity) (Object) this;
        if (ownerId == null || !(self.level() instanceof ServerLevel level)) {
            return null;
        }
        return level.getEntity(ownerId) instanceof EntityMaid maid ? maid : null;
    }

    @Override
    public boolean maidspell$harmfulPayload() {
        return payload == null || payload.hasHarm();
    }

    @Inject(method = "canContact", at = @At("HEAD"), cancellable = true)
    private void maidspell$passThroughAllies(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        EntityMaid maid = maidspell$maidOwner();
        if (maid != null && MaidSpellAllies.areFriendly(maid, entity)) {
            cir.setReturnValue(false);
        }
    }
}
