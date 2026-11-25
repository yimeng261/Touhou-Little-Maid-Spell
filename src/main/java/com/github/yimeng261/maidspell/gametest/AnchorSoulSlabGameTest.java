package com.github.yimeng261.maidspell.gametest;

import com.github.tartaricacid.touhoulittlemaid.api.event.MaidAndItemTransformEvent;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.init.InitEntities;
import com.github.tartaricacid.touhoulittlemaid.init.InitItems;
import com.github.tartaricacid.touhoulittlemaid.item.ItemPhoto;
import com.github.tartaricacid.touhoulittlemaid.item.ItemSmartSlab;
import com.github.yimeng261.maidspell.MaidSpellMod;
import com.github.yimeng261.maidspell.item.MaidSpellItems;
import com.github.yimeng261.maidspell.network.message.MaidEntityRestoreMessage;
import com.github.yimeng261.maidspell.utils.AnchorCoreProtection;
import com.github.yimeng261.maidspell.utils.MaidHardRemovalProtection;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

@GameTestHolder(MaidSpellMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AnchorSoulSlabGameTest {
    private AnchorSoulSlabGameTest() {}

    @GameTest(template = "gametest/empty", templateNamespace = MaidSpellMod.MOD_ID, timeoutTicks = 100)
    public static void anchoredMaidSlabRoundTrip(GameTestHelper helper) throws ReflectiveOperationException {
        var level = helper.getLevel();
        var owner = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "slab-test-owner"));
        new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), owner);
        // TLM resolves ownership via PlayerList. The fixture only needs the UUID registration, not a network login.
        @SuppressWarnings("unchecked")
        var onlineByUuid = (Map<UUID, ServerPlayer>) AnchorIndexGameTest.handle(PlayerList.class, Map.class,
                "playersByUUID", "f_11197_").get(level.getServer().getPlayerList());
        EntityMaid maid = InitEntities.MAID.get().create(level);
        if (maid == null) throw new IllegalStateException("could not construct maid fixture");

        BlockPos ground = new BlockPos(1, 0, 1);
        helper.setBlock(ground, Blocks.STONE);
        BlockPos releasePos = helper.absolutePos(ground);
        maid.setPos(Vec3.atBottomCenterOf(releasePos.above()));
        maid.setNoAi(true);
        maid.tame(owner);
        maid.getMaidBauble().setStackInSlot(0, new ItemStack(MaidSpellItems.ANCHOR_CORE.get()));
        var uuid = maid.getUUID();
        onlineByUuid.put(owner.getUUID(), owner);
        try {
            helper.assertTrue(level.addFreshEntity(maid), "maid fixture must join the world");
            MaidHardRemovalProtection.rememberIfProtected(maid);
            helper.assertTrue(maid.isOwnedBy(owner), "owner lookup must resolve the test player in the world");
            helper.assertTrue(MaidHardRemovalProtection.isRegisteredForIndexGuard(maid), "anchor must be armed before capture");
            owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(InitItems.SMART_SLAB_EMPTY.get()));
            helper.assertTrue(maid.mobInteract(owner, InteractionHand.MAIN_HAND).consumesAction(), "maid must handle the main-hand interaction");

            ItemStack filledSlab = owner.getMainHandItem();
            helper.assertTrue(filledSlab.is(InitItems.SMART_SLAB_HAS_MAID.get()), "owner must receive a filled slab");
            helper.assertTrue(uuid.equals(ItemSmartSlab.getMaidData(filledSlab).getUUID("UUID")), "slab must preserve maid identity");
            helper.assertTrue(maid.isRemoved() && level.getEntity(uuid) == null, "capture must remove the original instance");
            helper.assertTrue(!MaidHardRemovalProtection.isRegisteredForIndexGuard(maid), "capture must retire the old registration");

            ItemStack duplicate = filledSlab.copy();
            helper.assertTrue(release(owner, releasePos).consumesAction(), "owner must be able to release the maid");
            helper.assertTrue(owner.getMainHandItem().is(InitItems.SMART_SLAB_EMPTY.get()), "successful release must empty the slab");
            EntityMaid released = (EntityMaid) level.getEntity(uuid);
            helper.assertTrue(released != null && released != maid && released.isOwnedBy(owner), "release must recreate the owned maid");
            helper.assertTrue(AnchorCoreProtection.hasAnchorCore(released), "round trip must preserve the anchor item");
            helper.assertTrue(MaidHardRemovalProtection.isRegisteredForIndexGuard(released), "release must arm the new instance");

            released.discard();
            helper.assertTrue(level.getEntity(uuid) == released && !released.isRemoved(), "capture permission must not outlive the interaction");

            owner.setItemInHand(InteractionHand.MAIN_HAND, duplicate);
            helper.assertTrue(release(owner, releasePos) == InteractionResult.FAIL, "release with an occupied UUID must fail");
            helper.assertTrue(owner.getMainHandItem() == duplicate && level.getEntity(uuid) == released,
                    "rejected release must preserve the filled slab and original entity");
        } finally {
            if (level.getEntity(uuid) instanceof EntityMaid live) {
                MaidHardRemovalProtection.runAuthorizedRemoval(live, live::discard);
            }
            onlineByUuid.remove(owner.getUUID(), owner);
        }
        helper.succeed();
    }

    @GameTest(template = "gametest/empty", templateNamespace = MaidSpellMod.MOD_ID, timeoutTicks = 100)
    public static void lostAnchoredMaidDoesNotGenerateSlab(GameTestHelper helper) {
        var level = helper.getLevel();
        EntityMaid maid = InitEntities.MAID.get().create(level);
        if (maid == null) throw new IllegalStateException("could not construct maid fixture");
        maid.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 1, 1))));
        maid.getMaidBauble().setStackInSlot(0, new ItemStack(MaidSpellItems.ANCHOR_CORE.get()));
        helper.assertTrue(level.addFreshEntity(maid), "maid fixture must join the world");
        MaidHardRemovalProtection.runAuthorizedRemoval(maid, maid::discard);
        helper.assertTrue(maid.isRemoved() && level.getEntity(maid.getUUID()) == null, "maid fixture must be detached");

        AtomicBoolean serializedToSlab = new AtomicBoolean();
        Consumer<MaidAndItemTransformEvent.ToItem> listener = event -> {
            if (event.getMaid() == maid && event.getItem().is(InitItems.SMART_SLAB_HAS_MAID.get())) {
                serializedToSlab.set(true);
            }
        };
        MinecraftForge.EVENT_BUS.addListener(listener);
        try {
            // Model a pending protection check whose tracked entity was already detached.
            MaidHardRemovalProtection.handleBlockedRemoveCall(maid, Entity.RemovalReason.DISCARDED, "gametest");
            MaidHardRemovalProtection.tick(level.getServer());
            helper.assertTrue(!serializedToSlab.get(), "hard-removal checks must not serialize a lost maid to a slab");
        } finally {
            MinecraftForge.EVENT_BUS.unregister(listener);
            MaidHardRemovalProtection.forgetRegistration(maid);
        }
        helper.succeed();
    }

    @GameTest(template = "gametest/empty", templateNamespace = MaidSpellMod.MOD_ID, timeoutTicks = 100)
    public static void restorePacketPreservesMaidHealth(GameTestHelper helper) {
        EntityMaid original = InitEntities.MAID.get().create(helper.getLevel());
        EntityMaid replica = InitEntities.MAID.get().create(helper.getLevel());
        if (original == null || replica == null) throw new IllegalStateException("could not construct maid fixtures");
        var maxHealth = original.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth == null) throw new IllegalStateException("maid must have max health attribute");
        maxHealth.setBaseValue(60.0);
        maxHealth.addTransientModifier(new AttributeModifier("test affection bonus", 20.0, AttributeModifier.Operation.ADDITION));
        original.setHealth(73.0F);
        helper.assertTrue(original.getMaxHealth() == 80.0F && original.getHealth() == 73.0F, "fixture must have non-default health");
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            MaidEntityRestoreMessage.encode(MaidEntityRestoreMessage.remoteSnapshot(original), buffer);
            var decoded = MaidEntityRestoreMessage.decode(buffer);
            decoded.applySyncedState(replica);
            decoded.applySyncedState(replica);
            helper.assertTrue(replica.getMaxHealth() == 80.0F && replica.getHealth() == 73.0F,
                    "restore must preserve current and maximum health across repeated packets");
        } finally {
            buffer.release();
        }
        helper.succeed();
    }

    @GameTest(template = "gametest/empty", templateNamespace = MaidSpellMod.MOD_ID, timeoutTicks = 100)
    public static void anchoredMaidCameraPhotoRoundTrip(GameTestHelper helper) throws ReflectiveOperationException {
        var level = helper.getLevel();
        var owner = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "camera-test-owner"));
        new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), owner);
        @SuppressWarnings("unchecked")
        var onlineByUuid = (Map<UUID, ServerPlayer>) AnchorIndexGameTest.handle(PlayerList.class, Map.class,
                "playersByUUID", "f_11197_").get(level.getServer().getPlayerList());
        EntityMaid maid = InitEntities.MAID.get().create(level);
        if (maid == null) throw new IllegalStateException("could not construct maid fixture");

        BlockPos ground = new BlockPos(1, 0, 1);
        helper.setBlock(ground, Blocks.STONE);
        BlockPos releasePos = helper.absolutePos(ground);
        maid.setPos(Vec3.atBottomCenterOf(releasePos.above()));
        maid.setNoAi(true);
        maid.tame(owner);
        maid.getMaidBauble().setStackInSlot(0, new ItemStack(MaidSpellItems.ANCHOR_CORE.get()));
        var uuid = maid.getUUID();
        onlineByUuid.put(owner.getUUID(), owner);
        try {
            helper.assertTrue(level.addFreshEntity(maid), "maid fixture must join the world");
            MaidHardRemovalProtection.rememberIfProtected(maid);
            helper.assertTrue(MaidHardRemovalProtection.isRegisteredForIndexGuard(maid), "anchor must be armed before camera capture");

            owner.setPos(maid.getX(), maid.getY(), maid.getZ() + 2.0D);
            owner.lookAt(EntityAnchorArgument.Anchor.EYES,
                    new Vec3(maid.getX(), maid.getBoundingBox().minY + maid.getEyeHeight() * 2.0D / 3.0D, maid.getZ()));
            ItemStack camera = new ItemStack(InitItems.CAMERA.get());
            owner.setItemInHand(InteractionHand.MAIN_HAND, camera);

            var useResult = camera.getItem().use(level, owner, InteractionHand.MAIN_HAND);
            helper.assertTrue(useResult.getResult().consumesAction(), "camera capture must succeed for owned anchored maid");
            helper.assertTrue(maid.isRemoved() && level.getEntity(uuid) == null, "camera capture must remove the original maid");
            helper.assertTrue(!MaidHardRemovalProtection.isRegisteredForIndexGuard(maid), "camera capture must retire the old registration");

            var droppedPhotos = level.getEntitiesOfClass(ItemEntity.class,
                    new AABB(owner.blockPosition()).inflate(3.0D),
                    item -> item.getItem().is(InitItems.PHOTO.get()));
            helper.assertTrue(droppedPhotos.size() == 1, "camera capture must drop exactly one photo");
            ItemStack photo = droppedPhotos.get(0).getItem().copy();
            droppedPhotos.forEach(Entity::discard);
            helper.assertTrue(ItemPhoto.hasMaidData(photo) && uuid.equals(ItemPhoto.getMaidData(photo).getUUID("UUID")),
                    "photo must preserve maid identity");

            ItemStack duplicate = photo.copy();
            owner.setItemInHand(InteractionHand.MAIN_HAND, photo);
            helper.assertTrue(release(owner, releasePos).consumesAction(), "owner must be able to release maid from photo");
            helper.assertTrue(owner.getMainHandItem().isEmpty(), "successful photo release must consume the photo");

            EntityMaid released = (EntityMaid) level.getEntity(uuid);
            helper.assertTrue(released != null && released != maid && released.isOwnedBy(owner),
                    "photo release must recreate the owned maid");
            helper.assertTrue(AnchorCoreProtection.hasAnchorCore(released), "photo round trip must preserve the anchor item");
            helper.assertTrue(MaidHardRemovalProtection.isRegisteredForIndexGuard(released),
                    "photo release must arm the new instance");

            released.discard();
            helper.assertTrue(level.getEntity(uuid) == released && !released.isRemoved(),
                    "camera capture permission must not outlive the interaction");

            owner.setItemInHand(InteractionHand.MAIN_HAND, duplicate);
            helper.assertTrue(release(owner, releasePos) == InteractionResult.FAIL,
                    "photo release with an occupied UUID must fail");
            helper.assertTrue(owner.getMainHandItem() == duplicate && duplicate.getCount() == 1
                            && level.getEntity(uuid) == released,
                    "rejected photo release must preserve the photo and original entity");
        } finally {
            if (level.getEntity(uuid) instanceof EntityMaid live) {
                MaidHardRemovalProtection.runAuthorizedRemoval(live, live::discard);
            }
            onlineByUuid.remove(owner.getUUID(), owner);
        }
        helper.succeed();
    }

    private static InteractionResult release(Player owner, BlockPos pos) {
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        return owner.getMainHandItem().useOn(new UseOnContext(owner, InteractionHand.MAIN_HAND, hit));
    }
}
