package com.github.yimeng261.maidspell.stagewright.support;

import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.stagewright.client.CastProcessClient;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/** 让真实客户端回报它那一侧某个实体正在施放的 Spell Engine 法术，场景按玩家和请求编号匹配应答。 */
@EventBusSubscriber(modid = MaidSpellMod.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class CastProcessProbe {
    private record Pending(UUID player, Reply reply) { }
    private static final Map<Integer, Pending> PENDING = new HashMap<>();
    private static int nextRequest;

    private CastProcessProbe() { }

    public record Request(int request, int entityId) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(MaidSpellMod.MOD_ID, "test_cast_process_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Request::request, ByteBufCodecs.VAR_INT, Request::entityId, Request::new);
        @Override public Type<Request> type() { return TYPE; }
    }

    /**
     * spellId 为空串表示客户端认为实体没在施法；{@link CastProcessClient#MISSING} 表示客户端没有这个实体。
     * loopSound 是客户端为这只女仆播放着的循环吟唱声编号，pose 是模型动画读到的施法姿势名，实体不是女仆时都为空串。
     */
    public record Reply(int request, String spellId, String loopSound, String pose) implements CustomPacketPayload {
        public static final Type<Reply> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(MaidSpellMod.MOD_ID, "test_cast_process_reply"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Reply> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Reply::request, ByteBufCodecs.STRING_UTF8, Reply::spellId,
                ByteBufCodecs.STRING_UTF8, Reply::loopSound, ByteBufCodecs.STRING_UTF8, Reply::pose, Reply::new);
        @Override public Type<Reply> type() { return TYPE; }
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToClient(Request.TYPE, Request.CODEC,
                (request, context) -> context.enqueueWork(() -> CastProcessClient.handle(request)));
        registrar.playToServer(Reply.TYPE, Reply.CODEC, (reply, context) -> context.enqueueWork(() -> {
            Pending pending = PENDING.get(reply.request());
            if (pending != null && pending.player().equals(context.player().getUUID())) {
                PENDING.put(reply.request(), new Pending(pending.player(), reply));
            }
        }));
    }

    /** 反复询问客户端，直到它回报 entityId 这个实体正在施放的法术等于 expected（测试线程）。 */
    public static void awaitSpell(Stage ctx, ServerPlayer player, int entityId, String expected, int ticks) {
        String label = expected.isEmpty() ? "客户端一侧的女仆不在施法" : "客户端一侧的女仆在施放 " + expected;
        awaitReply(ctx, player, entityId, label, ticks, reply -> reply.spellId().equals(expected));
    }

    /** 反复询问客户端，直到它对 entityId 这个实体的回报满足 accepted（测试线程），返回那一次回报。 */
    public static Reply awaitReply(Stage ctx, ServerPlayer player, int entityId, String label, int ticks,
                                   Predicate<Reply> accepted) {
        int request = ctx.get(() -> {
            int id = ++nextRequest;
            PENDING.put(id, new Pending(player.getUUID(), null));
            PacketDistributor.sendToPlayer(player, new Request(id, entityId));
            return id;
        });
        ctx.cleanup(() -> PENDING.remove(request));
        Reply[] last = new Reply[1];
        ctx.await(ticks, label, () -> {
            Pending pending = PENDING.get(request);
            if (pending.reply() == null) return false;
            last[0] = pending.reply();
            ctx.record("clientCastProcess", last[0].spellId() + " loopSound=" + last[0].loopSound() + " pose=" + last[0].pose());
            if (accepted.test(last[0])) return true;
            PENDING.put(request, new Pending(player.getUUID(), null));
            PacketDistributor.sendToPlayer(player, new Request(request, entityId));
            return false;
        });
        return last[0];
    }
}
