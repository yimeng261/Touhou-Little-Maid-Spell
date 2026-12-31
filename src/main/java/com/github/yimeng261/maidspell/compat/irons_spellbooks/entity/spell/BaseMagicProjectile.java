package com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.spell;

import io.redspace.ironsspellbooks.entity.spells.AbstractMagicProjectile;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

import java.util.Optional;

/** 屏蔽铁魔法 3.x 与 4.x 在弹体命中音效与速度签名上的差异。 */
public abstract class BaseMagicProjectile extends AbstractMagicProjectile {
    protected BaseMagicProjectile(EntityType<? extends AbstractMagicProjectile> entityType, Level level) {
        super(entityType, level);
    }

    @Override
    public abstract float getSpeed();

    protected Optional<SoundEvent> impactSoundEvent() {
        return Optional.empty();
    }

    @Override
    public Optional<Holder<SoundEvent>> getImpactSound() {
        return impactSoundEvent().map(BuiltInRegistries.SOUND_EVENT::wrapAsHolder);
    }

    protected void playOwnImpactSound() {
        getImpactSound().ifPresent(this::doImpactSound);
    }
}
