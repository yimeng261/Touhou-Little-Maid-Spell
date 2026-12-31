package com.github.yimeng261.maidspell.compat.iss4;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.Config;
import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.api.IAuthoritativeHealth;
import com.github.yimeng261.maidspell.api.IMaidSpellData;
import com.github.yimeng261.maidspell.api.ISpellBookProvider;
import com.github.yimeng261.maidspell.api.MaidSpellHooks;
import com.github.yimeng261.maidspell.api.SpellWhiteListApi;
import com.github.yimeng261.maidspell.compat.iss4.entity.winefox.MagicalWinefoxBossEntity;
import com.github.yimeng261.maidspell.spell.manager.SpellBookManager;
import com.github.yimeng261.maidspell.utils.IdMatcher;
import io.redspace.ironsspellbooks.spells.AbstractSpell;
import io.redspace.ironsspellbooks.spells.ender.TeleportSpell;
import io.redspace.skillcasting.cast.*;
import io.redspace.skillcasting.component.TargetedEntitiesData;
import io.redspace.skillcasting.event.SkillCastEvent;
import io.redspace.skillcasting.event.SkillRecastEvent;
import io.redspace.skillcasting.recast.RecastResult;
import io.redspace.skillcasting.registry.SkillcastingComponentTypes;
import io.redspace.skillcasting.resolver.MobAimDirectionResolver;
import io.redspace.skillcasting.skill.AbstractSkill;
import io.redspace.skillcasting.util.SkillcastingUtils;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingEquipmentChangeEvent;
import top.theillusivec4.curios.api.CuriosApi;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Only the maid's selection policy lives here. Skillcasting owns the actual cast. */
public final class MaidCasting extends ISpellBookProvider<MaidCasting.Data, MaidCasting.Choice> {
    private static final Map<UUID, Data> DATA = new ConcurrentHashMap<>();
    private static final Set<String> SUMMONS = Set.of("irons_spellbooks:raise_dead", "irons_spellbooks:summon_swords",
            "irons_spellbooks:summon_horse", "irons_spellbooks:summon_vex", "irons_spellbooks:summon_polar_bear");
    private static final String PORTAL = "irons_spellbooks:portal";
    private static List<String> blacklistSource;
    private static IdMatcher blacklist = IdMatcher.empty();

    /** 女仆选术与酒狐模仿共用配置，重载后才重新编译名单中的正则。 */
    public static synchronized IdMatcher spellBlacklist() {
        List<String> source = Config.ironsSpellBlacklist;
        if (blacklistSource != source) {
            blacklist = IdMatcher.from(source);
            blacklistSource = source;
        }
        return blacklist;
    }

    public record Choice(Holder<AbstractSkill> skill, int level, CastSource source, int slot) {
        String id() { return skill.value().getSkillId().toString(); }
    }

    public static final class Data extends IMaidSpellData {
        Choice choice;
        CastContext context;
        ItemStack castingEquipment = ItemStack.EMPTY;
        LivingEntity aim;
        boolean ownerCast;
        boolean interrupted;
        long nextCast;

        @Override public LivingEntity getTarget() { return ownerCast ? aim : target; }
        LivingEntity original() { return ownerCast ? target : null; }
        @Override public void resetCastingState() {
            isCasting = ownerCast = interrupted = false;
            context = null;
            choice = null;
            castingEquipment = ItemStack.EMPTY;
            aim = null;
            nextCast = 0;
        }
        @Override public void releaseRuntimeReferences() {
            resetCastingState();
            target = null;
        }
    }

    public MaidCasting() {
        super(id -> DATA.computeIfAbsent(id, ignored -> new Data()), DATA::get, DATA::remove, DATA::clear, Choice.class);
    }

    static LivingEntity originalTarget(EntityMaid maid) {
        Data data = DATA.get(maid.getUUID());
        return data == null ? null : data.original();
    }

    @Override public boolean isSpellBook(ItemStack stack) { return SpellItems.hasSpells(stack); }

    private static void collect(ItemStack stack, String location, List<Choice> out) {
        SpellItems.visit(stack, (type, slot) -> out.add(new Choice(slot.skillData().getHolder(),
                slot.getLevel(), CastSource.of(type, location), slot.index())));
    }

    @Override protected List<Choice> collectSpellFromSingleSpellBook(ItemStack stack, EntityMaid maid) {
        List<Choice> out = new ArrayList<>();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (maid.getItemBySlot(slot) == stack) {
                collect(stack, slot.getName(), out);
                return out;
            }
        }
        var inv = maid.getAvailableInv(true);
        for (int i = 0; i < inv.getSlots(); i++) {
            if (inv.getStackInSlot(i) == stack) {
                collect(stack, "maid_inventory/" + i, out);
                break;
            }
        }
        return out;
    }

    @Override protected List<Choice> collectSpellFromAvailableSpellBooks(EntityMaid maid) {
        List<Choice> out = new ArrayList<>();
        var data = getExistingData(maid);
        if (data == null) return out;
        var curios = new IdentityHashMap<ItemStack, String>();
        CuriosApi.getCuriosInventory(maid).ifPresent(inv -> inv.findCurios(SpellItems::hasSpells).forEach(found -> {
            var slot = found.slotContext();
            curios.put(found.stack(), slot.identifier() + "/" + slot.index());
        }));
        for (var stack : data.getSpellBooks()) {
            String curio = curios.get(stack);
            if (curio != null) collect(stack, curio, out);
            else out.addAll(collectSpellFromSingleSpellBook(stack, maid));
        }
        return out;
    }

    // SpellBookManager registers equipped Curios together with inventory spellbooks.
    @Override public void castSpell(EntityMaid maid) {
        if (!maid.level().isClientSide && (!SkillcastingData.has(maid) || !SkillcastingData.get(maid).isCasting())) {
            super.castSpell(maid);
        }
    }

    @Override protected void initiateCasting(EntityMaid maid) {
        Data data = getExistingData(maid);
        if (data == null) return;
        var choices = collectSpellFromAvailableSpellBooks(maid);
        if (choices.isEmpty()) return;
        var blacklist = spellBlacklist();
        var skills = SkillcastingData.get(maid);
        choices.removeIf(c -> !((AbstractSpell) c.skill().value()).isEnabled() || blacklist.matches(c.id()) || data.isSpellOnCooldown(c.id())
                || skills.cooldowns().isOnCooldown(c.skill()) || skills.recasts().hasRecast(c.skill()));
        if (choices.isEmpty()) return;
        Choice choice = choices.get(maid.getRandom().nextInt(choices.size()));
        boolean owner = SpellWhiteListApi.canTargetOwner(maid, choice.id());
        LivingEntity target = data.getTarget() != null ? data.getTarget() : maid.getTarget();
        begin(maid, data, choice, owner ? maid.getOwner() : target, owner);
    }

    static boolean command(EntityMaid maid, AbstractSpell spell, int level) {
        Data data = DATA.computeIfAbsent(maid.getUUID(), ignored -> new Data());
        if (data.isCasting() || SkillcastingData.get(maid).isCasting()
                || SpellBookManager.isCastingSlotOccupiedByOthers(maid, "irons_spellbooks")) return false;
        boolean owner = SpellWhiteListApi.canTargetOwner(maid, spell.getSkillId().toString());
        return begin(maid, data, new Choice(spell.holder(), level, CastSource.COMMAND, -1),
                owner ? maid.getOwner() : maid.getTarget(), owner);
    }

    private static boolean begin(EntityMaid maid, Data data, Choice choice, LivingEntity aim, boolean owner) {
        if (aim == null ? owner : !valid(maid, aim, owner)) return false;
        if (owner && data.getTarget() == null) data.setTarget(maid.getTarget());
        data.choice = choice;
        // Equipment changes are reported on the next entity tick, possibly after this cast began.
        // Compare against what was actually equipped when the spell was selected.
        for (var slot : EquipmentSlot.values()) {
            if (choice.source().isFromSlot(slot)) {
                data.castingEquipment = maid.getItemBySlot(slot).copy();
                break;
            }
        }
        data.aim = aim;
        data.ownerCast = owner;
        boolean started = false;
        try {
            started = startSegment(maid, data);
            data.setCasting(started);
            return started;
        } finally {
            if (!started) data.resetCastingState();
        }
    }

    private static boolean startSegment(EntityMaid maid, Data data) {
        try {
            return initiateSegment(maid, data);
        } catch (RuntimeException exception) {
            MaidSpellMod.LOGGER.warn("Cannot start {} for maid {}", data.choice.id(), maid.getUUID(), exception);
            var ref = CasterRef.entity(maid);
            var active = ref.skillcastingData().getActiveCast();
            if (active != null && active.context() == data.context) {
                SkillcastingManager.cancelCast(ref, CastEndReason.INTERRUPTED);
            }
            return false;
        }
    }

    private static boolean initiateSegment(EntityMaid maid, Data data) {
        var ref = CasterRef.entity(maid);
        if (ref.skillcastingData().isCasting()) return false;
        Choice choice = data.choice;
        var spell = choice.skill().value();
        var ctx = SkillcastingManager.buildCastContext(ref, choice.skill(), choice.level(), choice.source());
        var target = data.aim;
        if (target != null && spell.shouldAIStopCasting(ctx, maid, target)) return false;
        if (target != maid.getTarget()) {
            // These special AI hooks consult mob.getTarget() directly for their destination.
            if (spell instanceof TeleportSpell || switch (choice.id()) {
                case "irons_spellbooks:blood_step", "irons_spellbooks:frost_step", "irons_spellbooks:burning_dash" -> true;
                default -> false;
            }) return false;
            if (target != null) {
                ctx.set(SkillcastingComponentTypes.TARGETED_ENTITIES, new TargetedEntitiesData(target));
                ctx.set(SkillcastingComponentTypes.DIRECTION_RESOLVER, new MobAimDirectionResolver(target));
            }
        }
        spell.setupAIContext(ctx, maid);
        // Keep the last successful segment for cooldown settlement if a recast is refused.
        var previous = data.context;
        data.context = ctx;
        if (!SkillcastingManager.initiateCast(ref, ctx)) {
            data.context = previous;
            return false;
        }
        data.nextCast = 0;
        return true;
    }

    private static boolean valid(EntityMaid maid, LivingEntity target, boolean owner) {
        return target != null && target != maid && target.level() == maid.level()
                && IAuthoritativeHealth.combatAlive(target) && !target.isSpectator()
                && (owner ? maid.getOwner() == target : !(target instanceof Player));
    }

    private static Data owned(CastContext ctx) {
        if (!(ctx.entityOwner() instanceof EntityMaid maid)) return null;
        Data data = DATA.get(maid.getUUID());
        return data != null && data.context == ctx ? data : null;
    }

    public static boolean owns(CastContext ctx) { return owned(ctx) != null; }

    public static boolean accepts(CastContext ctx, LivingEntity target) {
        Data data = owned(ctx);
        return data != null && target == data.aim && valid((EntityMaid) ctx.entityOwner(), target, data.ownerCast);
    }

    @SubscribeEvent public static void equipmentChanged(LivingEquipmentChangeEvent event) {
        if (!(event.getEntity() instanceof EntityMaid maid) || maid.level().isClientSide || !SkillcastingData.has(maid)) return;
        var active = SkillcastingData.get(maid).getActiveCast();
        var data = active == null ? null : owned(active.context());
        if (data != null && SkillcastingUtils.shouldCancelCastOnEquipmentChange(
                active, data.castingEquipment, event.getTo(), event.getSlot())) {
            SkillcastingManager.cancelCast(active.context().caster(), CastEndReason.INTERRUPTED);
        }
    }

    @SubscribeEvent public static void checkTarget(SkillCastEvent.PreCast event) {
        var ctx = event.getCastContext();
        if (owned(ctx) == null || !(ctx.level() instanceof ServerLevel level)) return;
        var selected = SkillcastingUtils.getTargetedLivingEntity(level, ctx);
        if (selected instanceof Player && !accepts(ctx, selected)) event.setCanceled(true);
    }

    @SubscribeEvent public static void onCast(SkillCastEvent.PostCast event) {
        var ctx = event.getCastContext();
        if (ctx.entityOwner() instanceof MagicalWinefoxBossEntity boss) boss.finishCopiedChannel(ctx);
        Data data = owned(ctx);
        if (data != null) MaidSpellHooks.onSpellCast((EntityMaid) ctx.entityOwner(), "irons_spellbooks", data.choice.id(), data.aim);
    }

    @SubscribeEvent public static void onRecast(SkillRecastEvent.Start event) {
        Data data = owned(event.getCastContext());
        if (data != null && SUMMONS.contains(data.choice.id())) event.setCanceled(true);
    }

    @SubscribeEvent public static void complete(SkillCastEvent.Complete event) {
        var ctx = event.getCastContext();
        if (ctx.entityOwner() instanceof MagicalWinefoxBossEntity boss) boss.spellFinished(ctx, event.getCastEndReason());
        Data data = owned(ctx);
        if (data == null) return;
        // Complete precedes creation/consumption of the recast window. Inspect it on the next provider tick.
        data.interrupted = !event.getCastEndReason().isCompletion();
        data.nextCast = ctx.level().getGameTime() + 10;
    }

    @Override public void processContinuousCasting(EntityMaid maid) {
        Data data = getExistingData(maid.getUUID());
        if (data == null || !data.isCasting()) return;
        var skills = SkillcastingData.get(maid);
        var active = skills.getActiveCast();
        if (data.interrupted || data.aim != null && (!valid(maid, data.aim, data.ownerCast)
                || data.choice.skill().value().shouldAIStopCasting(data.context, maid, data.aim))) {
            stopCasting(maid);
            return;
        }
        boolean needsSource = data.choice.slot() >= 0;
        if (active != null && active.context() == data.context) {
            if (needsSource && maid.tickCount % 5 == 0 && !collectSpellFromAvailableSpellBooks(maid).contains(data.choice)) {
                stopCasting(maid);
            }
            return;
        }
        if (!skills.recasts().hasRecast(data.choice.skill()) || !autoRecast(data)) {
            finish(maid, data);
            return;
        }
        if (active != null || data.nextCast == 0) {
            stopCasting(maid);
            return;
        }
        if (maid.level().getGameTime() < data.nextCast) return;
        if ((needsSource && !collectSpellFromAvailableSpellBooks(maid).contains(data.choice)) || !startSegment(maid, data)) {
            stopCasting(maid);
        }
    }

    private static boolean autoRecast(Data data) {
        return !PORTAL.equals(data.choice.id()) && !data.context.has(SkillcastingComponentTypes.SUMMONED_ENTITY_DATA);
    }

    @Override public void stopCasting(EntityMaid maid) {
        Data data = getExistingData(maid.getUUID());
        if (data == null || !data.isCasting()) return;
        var ref = CasterRef.entity(maid);
        var active = ref.skillcastingData().getActiveCast();
        if (active != null && active.context() == data.context) {
            SkillcastingManager.cancelCast(ref, CastEndReason.INTERRUPTED);
            if (ref.skillcastingData().getActiveCast() == active) return;
        }
        if (autoRecast(data) && ref.skillcastingData().getActiveCast() == null) {
            ref.skillcastingData().recasts().removeRecast(ref, data.choice.skill(), RecastResult.INTERRUPTED);
        }
        finish(maid, data);
    }

    private static void finish(EntityMaid maid, Data data) {
        int ticks = data.context.getOrDefault(SkillcastingComponentTypes.COOLDOWN_TICKS, 0);
        String id = data.choice.id();
        data.resetCastingState();
        data.setSpellCooldown(id, ticks, maid);
    }
}
