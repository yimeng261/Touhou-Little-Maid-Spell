package com.github.yimeng261.maidspell.mixin;

import net.minecraftforge.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.Opcodes;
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
    private static final String AE2_MOD_ID = "ae2";
    private static final String GOETY_MOD_ID = "goety";
    private static final String GOETY_MIXIN_PACKAGE = "com.github.yimeng261.maidspell.mixin.goety.";
    private static final String ENIGMATIC_ADDONS_MOD_ID = "enigmaticaddons";
    private static final String ENIGMATIC_MIXIN_PACKAGE = "com.github.yimeng261.maidspell.mixin.enigmatic.";
    private static final String PSI_MOD_ID = "psi";
    private static final String PSI_MIXIN_PACKAGE = "com.github.yimeng261.maidspell.mixin.psi.";
    private static final String ARS_MOD_ID = "ars_nouveau";
    private static final String ARS_MIXIN_PACKAGE = "com.github.yimeng261.maidspell.mixin.ars.";
    private static final String MNA_MOD_ID = "mna";
    private static final String MNA_MIXIN_PACKAGE = "com.github.yimeng261.maidspell.mixin.mna.";
    private static final String LEGENDARY_MIXIN_PACKAGE = "com.github.yimeng261.maidspell.mixin.legendary.";
    private static final String LEGENDARY_MONSTERS_MOD_ID = "legendary_monsters";
    private static final String EXPLORERS_COMPASS_MIXIN_PACKAGE = "com.github.yimeng261.maidspell.mixin.explorerscompass.";
    private static final String EXPLORERS_COMPASS_MOD_ID = "explorerscompass";
    private static final String FTB_QUESTS_MIXIN_PACKAGE = "com.github.yimeng261.maidspell.mixin.ftbquests.";
    private static final String FTB_QUESTS_MOD_ID = "ftbquests";
    private static final String TRAVELER_TITLES_MIXIN_PACKAGE = "com.github.yimeng261.maidspell.mixin.travelerstitles.";
    private static final String TRAVELER_TITLES_MOD_ID = "travelerstitles";

    private boolean isIronsSpellbooksLoaded = false;
    private boolean isTlmMagicAnimationSupported = false;
    private boolean isGoetyLoaded = false;
    private boolean isEnigmaticAddonsLoaded = false;
    private boolean isPsiLoaded = false;
    private boolean isArsNouveauLoaded = false;
    private boolean isMnaLoaded = false;
    private boolean isLegendaryMonstersLoaded = false;
    private boolean isExplorersCompassLoaded = false;
    private boolean isFtbQuestsLoaded = false;
    private boolean isTravelerTitlesLoaded = false;

    @Override
    public void onLoad(String mixinPackage) {
        // 检查 Iron's Spellbooks 模组是否已加载
        isIronsSpellbooksLoaded = LoadingModList.get().getModFileById(ISS_MOD_ID) != null;
        try {
            Class.forName("com.github.tartaricacid.touhoulittlemaid.api.animation.IMagicCastingAnimationProvider");
            isTlmMagicAnimationSupported = true;
        } catch (ClassNotFoundException ignored) {
        }

        // 检查 Goety 模组是否已加载
        isGoetyLoaded = LoadingModList.get().getModFileById(GOETY_MOD_ID) != null;
        isEnigmaticAddonsLoaded = LoadingModList.get().getModFileById(ENIGMATIC_ADDONS_MOD_ID) != null;
        isPsiLoaded = LoadingModList.get().getModFileById(PSI_MOD_ID) != null;
        isArsNouveauLoaded = LoadingModList.get().getModFileById(ARS_MOD_ID) != null;
        isMnaLoaded = LoadingModList.get().getModFileById(MNA_MOD_ID) != null;
        isLegendaryMonstersLoaded = LoadingModList.get().getModFileById(LEGENDARY_MONSTERS_MOD_ID) != null;
        isExplorersCompassLoaded = LoadingModList.get().getModFileById(EXPLORERS_COMPASS_MOD_ID) != null;
        isFtbQuestsLoaded = LoadingModList.get().getModFileById(FTB_QUESTS_MOD_ID) != null;
        isTravelerTitlesLoaded = LoadingModList.get().getModFileById(TRAVELER_TITLES_MOD_ID) != null;
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        // 如果是 iss 包下的 Mixin，需要检查 Iron's Spellbooks 模组是否存在
        if (mixinClassName.startsWith(ISS_MIXIN_PACKAGE)) {
            return isIronsSpellbooksLoaded && isTlmMagicAnimationSupported;
        }

        // 如果是 goety 包下的 Mixin，只需要检查 Goety 模组是否存在
        if (mixinClassName.startsWith(GOETY_MIXIN_PACKAGE)) {
            return isGoetyLoaded;
        }

        if (mixinClassName.startsWith(ENIGMATIC_MIXIN_PACKAGE)) {
            return isEnigmaticAddonsLoaded;
        }

        if (mixinClassName.startsWith(PSI_MIXIN_PACKAGE)) {
            return isPsiLoaded;
        }

        if (mixinClassName.startsWith(ARS_MIXIN_PACKAGE)) {
            return isArsNouveauLoaded;
        }

        if (mixinClassName.startsWith(MNA_MIXIN_PACKAGE)) {
            return isMnaLoaded;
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

        // 其他 Mixin 正常加载
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        if (!targetClassName.equals("net.minecraft.world.entity.Entity") || !mixinClassName.endsWith(".EntityMixin")) return;
        // Accessor setters are emitted inside Entity after the startup class scan.
        for (var method : targetClass.methods) {
            if (method.name.equals("<init>")) continue;
            for (var instruction : method.instructions.toArray()) {
                if (!(instruction instanceof FieldInsnNode field) || field.getOpcode() != Opcodes.PUTFIELD
                        || !field.owner.equals(targetClass.name)) continue;
                String guard;
                if (Set.of("removalReason", "f_146795_").contains(field.name)
                        && !Set.of("setRemoved", "m_142467_", "unsetRemoved", "m_146912_").contains(method.name)) {
                    guard = "allowDirectRemovalFlagWrite";
                } else if (Set.of("levelCallback", "f_146801_").contains(field.name)
                        && !Set.of("setLevelCallback", "m_141960_").contains(method.name)) {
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
