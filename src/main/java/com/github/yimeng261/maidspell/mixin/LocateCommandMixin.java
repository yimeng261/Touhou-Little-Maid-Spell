package com.github.yimeng261.maidspell.mixin;

import com.github.yimeng261.maidspell.Config;
import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.dimension.RetreatImprintSites;
import com.github.yimeng261.maidspell.dimension.TheRetreatDimension;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.datafixers.util.Pair;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.ResourceOrTagKeyArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.commands.LocateCommand;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Mixin到LocateCommand：隐世之境只能在归隐之地里查找，主世界里只能找到已完成的隐世之境拓印
 */
@Mixin(LocateCommand.class)
public class LocateCommandMixin {
    @Unique
    private static final ResourceLocation HIDDEN_RETREAT_ID =
            ResourceLocation.fromNamespaceAndPath(MaidSpellMod.MOD_ID, "hidden_retreat");

    @Unique
    private static final DynamicCommandExceptionType ERROR_STRUCTURE_INVALID =
            new DynamicCommandExceptionType(id -> Component.translatable("commands.locate.structure.invalid", id));

    @Inject(method = "locateStructure", at = @At("HEAD"))
    private static void onLocateStructure(
            CommandSourceStack source,
            ResourceOrTagKeyArgument.Result<Structure> structure,
            CallbackInfoReturnable<Integer> cir) throws CommandSyntaxException {
        var key = structure.unwrap().left();
        if (key.isPresent()) {
            ResourceLocation structureId = key.get().location();
            if (HIDDEN_RETREAT_ID.equals(structureId)) {
                ResourceLocation dimId = source.getLevel().dimension().location();
                if (!TheRetreatDimension.isRetreatDimension(dimId)) {
                    if (RetreatImprintSites.nearest(source.getLevel(), BlockPos.containing(source.getPosition())) == null) {
                        throw ERROR_STRUCTURE_INVALID.create(structureId.toString());
                    }
                    return;
                }
                // 共享模式+配额限制下，/locate 无法获取搜索许可，阻止无意义的区块生成
                if (!Config.enablePrivateDimensions && Config.enableSharedQuotaLimit) {
                    throw ERROR_STRUCTURE_INVALID.create(structureId.toString());
                }
            }
        }
    }

    /** 主世界的拓印不是世界生成的结构起点，按水平距离和真正生成的结构比远近，取更近的一个。 */
    @WrapOperation(method = "locateStructure", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/ChunkGenerator;findNearestMapStructure(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/HolderSet;Lnet/minecraft/core/BlockPos;IZ)Lcom/mojang/datafixers/util/Pair;"))
    private static Pair<BlockPos, Holder<Structure>> maidspell$locateImprint(ChunkGenerator generator, ServerLevel level,
            HolderSet<Structure> structures, BlockPos origin, int radius, boolean skipKnown,
            Operation<Pair<BlockPos, Holder<Structure>>> original) {
        Holder<Structure> retreat = structures.stream().filter(holder -> holder.is(HIDDEN_RETREAT_ID))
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
