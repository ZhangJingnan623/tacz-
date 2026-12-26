package com.lbt.luckyblocktacz.config;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;

/** 所有概率与开关；改完重启游戏生效（路径 config/luckyblocktacz-common.toml） */
public final class LBTConfig {

    public static ForgeConfigSpec.BooleanValue enableGun;
    /** 出枪概率（0~1）。不做保底，每次挖掘独立判定 */
    public static ForgeConfigSpec.DoubleValue gunChanceGreat;
    public static ForgeConfigSpec.DoubleValue gunChanceNeutral;
    public static ForgeConfigSpec.DoubleValue gunChanceBad;
    public static ForgeConfigSpec.DoubleValue gunChanceHorrible;
    /** 出枪时附赠几组弹药 */
    public static ForgeConfigSpec.IntValue ammoStacksGreat;
    public static ForgeConfigSpec.IntValue ammoStacksNeutral;
    public static ForgeConfigSpec.IntValue ammoStacksBad;
    public static ForgeConfigSpec.IntValue ammoStacksHorrible;

    public static ForgeConfigSpec.BooleanValue enablePunish;
    public static ForgeConfigSpec.BooleanValue enableRewardExtra;

    private LBTConfig() {}

    public static void init() {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.push("general");
        enableGun = b.define("enable_gun", true);
        b.comment("各运气等级的出枪概率（不做保底）");
        gunChanceGreat    = b.defineInRange("gun_chance_great", 0.60, 0, 1);
        gunChanceNeutral  = b.defineInRange("gun_chance_neutral", 0.30, 0, 1);
        gunChanceBad      = b.defineInRange("gun_chance_bad", 0.12, 0, 1);
        gunChanceHorrible = b.defineInRange("gun_chance_horrible", 0.04, 0, 1);
        ammoStacksGreat    = b.defineInRange("ammo_stacks_great", 3, 0, 16);
        ammoStacksNeutral  = b.defineInRange("ammo_stacks_neutral", 1, 0, 16);
        ammoStacksBad      = b.defineInRange("ammo_stacks_bad", 1, 0, 16);
        ammoStacksHorrible = b.defineInRange("ammo_stacks_horrible", 1, 0, 16);
        b.pop();
        b.push("events");
        enablePunish = b.define("enable_punishment", true);
        enableRewardExtra = b.define("enable_extra_reward", true);
        b.pop();
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, b.build(), "luckyblocktacz-common.toml");
    }

    public static double gunChance(int luck) {
        if (luck >= 50) return gunChanceGreat.get();
        if (luck > 0) return gunChanceNeutral.get();
        if (luck >= -3) return gunChanceBad.get();
        return gunChanceHorrible.get();
    }

    public static int ammoStacks(int luck) {
        if (luck >= 50) return ammoStacksGreat.get();
        if (luck > 0) return ammoStacksNeutral.get();
        if (luck >= -3) return ammoStacksBad.get();
        return ammoStacksHorrible.get();
    }
}
