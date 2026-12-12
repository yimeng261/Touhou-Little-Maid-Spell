package com.github.yimeng261.maidspell.spell.data;

import com.github.yimeng261.maidspell.api.IMaidSpellData;
import com.github.yimeng261.maidspell.compat.spell_engine.MaidSpellEngineCastController;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 女仆的 Spell Engine 施法数据：法术物品、冷却，以及正在进行的那次施法
 */
public class MaidSpellEngineSpellData extends IMaidSpellData {
    private static final Map<UUID, MaidSpellEngineSpellData> MAID_DATA = new ConcurrentHashMap<>();

    @Nullable
    private MaidSpellEngineCastController controller;

    private MaidSpellEngineSpellData() {
    }

    public static MaidSpellEngineSpellData getOrCreate(UUID maidUUID) {
        return MAID_DATA.computeIfAbsent(maidUUID, ignored -> new MaidSpellEngineSpellData());
    }

    @Nullable
    public static MaidSpellEngineSpellData get(UUID maidUUID) {
        return MAID_DATA.get(maidUUID);
    }

    public static void remove(UUID maidUUID) {
        MAID_DATA.remove(maidUUID);
    }

    public static void clearAll() {
        MAID_DATA.clear();
    }

    @Nullable
    public MaidSpellEngineCastController getController() {
        return controller;
    }

    public void setController(MaidSpellEngineCastController controller) {
        this.controller = controller;
    }

    /** 施法状态以控制器为准，免得基类的标记与读条脱节 */
    @Override
    public boolean isCasting() {
        return controller != null && controller.isCasting();
    }
}
