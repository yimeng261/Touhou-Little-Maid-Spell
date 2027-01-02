package com.github.yimeng261.maidspell.compat.iss4.registry;

import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.compat.iss4.spell.AstralForesightSpell;
import com.github.yimeng261.maidspell.compat.iss4.spell.CompanionBlackHoleSpell;
import com.github.yimeng261.maidspell.compat.iss4.spell.MagicShotgunSpell;
import com.github.yimeng261.maidspell.compat.iss4.spell.ModifiedStarfallSpell;
import com.github.yimeng261.maidspell.compat.iss4.spell.ModifiedTeleportSpell;
import com.github.yimeng261.maidspell.compat.iss4.spell.PalmBlackHoleSpell;
import com.github.yimeng261.maidspell.compat.iss4.spell.SevenStarGuidanceSpell;
import com.github.yimeng261.maidspell.compat.iss4.spell.SpellbreakingEchoSpell;
import com.github.yimeng261.maidspell.compat.iss4.spell.StarShadowStrikeSpell;
import com.github.yimeng261.maidspell.compat.iss4.spell.StellarMirageSpell;
import com.github.yimeng261.maidspell.compat.iss4.spell.SwordPrisonSpell;
import com.github.yimeng261.maidspell.compat.iss4.spell.TripleStarArrowSpell;
import com.github.yimeng261.maidspell.compat.iss4.spell.VoidPhaseSpell;
import io.redspace.ironsspellbooks.spells.AbstractSpell;
import io.redspace.skillcasting.registry.SkillcastingRegistries;
import io.redspace.skillcasting.skill.AbstractSkill;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class IronsSpellbooksCompatSpells {
    private static final DeferredRegister<AbstractSkill> SPELLS =
            DeferredRegister.create(SkillcastingRegistries.SKILL_REGISTRY, MaidSpellMod.MOD_ID);

    public static final DeferredHolder<AbstractSkill, AbstractSpell> MODIFIED_STARFALL =
            SPELLS.register("starfall_modified", ModifiedStarfallSpell::new);
    public static final DeferredHolder<AbstractSkill, AbstractSpell> MAGIC_SHOTGUN =
            SPELLS.register("magic_shotgun", MagicShotgunSpell::new);
    public static final DeferredHolder<AbstractSkill, AbstractSpell> VOID_PHASE =
            SPELLS.register("void_phase", VoidPhaseSpell::new);
    public static final DeferredHolder<AbstractSkill, AbstractSpell> SWORD_PRISON =
            SPELLS.register("sword_prison", SwordPrisonSpell::new);
    public static final DeferredHolder<AbstractSkill, AbstractSpell> MODIFIED_TELEPORT =
            SPELLS.register("teleport_modified", ModifiedTeleportSpell::new);
    public static final DeferredHolder<AbstractSkill, AbstractSpell> STAR_SHADOW_STRIKE =
            SPELLS.register("star_shadow_strike", StarShadowStrikeSpell::new);
    /** 三矢连星：万法酒狐专属，一次施法连发三支魔法箭，玩家无获取途径。 */
    public static final DeferredHolder<AbstractSkill, AbstractSpell> TRIPLE_STAR_ARROW =
            SPELLS.register("triple_star_arrow", TripleStarArrowSpell::new);
    /**
     * 伴星黑洞：头顶 5 格的跟随型小黑洞。
     *
     * <p>注意它<b>不</b>实现 {@code BossExclusiveSpell}：作者明确要求战胜星之魔女后
     * 交易栏里卖「1 级伴星黑洞卷轴」，所以它是玩家可以正常拿到的法术。
     */
    public static final DeferredHolder<AbstractSkill, AbstractSpell> COMPANION_BLACK_HOLE =
            SPELLS.register("companion_black_hole", CompanionBlackHoleSpell::new);
    public static final DeferredHolder<AbstractSkill, AbstractSpell> SPELLBREAKING_ECHO =
            SPELLS.register("spellbreaking_echo", SpellbreakingEchoSpell::new);
    public static final DeferredHolder<AbstractSkill, AbstractSpell> SEVEN_STAR_GUIDANCE =
            SPELLS.register("seven_star_guidance", SevenStarGuidanceSpell::new);
    public static final DeferredHolder<AbstractSkill, AbstractSpell> PALM_BLACK_HOLE =
            SPELLS.register("palm_black_hole", PalmBlackHoleSpell::new);
    public static final DeferredHolder<AbstractSkill, AbstractSpell> ASTRAL_FORESIGHT =
            SPELLS.register("astral_foresight", AstralForesightSpell::new);
    public static final DeferredHolder<AbstractSkill, AbstractSpell> STELLAR_MIRAGE =
            SPELLS.register("stellar_mirage", StellarMirageSpell::new);

    private IronsSpellbooksCompatSpells() {
    }

    public static void register(IEventBus eventBus) {
        SPELLS.register(eventBus);
    }
}
