package com.github.yimeng261.maidspell.mixin;

import com.github.yimeng261.maidspell.compat.IronsVersion;
import net.neoforged.fml.loading.LoadingModList;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Mixin 插件，用于条件加载 Mixin
 *
 * @author Gardel &lt;gardel741@outlook.com&gt;
 * @since 2026-01-03
 */
public class MaidSpellMixinPlugin implements IMixinConfigPlugin {
    private static final String ISS_MOD_ID = "irons_spellbooks";
    private static final String ISS_MIXIN_PACKAGE = "com.github.yimeng261.maidspell.mixin.iss.";
    private static final String ISS4_MIXIN_PACKAGE = "com.github.yimeng261.maidspell.mixin.iss4.";
    private static final String ISS_ACCESSOR_PACKAGE = "com.github.yimeng261.maidspell.mixin.iss.accessor.";
    private static final String ENIGMATIC_ADDONS_MOD_ID = "enigmaticaddons";
    private static final String ENIGMATIC_MIXIN_PACKAGE = "com.github.yimeng261.maidspell.mixin.enigmatic.";
    private static final String GOETY_MOD_ID = "goety";
    private static final String GOETY_MIXIN_PACKAGE = "com.github.yimeng261.maidspell.mixin.goety.";
    private static final String PSI_MOD_ID = "psi";
    private static final String PSI_MIXIN_PACKAGE = "com.github.yimeng261.maidspell.mixin.psi.";
    private static final String ARS_MOD_ID = "ars_nouveau";
    private static final String ARS_MIXIN_PACKAGE = "com.github.yimeng261.maidspell.mixin.ars.";
    private static final String USEFULMAGIC_MOD_ID = "usefulmagic";
    private static final String USEFULMAGIC_MIXIN_PACKAGE = "com.github.yimeng261.maidspell.mixin.usefulmagic.";
    private static final String LEGENDARY_MONSTERS_MOD_ID = "legendary_monsters";
    private static final String LEGENDARY_MIXIN_PACKAGE = "com.github.yimeng261.maidspell.mixin.legendary.";
    private static final String EXPLORERS_COMPASS_MOD_ID = "explorerscompass";
    private static final String EXPLORERS_COMPASS_MIXIN_PACKAGE = "com.github.yimeng261.maidspell.mixin.explorerscompass.";
    private static final String FTB_QUESTS_MOD_ID = "ftbquests";
    private static final String FTB_QUESTS_MIXIN_PACKAGE = "com.github.yimeng261.maidspell.mixin.ftbquests.";
    private static final String OMNIRA_MOD_ID = "omnira";
    private static final String OMNIRA_MIXIN_PACKAGE = "com.github.yimeng261.maidspell.mixin.omnira.";
    private static final String SPELL_ENGINE_MOD_ID = "spell_engine";
    private static final String SPELL_ENGINE_MIXIN_PACKAGE = "com.github.yimeng261.maidspell.mixin.spell_engine.";
    private static final String TRAVELER_TITLES_MIXIN_PACKAGE = "com.github.yimeng261.maidspell.mixin.travelerstitles.";
    private static final String TRAVELER_TITLES_MOD_ID = "travelerstitles";
    private static final String TEST_PROBE_MIXIN = "stagewright.CoremodRewriteFixtureMixin";
    private static final String TEST_PROBE_MIXIN_RESOURCE = "stagewright/CoremodRewriteFixtureMixin.class";

    private boolean legacyIrons = false;
    private boolean modernIrons;
    private boolean isTlmMagicAnimationSupported = false;
    private boolean isEnigmaticAddonsLoaded = false;
    private boolean isGoetyLoaded = false;
    private boolean isPsiLoaded = false;
    private boolean isArsNouveauLoaded = false;
    private boolean isUsefulMagicLoaded = false;
    private boolean isLegendaryMonstersLoaded = false;
    private boolean isExplorersCompassLoaded = false;
    private boolean isFtbQuestsLoaded = false;
    private boolean isTravelerTitlesLoaded = false;
    private boolean isOmniraLoaded = false;
    private boolean isSpellEngineLoaded = false;

    @Override
    public void onLoad(String mixinPackage) {
        // 检查 Iron's Spellbooks 模组是否已加载
        var irons = LoadingModList.get().getModFileById(ISS_MOD_ID);
        modernIrons = irons != null && irons.getMods().stream().anyMatch(info ->
                ISS_MOD_ID.equals(info.getModId()) && IronsVersion.usesSkillcasting(info.getVersion().toString()));
        legacyIrons = irons != null && !modernIrons;
        try {
            Class.forName("com.github.tartaricacid.touhoulittlemaid.api.animation.IMagicCastingAnimationProvider");
            isTlmMagicAnimationSupported = true;
        } catch (ClassNotFoundException ignored) {
        }
        isEnigmaticAddonsLoaded = LoadingModList.get().getModFileById(ENIGMATIC_ADDONS_MOD_ID) != null;
        isGoetyLoaded = LoadingModList.get().getModFileById(GOETY_MOD_ID) != null;
        isPsiLoaded = LoadingModList.get().getModFileById(PSI_MOD_ID) != null;
        isArsNouveauLoaded = LoadingModList.get().getModFileById(ARS_MOD_ID) != null;
        isUsefulMagicLoaded = LoadingModList.get().getModFileById(USEFULMAGIC_MOD_ID) != null;
        isLegendaryMonstersLoaded = LoadingModList.get().getModFileById(LEGENDARY_MONSTERS_MOD_ID) != null;
        isExplorersCompassLoaded = LoadingModList.get().getModFileById(EXPLORERS_COMPASS_MOD_ID) != null;
        isFtbQuestsLoaded = LoadingModList.get().getModFileById(FTB_QUESTS_MOD_ID) != null;
        isTravelerTitlesLoaded = LoadingModList.get().getModFileById(TRAVELER_TITLES_MOD_ID) != null;
        isOmniraLoaded = LoadingModList.get().getModFileById(OMNIRA_MOD_ID) != null;
        isSpellEngineLoaded = LoadingModList.get().getModFileById(SPELL_ENGINE_MOD_ID) != null;
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.startsWith(ISS4_MIXIN_PACKAGE)) {
            return modernIrons && (!mixinClassName.endsWith(".MaidAnimationMixin") || isTlmMagicAnimationSupported);
        }
        // iss.accessor 子包只需要 ISS 存在即可（不依赖 TLM 动画支持）
        if (mixinClassName.startsWith(ISS_ACCESSOR_PACKAGE)) {
            return legacyIrons;
        }
        // 如果是 iss 包下的 Mixin，需要检查 Iron's Spellbooks 模组是否存在
        if (mixinClassName.startsWith(ISS_MIXIN_PACKAGE)) {
            return legacyIrons && isTlmMagicAnimationSupported;
        }
        if (mixinClassName.startsWith(ENIGMATIC_MIXIN_PACKAGE)) {
            return isEnigmaticAddonsLoaded;
        }
        if (mixinClassName.startsWith(GOETY_MIXIN_PACKAGE)) {
            return isGoetyLoaded;
        }
        if (mixinClassName.startsWith(PSI_MIXIN_PACKAGE)) {
            return isPsiLoaded;
        }
        if (mixinClassName.startsWith(ARS_MIXIN_PACKAGE)) {
            return isArsNouveauLoaded;
        }
        if (mixinClassName.startsWith(USEFULMAGIC_MIXIN_PACKAGE)) {
            return isUsefulMagicLoaded;
        }
        if (mixinClassName.startsWith(LEGENDARY_MIXIN_PACKAGE)) {
            return isLegendaryMonstersLoaded;
        }
        if (mixinClassName.startsWith(EXPLORERS_COMPASS_MIXIN_PACKAGE)) {
            return isExplorersCompassLoaded;
        }
        if (mixinClassName.startsWith(FTB_QUESTS_MIXIN_PACKAGE)) {
            return isFtbQuestsLoaded;
        }
        if (mixinClassName.startsWith(TRAVELER_TITLES_MIXIN_PACKAGE)) {
            return isTravelerTitlesLoaded;
        }
        if (mixinClassName.startsWith(OMNIRA_MIXIN_PACKAGE)) {
            return isOmniraLoaded;
        }
        if (mixinClassName.startsWith(SPELL_ENGINE_MIXIN_PACKAGE)) {
            return isSpellEngineLoaded;
        }

        // 其他 Mixin 正常加载
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        // StageWright 测试运行把 testmod 并进本模组，探针 mixin 只在那时存在；发布 jar 里没有它
        return MaidSpellMixinPlugin.class.getResource(TEST_PROBE_MIXIN_RESOURCE) != null ? List.of(TEST_PROBE_MIXIN) : null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        if (!targetClassName.equals("net.minecraft.world.entity.Entity") || !mixinClassName.endsWith(".EntityMixin")) return;
        // 其他模组的 Accessor setter 在启动扫描之后才生成进 Entity，只能在这里给直接写字段的位置补闸。
        for (var method : targetClass.methods) {
            if (method.name.equals("<init>")) continue;
            for (var instruction : method.instructions.toArray()) {
                if (!(instruction instanceof FieldInsnNode field) || field.getOpcode() != Opcodes.PUTFIELD
                        || !field.owner.equals(targetClass.name)) continue;
                String guard;
                if (field.name.equals("removalReason")
                        && !method.name.equals("setRemoved") && !method.name.equals("unsetRemoved")) {
                    guard = "allowDirectRemovalFlagWrite";
                } else if (field.name.equals("levelCallback") && !method.name.equals("setLevelCallback")) {
                    guard = "allowDirectLevelCallbackWrite";
                } else continue;
                var denied = new LabelNode();
                var exit = new LabelNode();
                var gate = new InsnList();
                gate.add(new InsnNode(Opcodes.DUP2));
                gate.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                        "com/github/yimeng261/maidspell/coremod/AnchorWriteHooks", guard,
                        "(L" + targetClass.name + ";" + field.desc + ")Z", false));
                gate.add(new JumpInsnNode(Opcodes.IFEQ, denied));
                method.instructions.insertBefore(field, gate);
                var end = new InsnList();
                end.add(new JumpInsnNode(Opcodes.GOTO, exit));
                end.add(denied);
                end.add(new InsnNode(Opcodes.POP2));
                end.add(exit);
                method.instructions.insert(field, end);
                method.maxStack += 2;
            }
        }
    }
}
