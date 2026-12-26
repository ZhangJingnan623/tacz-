package com.lbt.luckyblocktacz.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 幸运方块本体。
 * 掉落逻辑统一在 BlockEvent.BreakEvent（见 BreakHandler）里判定，
 * 方块本身绝不掉落。
 */
public class LuckyBlock extends Block {

    public final LuckyBlockTier.TierEntry tier;

    public LuckyBlock(LuckyBlockTier.TierEntry tier) {
        super(LuckyBlockTier.props());
        this.tier = tier;
    }

    @Override
    public void playerDestroy(Level level, Player player, BlockPos pos, BlockState state,
                              net.minecraft.world.level.block.entity.BlockEntity te,
                              net.minecraft.world.item.ItemStack stack) {
        // 先把方块清掉，不留幽灵方块；不调 super -> 不走战利品表 -> 不掉自身
        level.removeBlock(pos, false);
    }
}
