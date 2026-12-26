package com.lbt.luckyblocktacz.event;

import com.lbt.luckyblocktacz.block.LuckyBlock;
import com.lbt.luckyblocktacz.block.LuckyBlockTier;
import com.lbt.luckyblocktacz.loot.LootRegistry;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * 玩家破坏幸运方块时：取消原版掉落，改为按运气等级触发奖励/惩罚。
 */
public final class BreakHandler {

    private BreakHandler() {}

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent e) {
        BlockState st = e.getState();
        if (!(st.getBlock() instanceof LuckyBlock lb)) return;
        if (!(e.getPlayer() instanceof ServerPlayer sp)) return;

        LuckyBlockTier.TierEntry tier = lb.tier;
        Level level = sp.level();

        // 阻止原版掉落（方块自身不进掉落表）
        e.setCanceled(true);
        level.removeBlock(e.getPos(), false);
        try { e.setExpToDrop(0); } catch (Throwable ignored) {}

        LootRegistry.trigger((net.minecraft.server.level.ServerLevel) level, e.getPos(), sp, tier);
    }
}
