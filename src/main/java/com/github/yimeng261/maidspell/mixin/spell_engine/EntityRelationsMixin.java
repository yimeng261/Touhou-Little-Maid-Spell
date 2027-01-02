package com.github.yimeng261.maidspell.mixin.spell_engine;

import com.github.yimeng261.maidspell.compat.spell_engine.SpellEngineMaidRelations;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.spell_engine.internals.target.EntityRelation;
import net.spell_engine.internals.target.EntityRelations;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 女仆施法时，她的友军在 Spell Engine 的敌我表里一律算盟友：伤害与减益不命中，治疗与增益可以命中。
 * 目标类属于 Spell Engine 的内部实现，对不上时放弃注入而不是让游戏崩溃。
 */
@Pseudo
@Mixin(value = EntityRelations.class, remap = false)
public abstract class EntityRelationsMixin {
    @Inject(method = "getRelation", at = @At("HEAD"), cancellable = true, require = 0)
    private static void maidspell$treatMaidAlliesAsAllies(LivingEntity attacker, Entity target,
                                                          CallbackInfoReturnable<EntityRelation> cir) {
        if (SpellEngineMaidRelations.isAllyOfMaidCaster(attacker, target)) {
            cir.setReturnValue(EntityRelation.ALLY);
        }
    }
}
