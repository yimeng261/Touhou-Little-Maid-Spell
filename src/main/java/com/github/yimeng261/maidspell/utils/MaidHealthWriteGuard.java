package com.github.yimeng261.maidspell.utils;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.yimeng261.maidspell.mixin.accessor.SynchedEntityDataMixin;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;

public final class MaidHealthWriteGuard {
    private static final ThreadLocal<Write> CURRENT = new ThreadLocal<>();

    private MaidHealthWriteGuard() {}

    private static final class Write {
        final EntityMaid maid;
        final SynchedEntityData.DataItem<?> item;
        final float health;
        boolean consumed;

        Write(EntityMaid maid, SynchedEntityData.DataItem<?> item, float health) {
            this.maid = maid;
            this.item = item;
            this.health = health;
        }
    }

    public static boolean permits(EntityMaid maid, SynchedEntityData.DataItem<?> item, float health) {
        Write write = CURRENT.get();
        return write != null && !write.consumed && write.maid == maid && write.item == item
                && Float.compare(write.health, health) == 0;
    }

    public static boolean consume(EntityMaid maid, SynchedEntityData.DataItem<?> item, float health) {
        if (!permits(maid, item, health)) return false;
        CURRENT.get().consumed = true;
        return true;
    }

    public static void write(EntityMaid maid, EntityDataAccessor<Float> accessor, float health, boolean force) {
        if (!SoulBookHealthProtection.isProtected(maid)) writeAuthorized(maid, accessor, health, force);
    }

    static void writeAuthorized(EntityMaid maid, EntityDataAccessor<Float> accessor, float health, boolean force) {
        SynchedEntityData data = maid.getEntityData();
        var item = ((SynchedEntityDataMixin) data).getItemsById().get(accessor.getId());
        Write previous = CURRENT.get();
        CURRENT.set(new Write(maid, item, health));
        try {
            data.set(accessor, health, force);
        } finally {
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        }
    }
}
