package com.github.yimeng261.maidspell.mixin;

import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.dimension.RetreatImprintSites;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.datafixers.util.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.commands.LocateCommand;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LocateCommand.class)
public abstract class LocateCommandMixin {
    @Unique
    private static final ResourceLocation MAIDSPELL_HIDDEN_RETREAT = new ResourceLocation(MaidSpellMod.MOD_ID, "hidden_retreat");

    @WrapOperation(method = "locateStructure", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/ChunkGenerator;findNearestMapStructure(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/HolderSet;Lnet/minecraft/core/BlockPos;IZ)Lcom/mojang/datafixers/util/Pair;"))
    private static Pair<BlockPos, Holder<Structure>> maidspell$locateImprint(ChunkGenerator generator, ServerLevel level,
            HolderSet<Structure> structures, BlockPos origin, int radius, boolean skipKnown,
            Operation<Pair<BlockPos, Holder<Structure>>> original) {
        Holder<Structure> retreat = structures.stream().filter(holder -> holder.is(MAIDSPELL_HIDDEN_RETREAT))
                .findFirst().orElse(null);
        BlockPos imprint = retreat == null ? null : RetreatImprintSites.nearest(level, origin);
        if (imprint != null && structures.size() == 1) {
            return Pair.of(imprint, retreat);
        }
        var generated = original.call(generator, level, structures, origin, radius, skipKnown);
        if (imprint != null && (generated == null || RetreatImprintSites.horizontalDistanceSquared(origin, imprint)
                < RetreatImprintSites.horizontalDistanceSquared(origin, generated.getFirst()))) {
            return Pair.of(imprint, retreat);
        }
        return generated;
    }
}
