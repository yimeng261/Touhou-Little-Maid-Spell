package com.github.yimeng261.maidspell.compat.spell_engine.client;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.spell_engine.api.spell.Spell;
import net.spell_engine.api.spell.fx.Sound;
import net.spell_engine.internals.casting.SpellCast;
import net.spell_engine.internals.casting.SpellCaster;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * 女仆 Spell Engine 施法在客户端的循环吟唱声：吟唱或持续施法期间播放法术声明的那一段，Spell Engine 自己只给玩家播。
 * 施法姿势见 {@link SpellEngineCastingAnimationProvider}。
 * <p>
 * 引用了 Spell Engine 的类，只在确认安装了它的客户端上登记。
 */
public final class MaidCastClientEffects {
    /** 每只女仆正在播放的循环吟唱声；女仆离开客户端世界后随键一起回收 */
    private static final Map<EntityMaid, MaidCastingLoopSound> LOOP_SOUNDS = new WeakHashMap<>();

    private MaidCastClientEffects() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.register(MaidCastClientEffects.class);
    }

    /** 法术在客户端注册表里不存在时当作没有施法 */
    @Nullable
    static SpellCast.Process processOf(EntityMaid maid) {
        if (!(maid instanceof SpellCaster.Entity caster)) {
            return null;
        }
        SpellCast.Process process = caster.getSpellCastProcess();
        return process == null || process.spell() == null ? null : process;
    }

    @SubscribeEvent
    public static void onEntityTick(EntityTickEvent.Post event) {
        if (event.getEntity() instanceof EntityMaid maid && maid.level().isClientSide()) {
            updateLoopSound(maid);
        }
    }

    private static void updateLoopSound(EntityMaid maid) {
        SpellCast.Process process = processOf(maid);
        String castingSpellId = process == null ? null : process.id().toString();
        MaidCastingLoopSound playing = LOOP_SOUNDS.get(maid);
        if (playing != null && (playing.hasEnded() || !playing.spellId().equals(castingSpellId))) {
            playing.end();
            LOOP_SOUNDS.remove(maid);
            playing = null;
        }
        if (playing == null && process != null) {
            MaidCastingLoopSound started = loopSoundFor(maid, castingSpellId, process.spell().value());
            if (started != null) {
                LOOP_SOUNDS.put(maid, started);
                Minecraft.getInstance().getSoundManager().play(started);
            }
        }
    }

    /** 法术没有声明循环吟唱声，或声明的编号不合法时为空 */
    @Nullable
    private static MaidCastingLoopSound loopSoundFor(EntityMaid maid, String spellId, Spell spell) {
        Sound sound = spell.active == null || spell.active.cast == null ? null : spell.active.cast.sound;
        ResourceLocation soundId = sound == null || sound.id() == null ? null : ResourceLocation.tryParse(sound.id());
        if (soundId == null) {
            return null;
        }
        return new MaidCastingLoopSound(maid, spellId, soundId, sound.volume(), sound.randomizedPitch());
    }

    /** 女仆正在播放的循环吟唱声的编号，没有时为空 */
    @Nullable
    public static ResourceLocation loopSoundOf(EntityMaid maid) {
        MaidCastingLoopSound playing = LOOP_SOUNDS.get(maid);
        return playing == null || playing.hasEnded() ? null : playing.soundId();
    }
}
