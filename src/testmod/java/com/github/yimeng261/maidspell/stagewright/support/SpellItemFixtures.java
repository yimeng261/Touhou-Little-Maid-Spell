package com.github.yimeng261.maidspell.stagewright.support;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.task.TaskManager;
import com.github.yimeng261.maidspell.api.ISpellBookProvider;
import com.github.yimeng261.maidspell.api.MaidSpellHooks;
import com.github.yimeng261.maidspell.spell.manager.SpellBookManager;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

/**
 * 让女仆拿上法术物品并进入法术战斗的通用步骤；造出各模组可施放的法术物品由各适配器的测试自己负责。
 * 不引用任何法术模组，不装这些模组的场景也能加载。
 */
public final class SpellItemFixtures {
    private SpellItemFixtures() {
    }

    /** 已加载的法术提供者；对应模组没装或提供者没登记时让测试失败。 */
    public static ISpellBookProvider<?, ?> provider(Stage ctx, String modId) {
        ISpellBookProvider<?, ?> provider = SpellBookManager.getProvider(modId);
        if (provider == null) {
            throw ctx.fail("没有法术提供者 " + modId + "，已加载的是 " + SpellBookManager.getLoadedMods());
        }
        return provider;
    }

    /** 核对 provider 认得这件法术物品，再放到女仆主手（服务端线程）；背包变化的同步由女仆自己的 tick 完成。 */
    public static ItemStack equip(Stage ctx, ISpellBookProvider<?, ?> provider, EntityMaid maid, ItemStack book) {
        ctx.check(!book.isEmpty() && provider.isSpellBook(book)).as("提供者认得法术物品 " + book).isTrue();
        ctx.record("spellBook", BuiltInRegistries.ITEM.getKey(book.getItem()).toString());
        maid.setItemSlot(EquipmentSlot.MAINHAND, book);
        return maid.getMainHandItem();
    }

    /** 把女仆的工作模式切到 taskId（服务端线程），任务没注册时让测试失败。 */
    public static void assign(Stage ctx, EntityMaid maid, ResourceLocation taskId) {
        maid.setTask(TaskManager.findTask(taskId).orElseThrow(() -> ctx.fail("女仆任务未注册 " + taskId)));
    }

    /** 等这个法术的冷却写入（测试线程）：施法成功的各提供者都会经施法钩子写冷却。 */
    public static void awaitCooldown(Stage ctx, EntityMaid maid, String modId, String spellId, int within) {
        ctx.await(within, modId + " 的 " + spellId + " 进入冷却", () -> MaidSpellHooks.isOnCooldown(maid, modId, spellId));
    }
}
