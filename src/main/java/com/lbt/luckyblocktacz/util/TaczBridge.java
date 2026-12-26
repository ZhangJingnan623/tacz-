package com.lbt.luckyblocktacz.util;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;

/**
 * 与 TaCZ 的全部交互走反射，编译期不需要 TaCZ 的 jar。
 *
 * 已按 tacz-forge-1.20.1-1.2.0-hotfix2 的真实类结构核对：
 *   TimelessAPI.getAllCommonGunIndex()       -> Set<Map.Entry<ResourceLocation, CommonGunIndex>>
 *   TimelessAPI.getAllCommonAmmoIndex()      -> Set<Map.Entry<ResourceLocation, CommonAmmoIndex>>
 *   TimelessAPI.getAllCommonAttachmentIndex()-> Set<Map.Entry<ResourceLocation, CommonAttachmentIndex>>
 *   CommonGunIndex.getGunData()              -> GunData
 *   GunData.getAmmoId() / getAmmoAmount()
 *   CommonAmmoIndex.getStackSize()
 *   GunItemBuilder.create().setId().setAmmoCount().setAmmoInBarrel().build()
 *
 * TaCZ 是"共享物品 + NBT"模型：
 *   tacz:modern_kinetic_gun (GunId) / tacz:ammo (AmmoId)
 *   tacz:attachment (AttachmentId) / tacz:ammo_box (AmmoId, AmmoCount)
 */
public final class TaczBridge {

    private static boolean resolved = false;
    private static Item gunItem, ammoItem, attachmentItem, ammoBoxItem;
    private static Method apiAllGuns, apiAllAmmos, apiAllAttachments;

    private static final List<String> GUNS = new ArrayList<>();
    private static final List<String> AMMOS = new ArrayList<>();
    private static final List<String> ATTACHMENTS = new ArrayList<>();
    /** 枪包命名空间 -> 该包内的枪 ID 列表（用于"每个枪包等概率"抽取） */
    private static final Map<String, List<String>> GUNS_BY_PACK = new LinkedHashMap<>();
    /** 枪 ID -> 口径 ID */
    private static final Map<String, String> GUN_AMMO = new HashMap<>();
    /** 枪 ID -> 弹匣容量 */
    private static final Map<String, Integer> GUN_MAG = new HashMap<>();
    /** 口径 ID -> 每组堆叠数 */
    private static final Map<String, Integer> AMMO_STACK = new HashMap<>();

    private TaczBridge() {}

    private static void log(String s) { System.out.println("[幸运方块] " + s); }

    public static boolean available() {
        resolve();
        return gunItem != null && !GUNS.isEmpty();
    }

    public static int gunCount() { resolve(); return GUNS.size(); }
    public static int ammoCount() { resolve(); return AMMOS.size(); }
    public static int attachmentCount() { resolve(); return ATTACHMENTS.size(); }

    /* ========================= 初始化 ========================= */

    private static synchronized void resolve() {
        if (resolved) return;
        resolved = true;

        gunItem = item("modern_kinetic_gun");
        ammoItem = item("ammo");
        attachmentItem = item("attachment");
        ammoBoxItem = item("ammo_box");

        try {
            Class<?> api = Class.forName("com.tacz.guns.api.TimelessAPI");
            apiAllGuns = api.getMethod("getAllCommonGunIndex");
            apiAllAmmos = api.getMethod("getAllCommonAmmoIndex");
            try { apiAllAttachments = api.getMethod("getAllCommonAttachmentIndex"); }
            catch (Throwable ignored) { apiAllAttachments = null; }
            scanAmmos();
            scanAttachments();
            scanGuns();
        } catch (Throwable t) {
            log("TaCZ API 不可用: " + t);
        }
        log("扫描完成 -> 枪=" + GUNS.size() + " 枪包=" + GUNS_BY_PACK.size()
                + " 弹药=" + AMMOS.size() + " 配件=" + ATTACHMENTS.size()
                + " 物品=" + (gunItem != null) + "/" + (ammoItem != null)
                + "/" + (attachmentItem != null) + "/" + (ammoBoxItem != null));
        for (Map.Entry<String, List<String>> e : GUNS_BY_PACK.entrySet()) {
            log("  枪包 " + e.getKey() + " -> " + e.getValue().size() + " 把枪");
        }
    }

    private static Item item(String path) {
        ResourceLocation rl = new ResourceLocation("tacz", path);
        // 路径 1：原版注册表（Forge 模组的物品同样注册在这里）
        try {
            Object reg = Class.forName("net.minecraft.core.BuiltInRegistries").getField("ITEM").get(null);
            Method m = net.minecraft.core.Registry.class.getMethod("getOptional", ResourceLocation.class);
            m.setAccessible(true);
            Object opt = m.invoke(reg, rl);
            if (opt instanceof Optional<?> o && o.isPresent()) return (Item) o.get();
        } catch (Throwable ignored) { }
        // 路径 2：Registry.get(ResourceLocation)
        try {
            Object reg = Class.forName("net.minecraft.core.BuiltInRegistries").getField("ITEM").get(null);
            Method m = net.minecraft.core.Registry.class.getMethod("get", ResourceLocation.class);
            m.setAccessible(true);
            Object v = m.invoke(reg, rl);
            if (v instanceof Item i && v != net.minecraft.world.item.Items.AIR) return i;
        } catch (Throwable ignored) { }
        // 路径 3：ForgeRegistries.ITEMS.getValue
        try {
            Object reg = Class.forName("net.minecraftforge.registries.ForgeRegistries").getField("ITEMS").get(null);
            Method m = find(reg, "getValue", 1);
            if (m != null) {
                Object v = m.invoke(reg, rl);
                if (v instanceof Item i) return i;
            }
        } catch (Throwable ignored) { }
        log("取物品 " + path + " 失败（三条路径都没拿到）");
        return null;
    }

    private static void scanAmmos() {
        try {
            for (Object e : entries(apiAllAmmos.invoke(null))) {
                String id = key(e);
                if (!valid(id)) continue;
                AMMOS.add(id);
                Integer size = intCall(value(e), "getStackSize");
                AMMO_STACK.put(id, size == null ? 60 : Math.max(1, size));
            }
        } catch (Throwable t) { log("扫描弹药索引失败: " + t); }
    }

    private static void scanAttachments() {
        if (apiAllAttachments == null) return;
        try {
            for (Object e : entries(apiAllAttachments.invoke(null))) {
                String id = key(e);
                if (valid(id)) ATTACHMENTS.add(id);
            }
        } catch (Throwable t) { log("扫描配件索引失败: " + t); }
    }

    private static void scanGuns() {
        try {
            for (Object e : entries(apiAllGuns.invoke(null))) {
                String id = key(e);
                Object index = value(e);
                if (!valid(id)) continue;
                GUNS.add(id);
                GUNS_BY_PACK.computeIfAbsent(packOf(id), k -> new ArrayList<>()).add(id);

                Object data = call(index, "getGunData");
                Object ammo = (data != null) ? call(data, "getAmmoId") : null;
                String ammoId = ammo == null ? null : String.valueOf(ammo);
                if (!valid(ammoId)) ammoId = fallbackAmmo(id);
                GUN_AMMO.put(id, ammoId);

                Integer mag = (data != null) ? intCall(data, "getAmmoAmount") : null;
                GUN_MAG.put(id, mag == null ? 30 : Math.max(1, mag));
            }
        } catch (Throwable t) { log("扫描枪械索引失败: " + t); }
    }

    private static List<Object> entries(Object raw) {
        List<Object> out = new ArrayList<>();
        if (raw instanceof Map<?, ?> m) { out.addAll(m.entrySet()); return out; }
        if (raw instanceof Iterable<?> it) { for (Object o : it) out.add(o); return out; }
        if (raw instanceof Object[] arr) out.addAll(Arrays.asList(arr));
        return out;
    }

    private static String key(Object e) {
        return (e instanceof Map.Entry<?, ?> me) ? String.valueOf(me.getKey()) : null;
    }

    private static Object value(Object e) {
        return (e instanceof Map.Entry<?, ?> me) ? me.getValue() : e;
    }

    private static boolean valid(String s) {
        return s != null && !s.isEmpty() && !s.equals("null");
    }

    private static String fallbackAmmo(String gunId) {
        if (!AMMOS.isEmpty()) return AMMOS.get(0);
        return "tacz:9mm";
    }

    private static Object call(Object target, String name) {
        if (target == null) return null;
        try {
            Method m = target.getClass().getMethod(name);
            m.setAccessible(true);
            return m.invoke(target);
        } catch (Throwable t) { return null; }
    }

    private static Integer intCall(Object target, String name) {
        Object o = call(target, name);
        return (o instanceof Number n) ? n.intValue() : null;
    }

    private static Method find(Object target, String name, int argc) {
        for (Method m : target.getClass().getMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == argc) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    /* ========================= 构造器 ========================= */

    /** 用 TaCZ 官方 GunItemBuilder 造一把满弹匣、已上膛的枪；失败回退手写 NBT */
    public static ItemStack makeGun(String gunId) {
        if (gunItem == null || !valid(gunId)) return ItemStack.EMPTY;
        try {
            Class<?> cb = Class.forName("com.tacz.guns.api.item.builder.GunItemBuilder");
            Object b = cb.getMethod("create").invoke(null);
            Method setId = find(b, "setId", 1);
            Method setAmmo = find(b, "setAmmoCount", 1);
            Method setBarrel = find(b, "setAmmoInBarrel", 1);
            Method setCount = find(b, "setCount", 1);
            Method build = find(b, "build", 0);
            if (setId != null && build != null) {
                setId.invoke(b, ResourceLocation.tryParse(gunId));
                if (setAmmo != null) setAmmo.invoke(b, GUN_MAG.getOrDefault(gunId, 30));
                if (setBarrel != null) setBarrel.invoke(b, true);
                if (setCount != null) setCount.invoke(b, 1);
                Object stack = build.invoke(b);
                if (stack instanceof ItemStack s && !s.isEmpty()) return s;
            }
        } catch (Throwable ignored) { }

        ItemStack s = new ItemStack(gunItem);
        CompoundTag t = s.getOrCreateTag();
        t.putString("GunId", gunId);
        t.putInt("GunCurrentAmmoCount", GUN_MAG.getOrDefault(gunId, 30));
        t.putBoolean("HasBulletInBarrel", true);
        return s;
    }

    public static ItemStack makeAmmo(String ammoId, int count) {
        if (ammoItem == null || !valid(ammoId)) return ItemStack.EMPTY;
        ItemStack s = new ItemStack(ammoItem);
        s.getOrCreateTag().putString("AmmoId", ammoId);
        s.setCount(Math.max(1, count));
        return s;
    }

    public static ItemStack makeAmmoBox(String ammoId, int count) {
        if (ammoBoxItem == null || !valid(ammoId)) return ItemStack.EMPTY;
        ItemStack s = new ItemStack(ammoBoxItem);
        CompoundTag t = s.getOrCreateTag();
        t.putString("AmmoId", ammoId);
        t.putInt("AmmoCount", Math.max(1, count));
        t.putInt("Level", 1);
        return s;
    }

    public static ItemStack makeAttachment(String id) {
        if (attachmentItem == null || !valid(id)) return ItemStack.EMPTY;
        ItemStack s = new ItemStack(attachmentItem);
        s.getOrCreateTag().putString("AttachmentId", id);
        return s;
    }

    /* ========================= 掉落组合 ========================= */

    public static String ammoOf(String gunId) {
        String a = GUN_AMMO.get(gunId);
        return valid(a) ? a : fallbackAmmo(gunId);
    }

    public static int stackOf(String ammoId) {
        return AMMO_STACK.getOrDefault(ammoId, 60);
    }

    /** 从 "namespace:path" 里取出命名空间（即枪包名） */
    private static String packOf(String id) {
        int c = id.indexOf(':');
        return c > 0 ? id.substring(0, c) : "minecraft";
    }

    public static List<String> packNames() {
        resolve();
        return new ArrayList<>(GUNS_BY_PACK.keySet());
    }

    public static int packCount() { resolve(); return GUNS_BY_PACK.size(); }

    /**
     * 每个枪包等概率：先随机一个枪包，再在该包内随机一把枪。
     * 这样 NPGP 那种几十把枪的大包不会把小包刷没，
     * 放进 .minecraft/tacz 里的每个 zip 都有同样的出场机会。
     */
    public static String randomGun(RandomSource r) {
        if (GUNS.isEmpty()) return null;
        List<String> packs = new ArrayList<>(GUNS_BY_PACK.keySet());
        if (packs.isEmpty()) return GUNS.get(r.nextInt(GUNS.size()));
        String pack = packs.get(r.nextInt(packs.size()));
        List<String> list = GUNS_BY_PACK.getOrDefault(pack, Collections.emptyList());
        // 极端情况下（选中的包为空）回退到全局均匀
        return list.isEmpty() ? GUNS.get(r.nextInt(GUNS.size())) : list.get(r.nextInt(list.size()));
    }

    public static String randomAttachment(RandomSource r) {
        return ATTACHMENTS.isEmpty() ? null : ATTACHMENTS.get(r.nextInt(ATTACHMENTS.size()));
    }

    /** 抽中的枪包名，供聊天栏提示用 */
    public static String lastPacks() {
        return LAST_PACKS.isEmpty() ? "" : String.join(" / ", LAST_PACKS);
    }

    private static final List<String> LAST_PACKS = new ArrayList<>();

    /**
     * 单枪套装：【最多一把枪】。
     * gunCount 参数无论传多少都强制按 1 处理，从源头杜绝一次掉多把枪。
     * 抽取仍是"每个枪包等概率"（randomGun 内部先选包再选枪），
     * 所以几百把枪、十几个包时，每个包都有同样的出场机会。
     * 命中后给：1 把满弹匣已上膛的枪 + 同口径子弹若干组 + 弹药盒 + 若干配件。
     */
    public static List<ItemStack> randomLoadout(RandomSource r, int gunCount, int ammoStacks, int attachmentCount) {
        List<ItemStack> out = new ArrayList<>();
        LAST_PACKS.clear();
        if (!available()) return out;

        String gun = randomGun(r);
        if (gun == null) return out;
        addPack(packOf(gun));

        out.add(makeGun(gun));
        String ammo = ammoOf(gun);
        int stack = stackOf(ammo);
        for (int k = 0; k < Math.max(1, ammoStacks); k++) out.add(makeAmmo(ammo, stack));
        out.add(makeAmmoBox(ammo, stack * 6));
        for (int k = 0; k < attachmentCount; k++) {
            String att = randomAttachment(r);
            if (att != null) out.add(makeAttachment(att));
        }
        return out;
    }

    private static void addPack(String p) {
        if (p != null && !LAST_PACKS.contains(p)) LAST_PACKS.add(p);
    }

    /** 兼容旧调用 */
    public static List<ItemStack> randomGunWithAmmo(RandomSource r, int ammoStacks) {
        return randomLoadout(r, 1, ammoStacks, 0);
    }

    public static void reload() {
        resolved = false;
        GUNS.clear(); AMMOS.clear(); ATTACHMENTS.clear();
        GUNS_BY_PACK.clear();
        GUN_AMMO.clear(); GUN_MAG.clear(); AMMO_STACK.clear();
        resolve();
    }
}
