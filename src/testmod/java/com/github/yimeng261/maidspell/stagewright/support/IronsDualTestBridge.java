package com.github.yimeng261.maidspell.stagewright.support;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.Iss4Access;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.winefox.MagicalWinefoxBossEntity;
import com.github.yimeng261.maidspell.spell.data.MaidIronsSpellData;
import com.github.yimeng261.maidspell.winefox.WinefoxSpellChoice;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.entity.mobs.IMagicSummon;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

import java.lang.reflect.Method;

/**
 * 铁魔法 3.x / 4.x 双版本测试桥接：在 testmod（按 3.x 编译）中同时驱动两代运行环境。
 */
public final class IronsDualTestBridge {
    private IronsDualTestBridge() {
    }

    public static boolean isModern() {
        return Iss4Access.enabled();
    }

    /** 3.x 按倒计时每 5 刻发 1 发共 12 发，4.x 包含第 0 刻共 13 发。 */
    public static int expectedBlazeStormShots() {
        return isModern() ? 13 : 12;
    }

    public static boolean cast(Mob boss, LivingEntity target, String id) {
        return isModern() ? Modern.cast(boss, target, id) : Legacy.cast(boss, target, id);
    }

    public static boolean copy(Mob boss, LivingEntity target, String id) {
        return isModern() ? Modern.copy(boss, target, id) : Legacy.copy(boss, target, id);
    }

    public static boolean registered(ResourceLocation id) {
        return isModern() ? Modern.registered(id) : Legacy.registered(id);
    }

    public static void interrupt(Mob boss) {
        if (isModern()) Modern.interrupt(boss);
        else Legacy.interrupt(boss);
    }

    public static boolean casting(Mob boss) {
        return isModern() ? Modern.casting(boss) : Legacy.casting(boss);
    }

    public static void endFight(Mob boss) {
        if (isModern()) Modern.endFight(boss);
        else Legacy.endFight(boss);
    }

    public static boolean hasRecast(Mob caster, String id) {
        return isModern() ? Modern.hasRecast(caster, id) : Legacy.hasRecast(caster, id);
    }

    public static boolean owns(Mob caster, Entity entity) {
        return isModern() ? Modern.owns(caster, entity) : Legacy.owns(caster, entity);
    }

    private static final class Legacy {
        static boolean cast(Mob boss, LivingEntity target, String id) {
            return ((MagicalWinefoxBossEntity) boss).spells().castCustom(target, WinefoxSpellChoice.valid(id, 1));
        }

        static boolean copy(Mob boss, LivingEntity target, String id) {
            return ((MagicalWinefoxBossEntity) boss).spells()
                    .castInstant(target, SpellRegistry.getSpell(ResourceLocation.parse(id)), 1);
        }

        static boolean registered(ResourceLocation id) {
            var spell = SpellRegistry.getSpell(id);
            return spell != null && spell.getSpellId().equals(id.toString());
        }

        static void interrupt(Mob boss) {
            ((MagicalWinefoxBossEntity) boss).cancelCast();
        }

        static boolean casting(Mob boss) {
            return ((MagicalWinefoxBossEntity) boss).isCasting();
        }

        static void endFight(Mob boss) {
            ((MagicalWinefoxBossEntity) boss).maidspell$returnAuthorized();
        }

        static boolean hasRecast(Mob caster, String id) {
            var magic = caster instanceof EntityMaid maid
                    ? MaidIronsSpellData.getOrCreate(maid).getMagicData()
                    : ((MagicalWinefoxBossEntity) caster).getMagicData();
            return magic.getPlayerRecasts().hasRecastForSpell(id);
        }

        static boolean owns(Mob caster, Entity entity) {
            return entity instanceof IMagicSummon summon && summon.getSummoner() == caster;
        }
    }

    private static final class Modern {
        private static final String ISS4_SPELL_REGISTRY = "io.redspace.ironsspellbooks.registries.SpellRegistry";
        private static final String ISS4_ABSTRACT_SPELL = "io.redspace.ironsspellbooks.spells.AbstractSpell";
        private static final String SKILLCASTING_DATA = "io.redspace.skillcasting.cast.SkillcastingData";

        private static Object invoke(Object target, String name, Class<?>[] types, Object... args) {
            try {
                Method m = target.getClass().getMethod(name, types);
                return m.invoke(target, args);
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException("调用 4.x 方法失败: " + name, e);
            }
        }

        private static Object invokeStatic(String className, String name, Class<?>[] types, Object... args) {
            try {
                Class<?> cls = Class.forName(className);
                Method m = cls.getMethod(name, types);
                return m.invoke(null, args);
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException("调用 4.x 静态方法失败: " + className + "#" + name, e);
            }
        }

        private static Object getSpell(ResourceLocation id) {
            return invokeStatic(ISS4_SPELL_REGISTRY, "getSpell", new Class<?>[]{ResourceLocation.class}, id);
        }

        static boolean cast(Mob boss, LivingEntity target, String id) {
            Object controller = invoke(boss, "spells", new Class<?>[0]);
            return (Boolean) invoke(controller, "castCustom",
                    new Class<?>[]{LivingEntity.class, WinefoxSpellChoice.class},
                    target, WinefoxSpellChoice.valid(id, 1));
        }

        static boolean copy(Mob boss, LivingEntity target, String id) {
            Object spell = getSpell(ResourceLocation.parse(id));
            Object controller = invoke(boss, "spells", new Class<?>[0]);
            try {
                Class<?> abstractSpell = Class.forName(ISS4_ABSTRACT_SPELL);
                return (Boolean) invoke(controller, "castInstant",
                        new Class<?>[]{LivingEntity.class, abstractSpell, int.class},
                        target, spell, 1);
            } catch (ClassNotFoundException e) {
                throw new RuntimeException(e);
            }
        }

        static boolean registered(ResourceLocation id) {
            Object spell = getSpell(id);
            if (spell == null) return false;
            return id.equals(invoke(spell, "getSkillId", new Class<?>[0]));
        }

        static void interrupt(Mob boss) {
            invoke(boss, "cancelCast", new Class<?>[0]);
        }

        static boolean casting(Mob boss) {
            return (Boolean) invoke(boss, "isCasting", new Class<?>[0]);
        }

        static void endFight(Mob boss) {
            invoke(boss, "maidspell$returnAuthorized", new Class<?>[0]);
        }

        static boolean hasRecast(Mob caster, String id) {
            boolean has = (Boolean) invokeStatic(SKILLCASTING_DATA, "has",
                    new Class<?>[]{net.neoforged.neoforge.attachment.IAttachmentHolder.class}, caster);
            if (!has) return false;
            Object spell = getSpell(ResourceLocation.parse(id));
            if (spell == null) return false;
            Object holder = invoke(spell, "holder", new Class<?>[0]);
            Object data = invokeStatic(SKILLCASTING_DATA, "get",
                    new Class<?>[]{net.neoforged.neoforge.attachment.IAttachmentHolder.class}, caster);
            Object recasts = invoke(data, "recasts", new Class<?>[0]);
            return (Boolean) invoke(recasts, "hasRecast", new Class<?>[]{net.minecraft.core.Holder.class}, holder);
        }

        static boolean owns(Mob caster, Entity entity) {
            return Iss4Access.get().isSummon(entity) && Iss4Access.get().summonOwner(entity) == caster;
        }
    }
}
