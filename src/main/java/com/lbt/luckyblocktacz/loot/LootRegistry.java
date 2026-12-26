package com.lbt.luckyblocktacz.loot;

import com.lbt.luckyblocktacz.block.LuckyBlockTier;
import com.lbt.luckyblocktacz.config.LBTConfig;
import com.lbt.luckyblocktacz.util.TaczBridge;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

import java.util.*;

/** 奖励 / 惩罚效果库。按运气值决定正负，其余随机。 */
public final class LootRegistry {

    private LootRegistry() {}

    /** 方块被挖掉时调用。luck = -50 / -3 / 0 / +50 */
    public static void trigger(ServerLevel level, BlockPos pos, ServerPlayer player,
                               LuckyBlockTier.TierEntry tier) {
        int luck = tier.luck;
        RandomSource r = level.getRandom();

        if (luck < 0 && LBTConfig.enablePunish.get() && r.nextDouble() < chanceBad(luck)) {
            punish(level, pos, player, luck, r);
        } else {
            reward(level, pos, player, luck, r);
        }

        if (luck >= 50 && LBTConfig.enableRewardExtra.get() && r.nextDouble() < 0.35) {
            extraReward(level, pos, player, r);
        }
    }

    private static double chanceBad(int luck) {
        return luck <= -50 ? 0.75 : 0.45; // -3 也有概率小惩罚
    }

    /* ===================== 奖励 ===================== */

    private static void reward(ServerLevel level, BlockPos pos, ServerPlayer p, int luck, RandomSource r) {
        boolean gun = LBTConfig.enableGun.get() && r.nextDouble() < LBTConfig.gunChance(luck);
        if (gun) {
            List<ItemStack> drops = TaczBridge.randomGunWithAmmo(r, LBTConfig.ammoStacks(luck));
            if (drops.isEmpty() && !TaczBridge.available()) {
                p.displayClientMessage(
                        Component.literal("§c[幸运方块] 未检测到 TaCZ，无法生成枪械"), false);
            }
            for (ItemStack s : drops) pop(level, pos, s);
        } else {
            // 没出枪也给点实用的：矿石 / 食物 / 经验
            for (ItemStack s : oreOrSupplies(r)) pop(level, pos, s);
            pop(level, pos, new ItemStack(Items.EXPERIENCE_BOTTLE, 1 + r.nextInt(3)));
        }
        // 鸿运方块额外必给护甲材料与金苹果
        if (luck >= 50) {
            pop(level, pos, new ItemStack(Items.GOLDEN_APPLE, 1 + r.nextInt(2)));
            pop(level, pos, new ItemStack(Items.DIAMOND, 2 + r.nextInt(3)));
        }
    }

    private static void extraReward(ServerLevel level, BlockPos pos, ServerPlayer p, RandomSource r) {
        int pick = r.nextInt(4);
        switch (pick) {
            case 0 -> { // 附魔神装一件
                ItemStack a = switch (r.nextInt(3)) {
                    case 0 -> new ItemStack(Items.DIAMOND_CHESTPLATE);
                    case 1 -> new ItemStack(Items.DIAMOND_HELMET);
                    default -> new ItemStack(Items.DIAMOND_LEGGINGS);
                };
                net.minecraft.world.item.enchantment.EnchantmentHelper.enchantItem(
                        r, a, 30, true);
                pop(level, pos, a);
            }
            case 1 -> pop(level, pos, new ItemStack(Items.NETHERITE_INGOT, 1 + r.nextInt(2)));
            case 2 -> pop(level, pos, new ItemStack(Items.ENDER_PEARL, 4 + r.nextInt(4)));
            default -> { // 临时增益
                p.addEffect(new MobEffectInstance(MobEffects.LUCK, 1200, 1));
                p.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 400, 1));
                p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 800, 0));
            }
        }
    }

    private static List<ItemStack> oreOrSupplies(RandomSource r) {
        List<ItemStack> l = new ArrayList<>();
        ItemStack[] pool = {
                new ItemStack(Items.IRON_INGOT, 8 + r.nextInt(16)),
                new ItemStack(Items.GOLD_INGOT, 4 + r.nextInt(8)),
                new ItemStack(Items.DIAMOND, 1 + r.nextInt(3)),
                new ItemStack(Items.GUNPOWDER, 8 + r.nextInt(16)),
                new ItemStack(Items.COOKED_BEEF, 8 + r.nextInt(8)),
                new ItemStack(Items.EMERALD, 4 + r.nextInt(8)),
        };
        int n = 1 + r.nextInt(2);
        for (int i = 0; i < n; i++) l.add(pool[r.nextInt(pool.length)]);
        return l;
    }

    /* ===================== 惩罚 ===================== */

    private static void punish(ServerLevel level, BlockPos pos, ServerPlayer p, int luck, RandomSource r) {
        List<Runnable> pool = new ArrayList<>(List.of(
                () -> waterCage(level, pos),                 // 水牢
                () -> lavaCage(level, pos),                  // 岩浆牢
                () -> cobwebCage(level, pos),                // 蛛网牢
                () -> tnt(level, pos, 4),                    // 定点炸
                () -> lightning(level, pos),                 // 雷击
                () -> spawnWave(level, pos, luck),            // 刷怪
                () -> p.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 200, 0)),
                () -> p.addEffect(new MobEffectInstance(MobEffects.POISON, 200, luck <= -50 ? 2 : 0)),
                () -> p.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 600, 1))
        ));
        // 噩运(-50)才有的狠活
        if (luck <= -50) {
            pool.add(() -> voidHole(level, pos));             // 挖空脚下
            pool.add(() -> tnt(level, pos, 8));
            pool.add(() -> p.addEffect(new MobEffectInstance(MobEffects.WITHER, 200, 1)));
        }
        Runnable chosen = pool.get(r.nextInt(pool.size()));
        chosen.run();
        p.displayClientMessage(Component.literal("§c☠ 厄运降临……"), true);
    }

    /** 水牢：把玩家周围用玻璃围成 3x3 并灌水，困住几秒 */
    public static void waterCage(Level level, BlockPos pos) {
        cage(level, pos, Blocks.WATER, Blocks.GLASS);
    }

    private static void lavaCage(Level level, BlockPos pos) {
        cage(level, pos, Blocks.LAVA, Blocks.OBSIDIAN);
    }

    private static void cobwebCage(Level level, BlockPos pos) {
        cage(level, pos, Blocks.COBWEB, Blocks.IRON_BARS);
    }

    private static void cage(Level level, BlockPos pos, net.minecraft.world.level.block.Block inner,
                             net.minecraft.world.level.block.Block wall) {
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                if (Math.abs(dx) + Math.abs(dz) == 0) continue;
                level.setBlock(new BlockPos(x + dx, y, z + dz), wall.defaultBlockState(), 3);
            }
        for (int dy = 0; dy <= 2; dy++)
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos bp = new BlockPos(x + dx, y + dy, z + dz);
                    if (level.getBlockState(bp).canBeReplaced()) {
                        level.setBlock(bp, inner.defaultBlockState(), 3);
                    }
                }
        // 头顶封盖，底部留空让玩家能跑出来
        level.setBlock(new BlockPos(x, y + 3, z), wall.defaultBlockState(), 3);
    }

    private static void voidHole(Level level, BlockPos pos) {
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        for (int dy = 0; dy <= 6; dy++)
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos bp = new BlockPos(x + dx, y - dy, z + dz);
                    if (!level.getBlockState(bp).is(BlockTags.BEDS)
                            && level.getBlockState(bp).getDestroySpeed(level, bp) >= 0) {
                        level.setBlock(bp, Blocks.AIR.defaultBlockState(), 3);
                    }
                }
    }

    private static void tnt(Level level, BlockPos pos, float power) {
        net.minecraft.world.entity.item.PrimedTnt tnt =
                new net.minecraft.world.entity.item.PrimedTnt(level, pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, null);
        tnt.setFuse(40);
        level.addFreshEntity(tnt);
    }

    private static void lightning(Level level, BlockPos pos) {
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt != null) {
            bolt.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
            bolt.setVisualOnly(false);
            level.addFreshEntity(bolt);
        }
    }

    private static void spawnWave(ServerLevel level, BlockPos pos, int luck) {
        int n = luck <= -50 ? 4 : 2;
        for (int i = 0; i < n; i++) {
            Creeper c = EntityType.CREEPER.create(level);
            if (c != null) {
                c.moveTo(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, 0, 0);
                if (luck <= -50) makePowered(c); // 闪电苦力怕
                level.addFreshEntity(c);
            }
        }
    }

    /** 用反射拿 Creeper 私有的 DATA_IS_POWERED，避免版本字段名差异导致编译失败 */
    private static void makePowered(Creeper c) {
        try {
            java.lang.reflect.Field f = Creeper.class.getDeclaredField("DATA_IS_POWERED");
            f.setAccessible(true);
            @SuppressWarnings("unchecked")
            net.minecraft.network.syncher.EntityDataAccessor<Boolean> acc =
                    (net.minecraft.network.syncher.EntityDataAccessor<Boolean>) f.get(null);
            c.getEntityData().set(acc, true);
        } catch (Throwable ignored) {
            // 拿不到就当普通苦力怕，不影响其他功能
        }
    }

    private static void pop(ServerLevel level, BlockPos pos, ItemStack s) {
        if (s.isEmpty()) return;
        ItemEntity e = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5, s);
        e.setDefaultPickUpDelay();
        level.addFreshEntity(e);
    }
}
