package com.lbt.luckyblocktacz.loot;

import com.lbt.luckyblocktacz.block.LuckyBlockTier;
import com.lbt.luckyblocktacz.config.LBTConfig;
import com.lbt.luckyblocktacz.util.TaczBridge;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;

/** 奖励 / 惩罚效果库。按运气值决定正负，其余随机。 */
public final class LootRegistry {

    /** 惩罚里摆放的方块多久还原（tick，20 tick = 1 秒） */
    private static final int CAGE_TICKS = 60;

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

        if (luck >= 50 && LBTConfig.enableRewardExtra.get() && r.nextDouble() < 0.5) {
            extraReward(level, pos, player, r);
        }
    }

    private static double chanceBad(int luck) {
        return luck <= -50 ? 0.75 : 0.45;
    }

    /** 出枪概率下限：配置里调更高有效，调更低会被这里兜住 */
    private static double gunChance(int luck) {
        if (!LBTConfig.enableGun.get()) return 0;
        double floor = switch (luck) {
            case 50 -> 0.90;
            case 0 -> 0.65;
            case -3 -> 0.35;
            default -> 0.15;
        };
        return Math.max(LBTConfig.gunChance(luck), floor);
    }

    /* ===================== 奖励 ===================== */

    private static void reward(ServerLevel level, BlockPos pos, ServerPlayer p, int luck, RandomSource r) {
        boolean gun = r.nextDouble() < gunChance(luck);
        if (gun) {
            // 最多一把枪。少给枪之后把"配套"做厚，暴力感靠弹药/配件/装备补回来。
            int stacks = switch (luck) {
                case 50 -> 4;   // 鸿运：4 组同口径子弹
                case 0 -> 3;    // 平常：3 组
                default -> 2;   // 霉运/噩运：2 组
            };
            stacks = Math.max(stacks, LBTConfig.ammoStacks(luck));
            int attachments = switch (luck) {
                case 50 -> 4;
                case 0 -> 3;
                default -> 1;
            };
            // 第二个参数传 1，且 TaczBridge 内部也强制最多一把，双保险
            List<ItemStack> drops = TaczBridge.randomLoadout(r, 1, stacks, attachments);
            if (drops.isEmpty() && !TaczBridge.available()) {
                p.displayClientMessage(
                        Component.literal("§c[幸运方块] 未检测到 TaCZ，无法生成枪械"), false);
            }
            for (ItemStack s : drops) give(level, pos, p, s);
            String packs = TaczBridge.lastPacks();
            p.displayClientMessage(
                    Component.literal("§6⚔ 军火空投！1 把满弹匣枪械 + " + stacks + " 组配套弹药"
                            + (packs.isEmpty() ? "" : "  §7[来自 " + packs + "]")), false);

            // 火力补给：单枪时概率提高，用爆炸物补火力
            if (r.nextDouble() < (luck >= 50 ? 0.5 : 0.35)) {
                give(level, pos, p, new ItemStack(Items.TNT, 2 + r.nextInt(4)));
                give(level, pos, p, new ItemStack(Items.GUNPOWDER, 8 + r.nextInt(16)));
            }
        } else {
            for (ItemStack s : oreOrSupplies(r)) give(level, pos, p, s);
            give(level, pos, p, new ItemStack(Items.EXPERIENCE_BOTTLE, 1 + r.nextInt(3)));
        }

        // 装备池：鸿运必给，其余有概率给
        if (luck >= 50 || r.nextDouble() < 0.35) {
            for (ItemStack s : equipment(r, luck)) give(level, pos, p, s);
        }
        if (luck >= 50) {
            give(level, pos, p, new ItemStack(Items.GOLDEN_APPLE, 1 + r.nextInt(2)));
            give(level, pos, p, new ItemStack(Items.DIAMOND, 2 + r.nextInt(3)));
        }
    }

    private static void extraReward(ServerLevel level, BlockPos pos, ServerPlayer p, RandomSource r) {
        switch (r.nextInt(5)) {
            case 0 -> { // 一整套附魔合金甲
                for (ItemStack a : List.of(new ItemStack(Items.NETHERITE_HELMET),
                        new ItemStack(Items.NETHERITE_CHESTPLATE),
                        new ItemStack(Items.NETHERITE_LEGGINGS),
                        new ItemStack(Items.NETHERITE_BOOTS))) {
                    EnchantmentHelper.enchantItem(r, a, 30, true);
                    give(level, pos, p, a);
                }
            }
            case 1 -> give(level, pos, p, new ItemStack(Items.NETHERITE_BLOCK, 1 + r.nextInt(2)));
            case 2 -> give(level, pos, p, new ItemStack(Items.END_CRYSTAL, 2 + r.nextInt(3)));
            case 3 -> visualLightning(level, pos);
            default -> {
                p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 600, 1));
                p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 600, 1));
                p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 600, 0));
                p.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 400, 1));
            }
        }
    }

    /** 装备池：护甲、近战、远程、消耗品、爆炸物 */
    private static List<ItemStack> equipment(RandomSource r, int luck) {
        boolean rich = luck >= 50;
        List<ItemStack> out = new ArrayList<>();

        ItemStack[] armor = rich
                ? new ItemStack[]{ new ItemStack(Items.NETHERITE_HELMET),
                                   new ItemStack(Items.NETHERITE_CHESTPLATE),
                                   new ItemStack(Items.NETHERITE_LEGGINGS),
                                   new ItemStack(Items.NETHERITE_BOOTS),
                                   new ItemStack(Items.ELYTRA) }
                : new ItemStack[]{ new ItemStack(Items.DIAMOND_HELMET),
                                   new ItemStack(Items.DIAMOND_CHESTPLATE),
                                   new ItemStack(Items.DIAMOND_LEGGINGS),
                                   new ItemStack(Items.DIAMOND_BOOTS),
                                   new ItemStack(Items.SHIELD) };
        int armorCount = rich ? 2 + r.nextInt(2) : 1;
        for (int i = 0; i < armorCount; i++) {
            ItemStack a = armor[r.nextInt(armor.length)].copy();
            EnchantmentHelper.enchantItem(r, a, rich ? 30 : 18, true);
            out.add(a);
        }

        ItemStack[] gear = {
                new ItemStack(Items.NETHERITE_SWORD),
                new ItemStack(Items.NETHERITE_AXE),
                new ItemStack(Items.TRIDENT),
                new ItemStack(Items.SHIELD),
                new ItemStack(Items.ENCHANTED_GOLDEN_APPLE),
                new ItemStack(Items.TOTEM_OF_UNDYING),
                new ItemStack(Items.ENDER_PEARL, 4 + r.nextInt(8)),
                new ItemStack(Items.FIREWORK_ROCKET, 8 + r.nextInt(16)),
                new ItemStack(Items.TNT_MINECART, 1 + r.nextInt(2)),
                new ItemStack(Items.NETHERITE_INGOT, 1 + r.nextInt(3)),
                new ItemStack(Items.DIAMOND_BLOCK, 1 + r.nextInt(2)),
        };
        // 装备池刻意不含弩/弓：一次掉落里只允许出现那一把 TaCZ 枪，不再冒出第二把"像枪的"远程武器
        int n = rich ? 2 + r.nextInt(2) : 1;
        for (int i = 0; i < n; i++) {
            ItemStack g = gear[r.nextInt(gear.length)].copy();
            if (g.is(Items.NETHERITE_SWORD) || g.is(Items.NETHERITE_AXE)
                    || g.is(Items.TRIDENT) || g.is(Items.SHIELD)) {
                EnchantmentHelper.enchantItem(r, g, rich ? 30 : 18, true);
            }
            out.add(g);
        }
        return out;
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
                () -> waterCage(level, pos),
                () -> lavaCage(level, pos),
                () -> cobwebCage(level, pos),
                () -> tnt(level, pos),
                () -> lightning(level, pos),
                () -> spawnWave(level, pos, luck),
                () -> p.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 80, 0)),
                () -> p.addEffect(new MobEffectInstance(MobEffects.POISON, luck <= -50 ? 100 : 60,
                        luck <= -50 ? 2 : 0)),
                () -> p.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 200, 1))
        ));
        if (luck <= -50) {
            pool.add(() -> voidHole(level, pos));
            pool.add(() -> tnt(level, pos));
            pool.add(() -> p.addEffect(new MobEffectInstance(MobEffects.WITHER, 80, 1)));
        }
        pool.get(r.nextInt(pool.size())).run();
        p.displayClientMessage(Component.literal("§c☠ 厄运降临……"), true);
    }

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
        List<CageCleaner.Restore> rec = new ArrayList<>();
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                place(level, new BlockPos(x + dx, y, z + dz), wall.defaultBlockState(), rec);
            }
        for (int dy = 0; dy <= 2; dy++)
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos bp = new BlockPos(x + dx, y + dy, z + dz);
                    if (level.getBlockState(bp).canBeReplaced()) {
                        place(level, bp, inner.defaultBlockState(), rec);
                    }
                }
        place(level, new BlockPos(x, y + 3, z), wall.defaultBlockState(), rec);
        CageCleaner.schedule(level, rec, CAGE_TICKS);
    }

    private static void voidHole(Level level, BlockPos pos) {
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        List<CageCleaner.Restore> rec = new ArrayList<>();
        for (int dy = 0; dy <= 5; dy++)
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos bp = new BlockPos(x + dx, y - dy, z + dz);
                    BlockState st = level.getBlockState(bp);
                    if (st.getDestroySpeed(level, bp) >= 0 && !st.isAir()) {
                        place(level, bp, Blocks.AIR.defaultBlockState(), rec);
                    }
                }
        CageCleaner.schedule(level, rec, 40);
    }

    /** 记录原状态再放置，同一位置只记录一次 */
    private static void place(Level level, BlockPos p, BlockState s, List<CageCleaner.Restore> rec) {
        for (CageCleaner.Restore r : rec) {
            if (r.pos.equals(p)) { level.setBlock(p, s, 3); return; }
        }
        rec.add(new CageCleaner.Restore(p, level.getBlockState(p)));
        level.setBlock(p, s, 3);
    }

    private static void tnt(Level level, BlockPos pos) {
        PrimedTnt e = new PrimedTnt(level, pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, null);
        e.setFuse(20);
        level.addFreshEntity(e);
    }

    private static void lightning(Level level, BlockPos pos) {
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt != null) {
            bolt.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
            bolt.setVisualOnly(false);
            level.addFreshEntity(bolt);
        }
    }

    private static void visualLightning(Level level, BlockPos pos) {
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt != null) {
            bolt.moveTo(pos.getX() + 0.5, pos.getY() + 2, pos.getZ() + 0.5);
            bolt.setVisualOnly(true);
            level.addFreshEntity(bolt);
        }
    }

    private static void spawnWave(ServerLevel level, BlockPos pos, int luck) {
        int n = luck <= -50 ? 4 : 2;
        for (int i = 0; i < n; i++) {
            Creeper c = EntityType.CREEPER.create(level);
            if (c != null) {
                c.moveTo(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, 0, 0);
                if (luck <= -50) powerCreeper(c);
                level.addFreshEntity(c);
            }
        }
    }

    /** DATA_IS_POWERED 是 private 字段，用反射拿，失败就当普通苦力怕 */
    private static void powerCreeper(Creeper c) {
        try {
            Field f = Creeper.class.getDeclaredField("DATA_IS_POWERED");
            f.setAccessible(true);
            Object accessor = f.get(null);
            Method set = c.getEntityData().getClass()
                    .getMethod("set", EntityDataAccessor.class, Object.class);
            set.invoke(c.getEntityData(), accessor, true);
        } catch (Throwable ignored) { }
    }

    /** 枪几百把时一次能掉 30+ 个物品：优先直接塞进背包，装不下的才掉地上，避免满地实体卡顿 */
    private static void give(ServerLevel level, BlockPos pos, ServerPlayer p, ItemStack s) {
        if (s.isEmpty()) return;
        ItemStack copy = s.copy();
        if (p != null && p.getInventory().add(copy)) return;
        if (!copy.isEmpty()) pop(level, pos, copy);
    }

    private static void pop(ServerLevel level, BlockPos pos, ItemStack s) {
        if (s.isEmpty()) return;
        ItemEntity e = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5, s);
        e.setDefaultPickUpDelay();
        level.addFreshEntity(e);
    }
}
