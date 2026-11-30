package vn.kwokku.shop;

import net.md_5.bungee.api.ChatColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ShopManager {

    private final KwokkuShop plugin;
    private final NamespacedKey itemKey;
    private final NamespacedKey actionKey;
    private final NamespacedKey categoryKey;
    private final NamespacedKey lockedKey;

    private final Map<String, ShopCategory> categories = new LinkedHashMap<>();
    private final Map<String, ShopItem> allItems = new LinkedHashMap<>();
    private final Map<Material, ShopItem> materialIndex = new HashMap<>();
    private final Map<String, Double> activeFlashSales = new LinkedHashMap<>();
    private long flashSaleEndTime = 0L;

    private FileConfiguration langConfig;
    private String currentLang = "vi";

    private static final Pattern HEX_PATTERN = Pattern.compile("&#([A-Fa-f0-9]{6})");
    private static final int[] CONTENT_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    public ShopManager(KwokkuShop plugin) {
        this.plugin = plugin;
        this.itemKey = new NamespacedKey(plugin, "shop_item_id");
        this.actionKey = new NamespacedKey(plugin, "shop_action");
        this.categoryKey = new NamespacedKey(plugin, "shop_category");
        this.lockedKey = new NamespacedKey(plugin, "shop_locked_version");
    }

    public void loadAll() {
        categories.clear();
        allItems.clear();
        materialIndex.clear();
        FileConfiguration cfg = plugin.getConfig();
        this.currentLang = cfg.getString("language", "vi").toLowerCase(Locale.ROOT);
        loadLanguageFile(currentLang);

        ConfigurationSection catSec = cfg.getConfigurationSection("categories");
        if (catSec != null) {
            for (String catId : catSec.getKeys(false)) {
                ConfigurationSection c = catSec.getConfigurationSection(catId);
                if (c == null) continue;
                Material icon = Material.matchMaterial(c.getString("icon", "CHEST"));
                if (icon == null) icon = Material.CHEST;
                int slot = c.getInt("slot", 10);
                if (slot == 31) slot = 32;
                String nameVi = c.getString("name-vi", catId);
                String nameEn = c.getString("name-en", catId);
                ShopCategory category = new ShopCategory(catId, icon, slot, nameVi, nameEn);

                ConfigurationSection itemsSec = c.getConfigurationSection("items");
                if (itemsSec != null) {
                    for (String itemId : itemsSec.getKeys(false)) {
                        ConfigurationSection is = itemsSec.getConfigurationSection(itemId);
                        if (is == null) continue;
                        String matName = is.getString("material", "STONE").toUpperCase(Locale.ROOT);
                        Material mat = Material.matchMaterial(matName);
                        double buy = is.getDouble("buy", -1);
                        double sell = is.getDouble("sell", -1);
                        String nVi = is.getString("name-vi", formatMaterialName(matName));
                        String nEn = is.getString("name-en", formatMaterialName(matName));
                        int minProto = is.getInt("min-protocol", 763); // Mặc định 1.20+ (763)
                        String minVerLabel = is.getString("min-version", getVersionLabelFromProtocol(minProto));

                        ShopItem item = new ShopItem(itemId, catId, matName, mat, buy, sell, nVi, nEn, minProto, minVerLabel);
                        category.items.add(item);
                        allItems.put(itemId, item);
                        if (mat != null && sell > 0) {
                            materialIndex.putIfAbsent(mat, item);
                        }
                    }
                }
                categories.put(catId, category);
            }
        }
        rotateFlashSales();
    }

    public void loadLanguageFile(String lang) {
        String code = lang.equalsIgnoreCase("en") ? "en" : "vi";
        this.currentLang = code;
        File langDir = new File(plugin.getDataFolder(), "lang");
        if (!langDir.exists()) langDir.mkdirs();

        for (String l : new String[]{"vi", "en"}) {
            File f = new File(langDir, "messages_" + l + ".yml");
            if (!f.exists()) {
                plugin.saveResource("lang/messages_" + l + ".yml", false);
            }
        }

        File activeFile = new File(langDir, "messages_" + code + ".yml");
        langConfig = YamlConfiguration.loadConfiguration(activeFile);
        try (InputStream defStream = plugin.getResource("lang/messages_" + code + ".yml")) {
            if (defStream != null) {
                langConfig.setDefaults(YamlConfiguration.loadConfiguration(new InputStreamReader(defStream, StandardCharsets.UTF_8)));
            }
        } catch (IOException ignored) {}
    }

    public String msg(String path) {
        String raw = langConfig != null ? langConfig.getString(path, path) : path;
        return color(raw);
    }

    public String color(String text) {
        if (text == null) return "";
        Matcher matcher = HEX_PATTERN.matcher(text);
        StringBuffer buffer = new StringBuffer();
        while (matcher.find()) {
            matcher.appendReplacement(buffer, ChatColor.of("#" + matcher.group(1)).toString());
        }
        matcher.appendTail(buffer);
        return ChatColor.translateAlternateColorCodes('&', buffer.toString());
    }

    public int getPlayerProtocol(Player player) {
        try {
            if (Bukkit.getPluginManager().isPluginEnabled("ViaVersion")) {
                Class<?> viaClass = Class.forName("com.viaversion.viaversion.api.Via");
                Object api = viaClass.getMethod("getAPI").invoke(null);
                Method getPlayerVersion = api.getClass().getMethod("getPlayerVersion", UUID.class);
                Object result = getPlayerVersion.invoke(api, player.getUniqueId());
                if (result instanceof Integer) {
                    return (Integer) result;
                }
            }
        } catch (Throwable ignored) {}
        return getServerProtocol();
    }

    public int getServerProtocol() {
        String ver = Bukkit.getMinecraftVersion();
        if (ver.startsWith("26.")) return 800;
        if (ver.equals("1.21.11") || ver.equals("1.21.10")) return 775;
        if (ver.equals("1.21.9") || ver.equals("1.21.8")) return 773;
        if (ver.equals("1.21.7") || ver.equals("1.21.6")) return 771;
        if (ver.equals("1.21.5")) return 770;
        if (ver.equals("1.21.4")) return 769;
        if (ver.equals("1.21.2") || ver.equals("1.21.3")) return 768;
        if (ver.startsWith("1.21")) return 767;
        if (ver.equals("1.20.5") || ver.equals("1.20.6")) return 766;
        if (ver.equals("1.20.3") || ver.equals("1.20.4")) return 765;
        return 763;
    }

    public static String getVersionLabelFromProtocol(int proto) {
        if (proto >= 800) return "26.1+";
        if (proto >= 773) return "1.21.8+";
        if (proto >= 771) return "1.21.6+";
        if (proto >= 770) return "1.21.5+";
        if (proto >= 769) return "1.21.4+";
        if (proto >= 768) return "1.21.2+";
        if (proto >= 767) return "1.21+";
        if (proto >= 766) return "1.20.5+";
        return "1.20+";
    }

    public boolean isItemSupportedForPlayer(Player player, ShopItem item) {
        if (item.material == null) return false;
        return getPlayerProtocol(player) >= item.minProtocol;
    }

    public ItemStack buildShopDisplayItem(Player player, ShopItem item) {
        boolean supported = isItemSupportedForPlayer(player, item);
        String displayName = currentLang.equals("en") ? item.nameEn : item.nameVi;

        if (!supported) {
            ItemStack barrier = new ItemStack(Material.BARRIER);
            ItemMeta meta = barrier.getItemMeta();
            if (meta != null) {
                meta.setDisplayName(color("&c&l✖ " + displayName));
                List<String> lore = new ArrayList<>();
                lore.add(color("&8▪ &7ID: &f" + item.materialName));
                lore.add("");
                if (currentLang.equals("en")) {
                    lore.add(color("&c⚠ This item requires a higher Minecraft version!"));
                    lore.add(color("&7Required version: &e" + item.minVersionLabel));
                } else {
                    lore.add(color("&c⚠ Món đồ này ở phiên bản Minecraft quá cao!"));
                    lore.add(color("&7Phiên bản yêu cầu: &e" + item.minVersionLabel));
                }
                meta.setLore(lore);
                meta.getPersistentDataContainer().set(itemKey, PersistentDataType.STRING, item.id);
                meta.getPersistentDataContainer().set(lockedKey, PersistentDataType.BYTE, (byte) 1);
                barrier.setItemMeta(meta);
            }
            return barrier;
        }

        ItemStack stack = new ItemStack(item.material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            double buyPrice = getEffectiveBuyPrice(item);
            double sellPrice = getEffectiveSellPrice(item);
            Double discount = activeFlashSales.get(item.id);

            String prefix = discount != null ? "&e⚡ " : "&f";
            meta.setDisplayName(color(prefix + displayName));

            List<String> lore = new ArrayList<>();
            if (discount != null && item.buyPrice > 0) {
                double baseBuy = item.buyPrice * plugin.getConfig().getDouble("price-multiplier.buy", 1.0);
                lore.add(color(msg("item-lore.flash-sale-tag").replace("%percent%", String.valueOf(Math.round(discount * 100)))));
                lore.add(color(msg("item-lore.buy-discount")
                        .replace("%old_price%", formatMoney(baseBuy))
                        .replace("%price%", formatMoney(buyPrice))));
            } else if (buyPrice > 0) {
                lore.add(color(msg("item-lore.buy").replace("%price%", formatMoney(buyPrice))));
            } else {
                lore.add(color(msg("item-lore.cannot-buy")));
            }

            if (sellPrice > 0) {
                lore.add(color(msg("item-lore.sell").replace("%price%", formatMoney(sellPrice))));
            } else {
                lore.add(color(msg("item-lore.cannot-sell")));
            }

            lore.add("");
            lore.add(color(msg("item-lore.click-guide")));
            meta.setLore(lore);

            if (discount != null) {
                meta.addEnchant(Enchantment.UNBREAKING, 1, true);
                meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            }

            meta.getPersistentDataContainer().set(itemKey, PersistentDataType.STRING, item.id);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    public void openMainMenu(Player player) {
        Inventory inv = Bukkit.createInventory(new ShopHolder("MAIN", null, 0), 45, msg("gui.main-title"));
        fillBorder(inv, 45);

        for (ShopCategory cat : categories.values()) {
            ItemStack icon = new ItemStack(cat.icon);
            ItemMeta meta = icon.getItemMeta();
            if (meta != null) {
                String name = currentLang.equals("en") ? cat.nameEn : cat.nameVi;
                meta.setDisplayName(color(name));
                List<String> lore = new ArrayList<>();
                lore.add(color(msg("gui.category-items-count").replace("%count%", String.valueOf(cat.items.size()))));
                lore.add(color(msg("gui.click-to-open")));
                meta.setLore(lore);
                meta.getPersistentDataContainer().set(categoryKey, PersistentDataType.STRING, cat.id);
                icon.setItemMeta(meta);
            }
            if (cat.slot >= 0 && cat.slot < 45 && cat.slot != 31) {
                inv.setItem(cat.slot, icon);
            }
        }

        ItemStack clock = new ItemStack(Material.CLOCK);
        ItemMeta cMeta = clock.getItemMeta();
        if (cMeta != null) {
            cMeta.setDisplayName(msg("gui.flash-sale-button"));
            List<String> lore = new ArrayList<>();
            lore.add(color(msg("gui.flash-sale-timer").replace("%time%", getRemainingFlashSaleTime())));
            lore.add("");
            for (Map.Entry<String, Double> entry : activeFlashSales.entrySet()) {
                ShopItem si = allItems.get(entry.getKey());
                if (si == null) continue;
                String iName = currentLang.equals("en") ? si.nameEn : si.nameVi;
                int pct = (int) Math.round(entry.getValue() * 100);
                lore.add(color("&e⚡ &f" + iName + " &a(-" + pct + "%)"));
            }
            lore.add("");
            lore.add(msg("gui.click-to-open"));
            cMeta.setLore(lore);
            cMeta.addEnchant(Enchantment.UNBREAKING, 1, true);
            cMeta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            cMeta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, "OPEN_FLASHSALE");
            clock.setItemMeta(cMeta);
        }
        inv.setItem(31, clock);

        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta sMeta = (SkullMeta) head.getItemMeta();
        if (sMeta != null) {
            sMeta.setOwningPlayer(player);
            double bal = plugin.getEconomy() != null ? plugin.getEconomy().getBalance(player) : 0;
            sMeta.setDisplayName(color(msg("gui.wallet-title").replace("%player%", player.getName())));
            sMeta.setLore(Collections.singletonList(color(msg("gui.wallet-balance").replace("%balance%", formatMoney(bal)))));
            head.setItemMeta(sMeta);
        }
        inv.setItem(40, head);

        player.openInventory(inv);
    }

    public void openCategoryMenu(Player player, String catId, int page) {
        ShopCategory cat = categories.get(catId);
        if (cat == null) return;
        int totalPages = Math.max(1, (int) Math.ceil((double) cat.items.size() / CONTENT_SLOTS.length));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        String catName = ChatColor.stripColor(color(currentLang.equals("en") ? cat.nameEn : cat.nameVi));
        String title = msg("gui.category-title")
                .replace("%category%", catName)
                .replace("%page%", String.valueOf(safePage + 1))
                .replace("%total%", String.valueOf(totalPages));

        Inventory inv = Bukkit.createInventory(new ShopHolder("CATEGORY", catId, safePage), 54, title);
        fillBorder(inv, 54);

        int start = safePage * CONTENT_SLOTS.length;
        for (int i = 0; i < CONTENT_SLOTS.length; i++) {
            int idx = start + i;
            if (idx >= cat.items.size()) break;
            inv.setItem(CONTENT_SLOTS[i], buildShopDisplayItem(player, cat.items.get(idx)));
        }

        if (safePage > 0) inv.setItem(45, createNavButton(Material.ARROW, msg("gui.prev-page"), "PREV_PAGE"));
        inv.setItem(49, createNavButton(Material.BARRIER, msg("gui.back-main"), "BACK_MAIN"));
        if (safePage + 1 < totalPages) inv.setItem(53, createNavButton(Material.ARROW, msg("gui.next-page"), "NEXT_PAGE"));
        player.openInventory(inv);
    }

    public void openFlashSaleMenu(Player player) {
        Inventory inv = Bukkit.createInventory(new ShopHolder("FLASHSALE", null, 0), 36, msg("gui.flash-sale-title"));
        fillBorder(inv, 36);
        int[] slots = {11, 12, 13, 14, 15};
        int idx = 0;
        for (String itemId : activeFlashSales.keySet()) {
            if (idx >= slots.length) break;
            ShopItem item = allItems.get(itemId);
            if (item != null) inv.setItem(slots[idx++], buildShopDisplayItem(player, item));
        }
        inv.setItem(31, createNavButton(Material.BARRIER, msg("gui.back-main"), "BACK_MAIN"));
        player.openInventory(inv);
    }

    public void openSearchMenu(Player player, String keyword, int page) {
        String kw = keyword.toLowerCase(Locale.ROOT);
        List<ShopItem> matches = new ArrayList<>();
        for (ShopItem item : allItems.values()) {
            if (item.nameVi.toLowerCase(Locale.ROOT).contains(kw)
                    || item.nameEn.toLowerCase(Locale.ROOT).contains(kw)
                    || item.materialName.toLowerCase(Locale.ROOT).contains(kw)) {
                matches.add(item);
            }
        }
        int totalPages = Math.max(1, (int) Math.ceil((double) matches.size() / CONTENT_SLOTS.length));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));
        Inventory inv = Bukkit.createInventory(new ShopHolder("SEARCH:" + keyword, null, safePage), 54,
                msg("gui.search-title").replace("%keyword%", keyword));
        fillBorder(inv, 54);

        int start = safePage * CONTENT_SLOTS.length;
        for (int i = 0; i < CONTENT_SLOTS.length; i++) {
            int idx = start + i;
            if (idx >= matches.size()) break;
            inv.setItem(CONTENT_SLOTS[i], buildShopDisplayItem(player, matches.get(idx)));
        }
        if (safePage > 0) inv.setItem(45, createNavButton(Material.ARROW, msg("gui.prev-page"), "PREV_PAGE"));
        inv.setItem(49, createNavButton(Material.BARRIER, msg("gui.back-main"), "BACK_MAIN"));
        if (safePage + 1 < totalPages) inv.setItem(53, createNavButton(Material.ARROW, msg("gui.next-page"), "NEXT_PAGE"));
        player.openInventory(inv);
    }

    public void openTradeConfirmMenu(Player player, ShopItem item) {
        if (!isItemSupportedForPlayer(player, item)) return;
        String name = ChatColor.stripColor(color(currentLang.equals("en") ? item.nameEn : item.nameVi));
        Inventory inv = Bukkit.createInventory(new ShopHolder("TRADE", item.id, 0), 27,
                msg("gui.trade-title").replace("%item%", name));
        fillBorder(inv, 27);

        inv.setItem(13, buildShopDisplayItem(player, item));

        double buyPrice = getEffectiveBuyPrice(item);
        double sellPrice = getEffectiveSellPrice(item);

        if (buyPrice > 0) {
            inv.setItem(10, createNavButton(Material.LIME_STAINED_GLASS_PANE, "&a&l+1 &7(" + formatMoney(buyPrice) + ")", "BUY_1"));
            inv.setItem(11, createNavButton(Material.LIME_STAINED_GLASS_PANE, "&a&l+16 &7(" + formatMoney(buyPrice * 16) + ")", "BUY_16"));
            inv.setItem(12, createNavButton(Material.EMERALD_BLOCK, "&a&l+64 &7(" + formatMoney(buyPrice * 64) + ")", "BUY_64"));
        }

        if (sellPrice > 0) {
            inv.setItem(14, createNavButton(Material.RED_STAINED_GLASS_PANE, "&c&l-1 &7(" + formatMoney(sellPrice) + ")", "SELL_1"));
            inv.setItem(15, createNavButton(Material.RED_STAINED_GLASS_PANE, "&c&l-16 &7(" + formatMoney(sellPrice * 16) + ")", "SELL_16"));
            inv.setItem(16, createNavButton(Material.REDSTONE_BLOCK, msg("gui.sell-all-btn"), "SELL_ALL"));
        }

        inv.setItem(22, createNavButton(Material.BARRIER, msg("gui.back-main"), "BACK_CAT:" + item.categoryId));
        player.openInventory(inv);
    }

    public void rotateFlashSales() {
        activeFlashSales.clear();
        List<ShopItem> buyable = new ArrayList<>();
        for (ShopItem item : allItems.values()) {
            if (item.buyPrice > 0 && item.material != null) buyable.add(item);
        }
        Collections.shuffle(buyable);
        boolean preventArbitrage = plugin.getConfig().getBoolean("flash-sale.prevent-arbitrage", true);

        for (ShopItem item : buyable) {
            if (activeFlashSales.size() >= 5) break;
            double discount;
            if (item.buyPrice < 50) discount = ThreadLocalRandom.current().nextDouble(0.45, 0.60);
            else if (item.buyPrice < 500) discount = ThreadLocalRandom.current().nextDouble(0.25, 0.40);
            else if (item.buyPrice < 5000) discount = ThreadLocalRandom.current().nextDouble(0.12, 0.22);
            else discount = ThreadLocalRandom.current().nextDouble(0.05, 0.10);

            if (preventArbitrage && item.sellPrice > 0) {
                double discountedBuy = item.buyPrice * (1.0 - discount);
                if (discountedBuy <= item.sellPrice * 1.05) {
                    double maxSafeDiscount = 1.0 - ((item.sellPrice * 1.05) / item.buyPrice);
                    if (maxSafeDiscount < 0.05) continue;
                    discount = Math.min(discount, maxSafeDiscount);
                }
            }
            activeFlashSales.put(item.id, Math.round(discount * 100.0) / 100.0);
        }
        flashSaleEndTime = System.currentTimeMillis() + 3600_000L;
    }

    public double getEffectiveBuyPrice(ShopItem item) {
        if (item.buyPrice <= 0) return -1;
        double mult = plugin.getConfig().getDouble("price-multiplier.buy", 1.0);
        double price = item.buyPrice * mult;
        Double disc = activeFlashSales.get(item.id);
        if (disc != null) price *= (1.0 - disc);
        return Math.round(price * 100.0) / 100.0;
    }

    public double getEffectiveSellPrice(ShopItem item) {
        if (item.sellPrice <= 0) return -1;
        double mult = plugin.getConfig().getDouble("price-multiplier.sell", 1.0);
        return Math.round((item.sellPrice * mult) * 100.0) / 100.0;
    }

    public String getRemainingFlashSaleTime() {
        long diff = Math.max(0, flashSaleEndTime - System.currentTimeMillis());
        long mins = (diff / 1000) / 60;
        long secs = (diff / 1000) % 60;
        return String.format("%02dm %02ds", mins, secs);
    }

    private void fillBorder(Inventory inv, int size) {
        ItemStack dark = createGlass(Material.BLACK_STAINED_GLASS_PANE);
        ItemStack cyan = createGlass(Material.CYAN_STAINED_GLASS_PANE);
        int rows = size / 9;
        for (int i = 0; i < size; i++) {
            int r = i / 9;
            int c = i % 9;
            if (r == 0 || r == rows - 1 || c == 0 || c == 8) {
                inv.setItem(i, (r + c) % 2 == 0 ? dark : cyan);
            }
        }
    }

    private ItemStack createGlass(Material mat) {
        ItemStack glass = new ItemStack(mat);
        ItemMeta meta = glass.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(" ");
            glass.setItemMeta(meta);
        }
        return glass;
    }

    public ItemStack createNavButton(Material mat, String name, String action) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(color(name));
            meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
            item.setItemMeta(meta);
        }
        return item;
    }

    public String formatMoney(double amount) {
        if (amount == (long) amount) return String.format("$%,d", (long) amount);
        return String.format("$%,.2f", amount);
    }

    private String formatMaterialName(String mat) {
        String[] parts = mat.toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1)).append(" ");
        }
        return sb.toString().trim();
    }

    public ShopItem findSellableByMaterial(Material mat) {
        return materialIndex.get(mat);
    }

    public NamespacedKey getItemKey() { return itemKey; }
    public NamespacedKey getActionKey() { return actionKey; }
    public NamespacedKey getCategoryKey() { return categoryKey; }
    public NamespacedKey getLockedKey() { return lockedKey; }
    public Map<String, ShopCategory> getCategories() { return categories; }
    public Map<String, ShopItem> getAllItems() { return allItems; }
    public String getCurrentLang() { return currentLang; }

    public static class ShopCategory {
        public final String id;
        public final Material icon;
        public final int slot;
        public final String nameVi;
        public final String nameEn;
        public final List<ShopItem> items = new ArrayList<>();

        public ShopCategory(String id, Material icon, int slot, String nameVi, String nameEn) {
            this.id = id;
            this.icon = icon;
            this.slot = slot;
            this.nameVi = nameVi;
            this.nameEn = nameEn;
        }
    }

    public static class ShopItem {
        public final String id;
        public final String categoryId;
        public final String materialName;
        public final Material material;
        public final double buyPrice;
        public final double sellPrice;
        public final String nameVi;
        public final String nameEn;
        public final int minProtocol;
        public final String minVersionLabel;

        public ShopItem(String id, String categoryId, String materialName, Material material,
                        double buyPrice, double sellPrice, String nameVi, String nameEn,
                        int minProtocol, String minVersionLabel) {
            this.id = id;
            this.categoryId = categoryId;
            this.materialName = materialName;
            this.material = material;
            this.buyPrice = buyPrice;
            this.sellPrice = sellPrice;
            this.nameVi = nameVi;
            this.nameEn = nameEn;
            this.minProtocol = minProtocol;
            this.minVersionLabel = minVersionLabel;
        }
    }

    public static class ShopHolder implements InventoryHolder {
        public final String type;
        public final String data;
        public final int page;

        public ShopHolder(String type, String data, int page) {
            this.type = type;
            this.data = data;
            this.page = page;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }
}
