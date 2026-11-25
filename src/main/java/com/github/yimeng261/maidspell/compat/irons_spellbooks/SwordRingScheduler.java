package com.github.yimeng261.maidspell.compat.irons_spellbooks;

import com.github.yimeng261.maidspell.MaidSpellMod;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * 按 tick 延迟执行的服务端任务队列，供剑牢这种"分圈次第落下"的法术使用。
 *
 * <p>{@code MinecraftServer.tell} / {@code level.getServer().execute} 都只把任务塞进"当前 tick"
 * 的队列，不支持指定未来 tick；{@code TickTask} 里的 tick 只被 {@code shouldRun} 当作"超时多久
 * 就无条件执行"的兜底，所以这里自己维护一个按目标 tick 排序的队列。
 */
public final class SwordRingScheduler {
    private static final List<ScheduledTask> PENDING = new ArrayList<>();
    private static boolean registered;
    private static boolean clockSynced;
    private static long serverTick;

    private SwordRingScheduler() {
    }

    /**
     * 追加一个延迟任务，并始终维持按 {@code executeAt} 递增有序（同 tick 按 FIFO 顺序），
     * 避免非链式短延迟任务被尾插在长延迟任务之后造成队头阻塞。
     *
     * @param chain 为 {@code true} 时接在当前队列末尾的任务之后再延迟；
     *              为 {@code false} 时从当前时刻起算延迟
     */
    public static void schedule(ServerLevel level, int delayTicks, boolean chain, Runnable task) {
        MinecraftServer server = level.getServer();
        if (server == null || task == null) {
            return;
        }
        ensureRegistered();

        if (!clockSynced) {
            serverTick = server.getTickCount();
            clockSynced = true;
        }

        int clampedDelay = Math.max(0, delayTicks);
        long executeAt;
        if (chain && !PENDING.isEmpty()) {
            ScheduledTask last = PENDING.get(PENDING.size() - 1);
            executeAt = last.executeAt() + clampedDelay;
        } else {
            executeAt = serverTick + clampedDelay;
        }

        ScheduledTask entry = new ScheduledTask(server, level, executeAt, task);
        int insertIndex = PENDING.size();
        while (insertIndex > 0 && PENDING.get(insertIndex - 1).executeAt() > executeAt) {
            insertIndex--;
        }
        PENDING.add(insertIndex, entry);
    }

    private static void ensureRegistered() {
        if (!registered) {
            MinecraftForge.EVENT_BUS.register(SwordRingScheduler.class);
            registered = true;
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }

        serverTick++;
        if (PENDING.isEmpty()) {
            return;
        }

        // 队列严格按 executeAt 递增排列，可以边跑边从头删。
        while (!PENDING.isEmpty() && PENDING.get(0).executeAt() <= serverTick) {
            ScheduledTask scheduled = PENDING.remove(0);
            if (scheduled.server().isRunning()
                    && scheduled.level().getServer() == scheduled.server()) {
                try {
                    scheduled.task().run();
                } catch (RuntimeException e) {
                    MaidSpellMod.LOGGER.error("SwordRingScheduler task failed", e);
                }
            }
        }
    }

    @SubscribeEvent
    public static void onServerAboutToStart(ServerAboutToStartEvent event) {
        PENDING.clear();
        serverTick = 0L;
        clockSynced = false;
    }

    /** 关服时清空，避免把上一局的服务端、维度对象留在静态队列里。 */
    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        PENDING.clear();
        serverTick = 0L;
        clockSynced = false;
    }

    /** 同一法术的所有分圈任务共用一条队列，后面的任务链在它后面累计延迟。 */
    private record ScheduledTask(MinecraftServer server, ServerLevel level,
                                 long executeAt, Runnable task) {
    }
}
