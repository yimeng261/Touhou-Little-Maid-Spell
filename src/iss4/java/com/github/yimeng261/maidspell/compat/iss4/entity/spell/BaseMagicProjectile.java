package com.github.yimeng261.maidspell.compat.iss4.entity.spell;

import io.redspace.ironsspellbooks.entity.spells.AbstractMagicProjectile;
import io.redspace.skillcasting.skill.PlayableSound;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

import java.util.Optional;

/** 屏蔽铁魔法 3.x 与 4.x 在弹体命中音效与速度签名上的差异。 */
public abstract class BaseMagicProjectile extends AbstractMagicProjectile {
    protected BaseMagicProjectile(EntityType<? extends AbstractMagicProjectile> entityType, Level level) {
        super(entityType, level);
    }

    public abstract float getSpeed();

    protected Optional<SoundEvent> impactSoundEvent() {
        return Optional.empty();
    }

    @Override
    public Optional<PlayableSound> getImpactSound() {
        return impactSoundEvent().map(PlayableSound::standard);
    }

    protected void playOwnImpactSound() {
        getImpactSound().ifPresent(sound -> sound.play(level(), position(), SoundSource.NEUTRAL));
    }
}
