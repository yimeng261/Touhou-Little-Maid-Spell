package com.github.yimeng261.maidspell.compat.spell_engine;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.MaidSpellMod;
import net.minecraft.network.codec.ByteBufCodecs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import javax.annotation.Nullable;

/**
 * 女仆 Spell Engine 施法进程的同步通道：服务端把进程的同步文本写进数据附件，由 NeoForge 发给追踪女仆的客户端。
 * <p>
 * 本类不引用 Spell Engine，附件类型无论是否安装它都注册，两端的注册表才一致。
 */
public final class MaidCastProcessSync {
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENT_TYPES =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, MaidSpellMod.MOD_ID);

    /** 不落盘：施法进程只在施法期间有意义，重新加载的女仆从空闲开始 */
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<String>> CAST_PROCESS =
            ATTACHMENT_TYPES.register("spell_engine_cast_process",
                    () -> AttachmentType.builder(() -> "").sync(ByteBufCodecs.STRING_UTF8).build());

    private MaidCastProcessSync() {
    }

    public static void register(IEventBus modEventBus) {
        ATTACHMENT_TYPES.register(modEventBus);
    }

    /** 服务端声明女仆当前的施法进程文本；传空表示施法结束 */
    public static void declare(EntityMaid maid, @Nullable String processText) {
        if (processText == null || processText.isEmpty()) {
            if (maid.hasData(CAST_PROCESS)) {
                maid.removeData(CAST_PROCESS);
            }
        } else {
            maid.setData(CAST_PROCESS, processText);
        }
    }

    /** 当前同步到的施法进程文本，没有时为空串；不会为女仆创建附件 */
    public static String current(EntityMaid maid) {
        String text = maid.getExistingData(CAST_PROCESS).orElse(null);
        return text == null ? "" : text;
    }
}
