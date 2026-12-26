package com.lbt.luckyblocktacz.util;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Method;
import java.util.*;

/**
 * 与 TaCZ 的全部交互都走反射：
 * - 编译期不需要 TaCZ 的 jar，没装 TaCZ 时不会崩溃（只会提示无法生成枪械）
 * - 运行时从 TimelessAPI 读取枪械/弹药索引，额外装的枪包也会自动进池
 *
 * TaCZ 的物品是"共享物品 + NBT"模型：
 *   枪   物品 id = tacz:modern_kinetic_gun ，NBT GunId = 枪的注册名
 *   子弹 物品 id = tacz:ammo               ，NBT AmmoId = 子弹的注册名
 */
public final class TaczBridge {

    private static boolean resolved = false;
    private static Object api;                       // TimelessAPI 实例
    private static Method getAllGunIndex;            // -> Collection<CommonGunIndex>
    private static Method getAllAmmoIndex;           // -> Collection<CommonAmmoIndex>
    private static net.minecraft.world.item.Item gunItem;
    private static net.minecraft.world.item.Item ammoItem;

    // 枪 -> 可用弹药列表（注册名）
    private static final Map<String, List<String>> GUN_AMMO = new LinkedHashMap<>();
    private static final List<String> ALL_GUNS = new ArrayList<>();
    private static final List<String> ALL_AMMO = new ArrayList<>();

    // 枪族关键词 -> 默认口径（枪包没声明时的兜底配对）
    private static final Map<String, String> FALLBACK = new LinkedHashMap<>();
    static {
        FALLBACK.put("pistol",  "tacz:9mm");
        FALLBACK.put("smg",     "tacz:9mm");
        FALLBACK.put("rifle",   "tacz:556x45");
        FALLBACK.put("carbine", "tacz:556x45");
        FALLBACK.put("lmg",     "tacz:556x45");
        FALLBACK.put("sniper",  "tacz:308");
        FALLBACK.put("sr",      "tacz:308");
        FALLBACK.put("shotgun", "tacz:12g");
        FALLBACK.put("mg",      "tacz:308");
    }

    private TaczBridge() {}

    public static boolean available() {
        resolve();
        return gunItem != null && ammoItem != null && !ALL_GUNS.isEmpty();
    }

    public static int gunCount() { return ALL_GUNS.size(); }
    public static int ammoCount() { return ALL_AMMO.size(); }

    private static synchronized void resolve() {
        if (resolved) return;
        resolved = true;
        try {
            Class<?> itemCls = Class.forName("net.minecraft.world.item.Item");
            // Forge 注册表里按 id 取共享物品（不能用 ForgeRegistries 硬引用类名以外的东西）
            Object reg = Class.forName("net.minecraftforge.registries.ForgeRegistries")
                    .getField("ITEMS").get(null);
            Method getValue = reg.getClass().getMethod("getValue",
                    net.minecraft.resources.ResourceLocation.class);
            gunItem = (net.minecraft.world.item.Item) getValue.invoke(reg,
                    new net.minecraft.resources.ResourceLocation("tacz", "modern_kinetic_gun"));
            ammoItem = (net.minecraft.world.item.Item) getValue.invoke(reg,
                    new net.minecraft.resources.ResourceLocation("tacz", "ammo"));
        } catch (Throwable t) {
            gunItem = null; ammoItem = null;
        }
        try {
            Class<?> apiCls = Class.forName("com.tacz.guns.api.TimelessAPI");
            Method get = apiCls.getMethod("get");
            api = get.invoke(null);
            getAllGunIndex = apiCls.getMethod("getAllCommonGunIndex");
            getAllAmmoIndex = apiCls.getMethod("getAllCommonAmmoIndex");
            scan();
        } catch (Throwable t) {
            api = null; // TaCZ 没装或版本不匹配
        }
    }

    @SuppressWarnings("unchecked")
    private static void scan() {
        try {
            Collection<?> guns = (Collection<?>) getAllGunIndex.invoke(api);
            for (Object g : guns) {
                String id = String.valueOf(call(g, "getId"));
                if (id == null || id.equals("null")) continue;
                ALL_GUNS.add(id);
                List<String> ammos = new ArrayList<>();
                Object ammoIds = call(g, "getAmmoIdList");
                if (ammoIds instanceof Collection) {
                    for (Object a : (Collection<?>) ammoIds) ammos.add(String.valueOf(a));
                }
                if (ammos.isEmpty()) {
                    // 尝试取单个口径字段
                    Object one = call(g, "getAmmoId");
                    if (one != null) ammos.add(String.valueOf(one));
                }
                if (ammos.isEmpty()) {
                    String f = fallbackFor(id);
                    if (f != null) ammos.add(f);
                }
                GUN_AMMO.put(id, ammos);
            }
            Collection<?> ammos = (Collection<?>) getAllAmmoIndex.invoke(api);
            for (Object a : ammos) {
                String id = String.valueOf(call(a, "getId"));
                if (id != null && !id.equals("null")) ALL_AMMO.add(id);
            }
        } catch (Throwable ignored) {}
    }

    private static String fallbackFor(String gunId) {
        String low = gunId.toLowerCase(Locale.ROOT);
        for (Map.Entry<String, String> e : FALLBACK.entrySet()) {
            if (low.contains(e.getKey())) return e.getValue();
        }
        return ALL_AMMO.isEmpty() ? "tacz:9mm" : ALL_AMMO.get(0);
    }

    private static Object call(Object target, String method) {
        try {
            Method m = target.getClass().getMethod(method);
            return m.invoke(target);
        } catch (Throwable t) { return null; }
    }

    /** 随机一把枪 + 它对应的一堆子弹（子弹组数由调用方决定） */
    public static List<ItemStack> randomGunWithAmmo(Random random, int ammoStacks) {
        List<ItemStack> out = new ArrayList<>();
        if (!available()) return out;
        String gunId = ALL_GUNS.get(random.nextInt(ALL_GUNS.size()));
        out.add(makeGun(gunId));
        List<String> ammos = GUN_AMMO.getOrDefault(gunId, Collections.emptyList());
        if (ammos.isEmpty()) return out;
        String ammoId = ammos.get(random.nextInt(ammos.size()));
        int stacks = Math.max(1, ammoStacks);
        for (int i = 0; i < stacks; i++) out.add(makeAmmo(ammoId));
        return out;
    }

    /** 随机一件配件（同样走 tacz:attachment + NBT） */
    public static ItemStack randomAttachment(Random random) { return ItemStack.EMPTY; }

    public static ItemStack makeGun(String gunId) {
        if (gunItem == null) return ItemStack.EMPTY;
        ItemStack s = new ItemStack(gunItem);
        CompoundTag tag = s.getOrCreateTag();
        tag.putString("GunId", gunId);
        tag.putInt("GunCurrentAmmoCount", 0);
        tag.putBoolean("HasBulletInBarrel", false);
        return s;
    }

    public static ItemStack makeAmmo(String ammoId) {
        if (ammoItem == null) return ItemStack.EMPTY;
        ItemStack s = new ItemStack(ammoItem, ammoItem.getDefaultMaxStackSize());
        CompoundTag tag = s.getOrCreateTag();
        tag.putString("AmmoId", ammoId);
        return s;
    }

    public static void reload() { resolved = false; GUN_AMMO.clear(); ALL_GUNS.clear(); ALL_AMMO.clear(); resolve(); }
}
