package com.lbt.luckyblocktacz.block;

import com.lbt.luckyblocktacz.LuckyBlockTaCZ;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.Map;
import java.util.HashMap;
import java.util.function.Supplier;

/**
 * 四个运气等级方块。
 * tier 数值即用户指定的运气值：-50 / -3 / 0 / +50
 */
public final class LuckyBlockTier {

    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, LuckyBlockTaCZ.MOD_ID);
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, LuckyBlockTaCZ.MOD_ID);

    // 先声明 Map，避免下面 ITEM_* 非法前向引用
    static final Map<TierEntry, RegistryObject<Item>> ITEM_REG = new HashMap<>();

    // ---- 四个等级 ----
    public static final TierEntry HORRIBLE = new TierEntry("horrible", -50, 0x8B0000, 4);   // 噩运
    public static final TierEntry BAD      = new TierEntry("bad",       -3, 0x4A5568, 3);   // 倒霉
    public static final TierEntry NEUTRAL  = new TierEntry("neutral",    0, 0xC8A82A, 2);   // 平常
    public static final TierEntry GREAT    = new TierEntry("great",     50, 0x00C853, 1);   // 鸿运

    public static final RegistryObject<Block> BLOCK_HORRIBLE = register(HORRIBLE);
    public static final RegistryObject<Block> BLOCK_BAD      = register(BAD);
    public static final RegistryObject<Block> BLOCK_NEUTRAL  = register(NEUTRAL);
    public static final RegistryObject<Block> BLOCK_GREAT    = register(GREAT);

    public static final RegistryObject<Item> ITEM_HORRIBLE = ITEM_REG.get(HORRIBLE);
    public static final RegistryObject<Item> ITEM_BAD      = ITEM_REG.get(BAD);
    public static final RegistryObject<Item> ITEM_NEUTRAL  = ITEM_REG.get(NEUTRAL);
    public static final RegistryObject<Item> ITEM_GREAT    = ITEM_REG.get(GREAT);

    private LuckyBlockTier() {}

    private static RegistryObject<Block> register(TierEntry tier) {
        Supplier<Block> sup = () -> new LuckyBlock(tier);
        RegistryObject<Block> block = BLOCKS.register(tier.id, sup);
        ITEM_REG.put(tier, ITEMS.register(tier.id,
                () -> new BlockItem(block.get(), new Item.Properties())));
        return block;
    }

    /** 按方块实例反查等级；非本 mod 方块返回 null */
    public static TierEntry of(Block block) {
        if (block instanceof LuckyBlock lb) return lb.tier;
        return null;
    }

    public static final class TierEntry {
        public final String id;
        public final int luck;
        public final int color;
        /** 排序权重，用于 JEI/合成展示 */
        public final int order;

        TierEntry(String id, int luck, int color, int order) {
            this.id = id; this.luck = luck; this.color = color; this.order = order;
        }

        public String langKey() { return "block." + LuckyBlockTaCZ.MOD_ID + "." + id; }
    }

    /**
     * 共用属性：瞬挖手感。
     * 硬度 0.05F -> 空手约 0.075 秒（约 2 tick）破坏，任何工具都一点就碎；
     * 去掉 requiresCorrectToolForDrops，不再强制镐子（方块本来就不掉自身，掉落由 BreakEvent 控制）；
     * 保留发光与抗爆，视觉和防爆不变。
     */
    static BlockBehaviour.Properties props() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.COLOR_GRAY)
                .strength(0.05F, 6.0F)
                .sound(SoundType.METAL)
                .lightLevel(s -> 7);
    }
}
