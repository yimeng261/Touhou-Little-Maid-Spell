package com.github.yimeng261.maidspell.stagewright.scenes;

import com.github.tartaricacid.touhoulittlemaid.entity.ai.brain.MaidSchedule;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.api.ISpellBookProvider;
import com.github.yimeng261.maidspell.stagewright.support.Actors;
import com.github.yimeng261.maidspell.stagewright.support.SpellItemFixtures;
import com.github.yimeng261.maidspell.stagewright.support.Stage;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;

import java.util.Arrays;
import java.util.stream.Collectors;

/** Spell Engine 适配器测试共用的布置：带指定法术的法杖、带着它进入法术战斗的女仆、站着不动的靶子。 */
final class SpellEngineFixtures {
    static final String MOD_ID = "spell_engine";
    /** 各系的现成法杖，自带对应的法术强度，女仆拿在主手时法术才有伤害或治疗量 */
    static final String FIRE_STAFF = "wizards:staff_fire";
    static final String FROST_STAFF = "wizards:staff_frost";
    static final String ARCANE_STAFF = "wizards:staff_arcane";
    static final String HOLY_STAFF = "paladins:holy_staff";

    private SpellEngineFixtures() {
    }

    /** 把法杖的法术容器换成只装指定法术（服务端线程）；容器不限法术类别，便于单独测某一个法术。 */
    static ItemStack staff(Stage ctx, String item, String... spellIds) {
        String ids = Arrays.stream(spellIds).map(id -> '"' + id + '"').collect(Collectors.joining(","));
        return Actors.parse(ctx, item + "[spell_engine:spell_container={access:\"ANY\",spell_ids:[" + ids + "]}]");
    }

    /** 主人为 owner、保留 AI 的女仆：主手拿 staff，切到 task 指定的法术战斗任务（服务端线程）。 */
    static EntityMaid caster(Stage ctx, LivingEntity owner, int dx, int dz, ItemStack staff, ResourceLocation task) {
        EntityMaid maid = Actors.spawn(ctx, Actors.MAID, dx, 0, dz, false, (EntityMaid spawned) -> {
            spawned.setTame(true, false);
            spawned.setOwnerUUID(owner.getUUID());
            spawned.setPersistenceRequired();
            // 默认作息夜里休息、不索敌；测试世界的时刻不固定
            spawned.setSchedule(MaidSchedule.ALL);
        });
        ISpellBookProvider<?, ?> provider = SpellItemFixtures.provider(ctx, MOD_ID);
        SpellItemFixtures.equip(ctx, provider, maid, staff);
        SpellItemFixtures.assign(ctx, maid, task);
        return maid;
    }

    /** 站着不动、血量足够挨完整场测试的僵尸（服务端线程）。 */
    static Mob dummy(Stage ctx, int dx, int dz) {
        return dummy(ctx, dx, dz, 400);
    }

    /** 同 {@link #dummy(Stage, int, int)}，指定生命上限：部分减益只对生命上限不高的目标生效。 */
    static Mob dummy(Stage ctx, int dx, int dz, float maxHealth) {
        return Actors.spawn(ctx, "minecraft:zombie", dx, 0, dz, true, (Mob spawned) -> {
            spawned.getAttribute(Attributes.MAX_HEALTH).setBaseValue(maxHealth);
            spawned.setHealth(maxHealth);
        });
    }
}
