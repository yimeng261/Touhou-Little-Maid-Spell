package com.github.yimeng261.maidspell.dimension;

import com.github.yimeng261.maidspell.MaidSpellMod;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;

/** Registers the destination of a pre-index copy when upgrading an existing save. */
@Mod.EventBusSubscriber(modid = MaidSpellMod.MOD_ID)
public final class RetreatImprintSiteCommand {
    private static final String KEY = "commands." + MaidSpellMod.MOD_ID + ".retreat_imprint.";

    private RetreatImprintSiteCommand() {
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("maidspell_retreat_imprint").requires(source -> source.hasPermission(2))
                .then(Commands.literal("register_legacy")
                        .then(Commands.argument("from", BlockPosArgument.blockPos())
                                .then(Commands.argument("to", BlockPosArgument.blockPos()).executes(context -> {
                                    var source = context.getSource();
                                    BoundingBox box = BoundingBox.fromCorners(BlockPosArgument.getBlockPos(context, "from"),
                                            BlockPosArgument.getBlockPos(context, "to"));
                                    try {
                                        RetreatImprintSites.registerLegacy(source.getLevel(), box);
                                    } catch (IllegalArgumentException e) {
                                        throw new SimpleCommandExceptionType(Component.translatable(KEY + "invalid_bounds")).create();
                                    } catch (IOException e) {
                                        MaidSpellMod.LOGGER.error("Could not register legacy retreat imprint", e);
                                        throw new SimpleCommandExceptionType(Component.translatable(KEY + "save_failed")).create();
                                    }
                                    var center = box.getCenter();
                                    source.sendSuccess(() -> Component.translatable(KEY + "registered", center.getX(), center.getY(), center.getZ()), true);
                                    return 1;
                                })))));
    }
}
