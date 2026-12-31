package com.github.yimeng261.maidspell.stagewright.client;

import com.github.yimeng261.maidspell.stagewright.support.CastProcessProbe;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.compat.spell_engine.client.MaidCastClientEffects;
import com.github.yimeng261.maidspell.compat.spell_engine.client.SpellEngineCastingAnimationProvider;
import com.github.yimeng261.maidspell.stagewright.support.SpellEngineProbe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.PacketDistributor;

public final class CastProcessClient {
    /** 客户端世界里没有被问到的实体 */
    public static final String MISSING = "<missing>";

    private static final SpellEngineCastingAnimationProvider POSE = new SpellEngineCastingAnimationProvider();

    private CastProcessClient() { }

    public static void handle(CastProcessProbe.Request request) {
        var level = Minecraft.getInstance().level;
        Entity entity = level == null ? null : level.getEntity(request.entityId());
        String spellId = entity == null ? MISSING : SpellEngineProbe.castingSpellId(entity);
        String loopSound = "";
        String pose = "";
        if (entity instanceof EntityMaid maid) {
            ResourceLocation playing = MaidCastClientEffects.loopSoundOf(maid);
            loopSound = playing == null ? "" : playing.toString();
            // 姿势状态是 WIND_UP 或 CHANNEL 两个枚举常量，没有施法时为空
            var state = POSE.getMagicCastingState(maid);
            pose = state instanceof Enum<?> named ? named.name() : "NONE";
        }
        PacketDistributor.sendToServer(new CastProcessProbe.Reply(request.request(), spellId, loopSound, pose));
    }
}
