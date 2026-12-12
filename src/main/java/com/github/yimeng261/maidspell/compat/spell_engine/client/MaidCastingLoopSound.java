package com.github.yimeng261.maidspell.compat.spell_engine.client;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

import java.lang.ref.WeakReference;

/**
 * 跟着女仆移动的循环吟唱声，施法结束或女仆离开客户端世界时停下。
 */
public final class MaidCastingLoopSound extends AbstractTickableSoundInstance {
    /** 弱引用：登记表以女仆为弱键、以这段声音为值，强引用会让键永远回收不掉 */
    private final WeakReference<EntityMaid> maid;
    private final String spellId;
    private boolean ended;

    public MaidCastingLoopSound(EntityMaid maid, String spellId, ResourceLocation soundId, float volume, float pitch) {
        super(SoundEvent.createVariableRangeEvent(soundId), maid.getSoundSource(), SoundInstance.createUnseededRandom());
        this.maid = new WeakReference<>(maid);
        this.spellId = spellId;
        this.volume = volume;
        this.pitch = pitch;
        this.looping = true;
        this.delay = 0;
        follow(maid);
    }

    /** 这段吟唱声属于哪个法术 */
    public String spellId() {
        return spellId;
    }

    public ResourceLocation soundId() {
        return getLocation();
    }

    /** 施法结束；声音引擎在下一刻把它停掉 */
    public void end() {
        ended = true;
    }

    public boolean hasEnded() {
        EntityMaid caster = maid.get();
        return ended || caster == null || caster.isRemoved();
    }

    /** 音量被调成零时也要登记进声音引擎，施法中途调回音量才接得上 */
    @Override
    public boolean canStartSilent() {
        return true;
    }

    @Override
    public boolean canPlaySound() {
        EntityMaid caster = maid.get();
        return caster != null && !caster.isSilent();
    }

    @Override
    public void tick() {
        EntityMaid caster = maid.get();
        if (caster == null || hasEnded()) {
            stop();
        } else {
            follow(caster);
        }
    }

    private void follow(EntityMaid caster) {
        x = caster.getX();
        y = caster.getY();
        z = caster.getZ();
    }
}
