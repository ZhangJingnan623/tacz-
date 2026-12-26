package com.lbt.luckyblocktacz;

import com.lbt.luckyblocktacz.block.LuckyBlockTier;
import com.lbt.luckyblocktacz.config.LBTConfig;
import com.lbt.luckyblocktacz.event.BreakHandler;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod(LuckyBlockTaCZ.MOD_ID)
public class LuckyBlockTaCZ {

    public static final String MOD_ID = "luckyblocktacz";

    public LuckyBlockTaCZ() {
        LBTConfig.init();
        IEventBus mod = FMLJavaModLoadingContext.get().getModEventBus();
        LuckyBlockTier.BLOCKS.register(mod);
        LuckyBlockTier.ITEMS.register(mod);
        mod.addListener(this::buildTabs);
        MinecraftForge.EVENT_BUS.addListener(BreakHandler::onBreak);
    }

    private void buildTabs(BuildCreativeModeTabContentsEvent e) {
        if (e.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
            e.accept(LuckyBlockTier.ITEM_HORRIBLE.get());
            e.accept(LuckyBlockTier.ITEM_BAD.get());
            e.accept(LuckyBlockTier.ITEM_NEUTRAL.get());
            e.accept(LuckyBlockTier.ITEM_GREAT.get());
        }
    }

    public static ResourceLocation rl(String path) {
        return new ResourceLocation(MOD_ID, path);
    }
}
