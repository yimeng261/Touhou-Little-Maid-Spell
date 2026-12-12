package com.github.yimeng261.maidspell.compat.spell_engine;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.spell.data.MaidSpellEngineSpellData;
import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import net.spell_engine.internals.casting.SpellCast;

import javax.annotation.Nullable;

/**
 * 女仆作为 Spell Engine 施法者对外给出的施法进程，一只女仆一个。
 * 服务端直接取施法控制器手里的进程；客户端从同步过来的文本解析，文本没变就沿用上次的结果。
 */
public final class MaidCastProcessView {
    private static final Gson GSON = new Gson();

    private String parsedText = "";
    @Nullable
    private SpellCast.Process parsedProcess;

    @Nullable
    public SpellCast.Process resolve(EntityMaid maid) {
        if (!maid.level().isClientSide()) {
            MaidSpellEngineSpellData data = MaidSpellEngineSpellData.get(maid.getUUID());
            MaidSpellEngineCastController controller = data == null ? null : data.getController();
            return controller == null ? null : controller.process();
        }
        String text = MaidCastProcessSync.current(maid);
        if (!text.equals(parsedText)) {
            parsedText = text;
            parsedProcess = text.isEmpty() ? null : parse(maid, text);
        }
        return parsedProcess;
    }

    /** 读条从客户端收到同步的那一刻起算；文本不合法或法术在客户端注册表里不存在时当作没有施法 */
    @Nullable
    private static SpellCast.Process parse(EntityMaid maid, String text) {
        try {
            SpellCast.Process.SyncFormat format = GSON.fromJson(text, SpellCast.Process.SyncFormat.class);
            return format == null ? null
                    : SpellCast.Process.fromSync(maid, maid.level(), format, null, maid.level().getGameTime());
        } catch (JsonParseException | NullPointerException | IllegalArgumentException e) {
            return null;
        }
    }
}
