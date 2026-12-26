package com.lbt.luckyblocktacz.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 幸运方块本体。
 * 注意：不重写 getDrops / spawnDestroyParticles 来做逻辑，
 * 所有奖励与惩罚都在 BlockEvent.BreakEvent（见 BreakHandler）里统一判定，
 * 这样能拿到真正的破坏者 Player，且方块本身绝不掉落。
 */
public class LuckyBlock extends Block {

    public final TierEntry tier;

    public LuckyBlock(TierEntry tier) {
        super(LuckyBlockTier.props());
        this.tier = tier;
    }

    @Override
    public void playerDestroy(Level level, Player player, BlockPos pos, BlockState state,
                              net.minecraft.world.level.block.entity.BlockEntity te,
                              net.minecraft.world.item.ItemStack stack) {
        // 关键的"不掉方块本身"：直接调父类但不走战利品表，
        // 掉落物由 BreakHandler 在 BreakEvent 里按运气值生成。
        // 这里必须先把方块清掉，否则会留下幽灵方块。
        level.removeBlock(pos, false);
        // 不调用 super.playerDestroy -> 不生成任何战利品表掉落
    }

    @Override
    public boolean canHarvestBlock(BlockState state, net.minecraft.world.level.LevelReader level,
                                   BlockPos pos, Player player) {
        // 让它能被镐加速挖掘，但破坏后不掉自身
        return true;
    }
}
