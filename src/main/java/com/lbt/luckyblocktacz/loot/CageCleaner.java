package com.lbt.luckyblocktacz.loot;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 惩罚方块限时还原：水牢 / 岩浆牢 / 蛛网牢 / 脚下掏空这类"摆一地方块"的惩罚，
 * 到期自动把方块还原成放置前的状态，不再永久留在世界里。
 *
 * 用静态块自己注册 Forge 事件，不需要改动模组主类。
 * 第一次调用 schedule() 时类被加载，此时事件总线早已就绪。
 */
public final class CageCleaner {

    private static final List<Job> JOBS = new ArrayList<>();

    static {
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ServerTickEvent e) -> CageCleaner.tick());
    }

    private CageCleaner() {}

    /** 记录每个位置原来的方块状态，ticks 后还原 */
    public static void schedule(Level level, List<Restore> restores, int ticks) {
        if (restores == null || restores.isEmpty()) return;
        JOBS.add(new Job(level, new ArrayList<>(restores), Math.max(1, ticks)));
    }

    private static synchronized void tick() {
        if (JOBS.isEmpty()) return;
        Iterator<Job> it = JOBS.iterator();
        while (it.hasNext()) {
            Job j = it.next();
            if (--j.left > 0) continue;
            try {
                for (Restore r : j.restores) {
                    j.level.setBlock(r.pos, r.state, 3);
                }
            } catch (Throwable ignored) { }
            it.remove();
        }
    }

    public static final class Restore {
        final BlockPos pos;
        final BlockState state;
        public Restore(BlockPos pos, BlockState state) {
            this.pos = pos; this.state = state;
        }
    }

    private static final class Job {
        final Level level;
        final List<Restore> restores;
        int left;
        Job(Level level, List<Restore> restores, int left) {
            this.level = level; this.restores = restores; this.left = left;
        }
    }
}
