package com.github.yimeng261.maidspell.item.bauble.spellCore;

import java.util.Set;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.Iss4Access;
import com.github.tartaricacid.touhoulittlemaid.api.bauble.IMaidBauble;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.MaidSpellMod;
import com.mojang.logging.LogUtils;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;

/**
 * 法术强化饰品实现
 * 根据主人的铁魔法属性为女仆提供相应的属性加成
 * 使用注册表查找，完全避免反射
 * 优化：直接对比女仆当前 modifier 数值，避免玩家级共享缓存导致多女仆串状态
 */
public class SpellEnhancementBauble implements IMaidBauble {

    private static final Set<String> SKILL_ATTRIBUTES = Set.of(
            "cooldown_reduction", "cast_time_reduction", "casting_movespeed", "summon_damage", "summon_health");

    // 支持的属性列表
    private static final List<AttributeConfig> ATTRIBUTES = new ArrayList<>();
    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * 通过注册表初始化属性，无需反射
     */
    public static void initializeAttributes(RegisterEvent event) {
        // 铁魔法属性的ResourceLocation列表
        Registry<Attribute> registry = event.getRegistry(Registries.ATTRIBUTE);
        if (registry == null) {
            return;
        }
        for (var entry : registry.entrySet()) {
            ResourceLocation id = entry.getKey().location();
            Attribute attribute = entry.getValue();
            if ("irons_spellbooks".equals(id.getNamespace())
                    || (Iss4Access.enabled() && "skillcasting".equals(id.getNamespace())
                        && SKILL_ATTRIBUTES.contains(id.getPath()))) {
                double defaultValue = attribute.getDefaultValue();
                ATTRIBUTES.add(new AttributeConfig(registry.wrapAsHolder(attribute), defaultValue, ResourceLocation.fromNamespaceAndPath(MaidSpellMod.MOD_ID, id.getPath())));
            }
        }
    }

    @Override
    public void onTick(EntityMaid maid, ItemStack baubleItem) {
        // 只在服务端执行，每40tick（2秒）更新一次
        if (maid.level().isClientSide || maid.tickCount % 40 != 0) {
            return;
        }

        // 获取女仆的主人
        LivingEntity owner = maid.getOwner();
        if (!(owner instanceof Player player)) {
            return;
        }

        // 更新女仆的属性加成
        updateMaidEnhancements(maid, player);
    }

    @Override
    public void onTakeOff(EntityMaid maid, ItemStack baubleItem) {
        for (AttributeConfig config : ATTRIBUTES) {
            AttributeInstance maidAttr = maid.getAttribute(config.attribute);
            if (maidAttr == null) {
                continue;
            }
            maidAttr.removeModifier(config.modifierId);
        }
    }

    /**
     * 更新女仆的属性加成，直接对比当前 modifier 数值，避免多女仆串状态
     */
    private void updateMaidEnhancements(EntityMaid maid, Player player) {
        for (AttributeConfig config : ATTRIBUTES) {
            double playerValue = player.getAttributeValue(config.attribute);
            double bonus = Math.max(0, playerValue - config.defaultValue);
            AttributeInstance maidAttr = maid.getAttribute(config.attribute);
            if (maidAttr == null) {
                continue;
            }

            AttributeModifier currentModifier = maidAttr.getModifier(config.modifierId);
            if (bonus <= 0) {
                if (currentModifier != null) {
                    maidAttr.removeModifier(config.modifierId);
                }
                continue;
            }

            if (currentModifier != null && Double.compare(currentModifier.amount(), bonus) == 0) {
                continue;
            }

            if (currentModifier != null) {
                maidAttr.removeModifier(config.modifierId);
            }
            maidAttr.addTransientModifier(new AttributeModifier(
                    config.modifierId,
                    bonus,
                    AttributeModifier.Operation.ADD_VALUE
            ));
        }
    }

    /**
     * 属性配置类
     */
    private static class AttributeConfig {
        final Holder<Attribute> attribute;
        final double defaultValue;
        final ResourceLocation modifierId;

        AttributeConfig(Holder<Attribute> attribute, double defaultValue, ResourceLocation modifierId) {
            this.attribute = attribute;
            this.defaultValue = defaultValue;
            this.modifierId = modifierId;
        }
    }
}