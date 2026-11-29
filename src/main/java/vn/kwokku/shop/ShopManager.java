package vn.kwokku.shop;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.ShulkerBox;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

public class ShopManager {

    public static final int[] CONTENT_SLOTS_6ROWS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    public static final int[] MAIN_CATEGORY_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34
    };

    // Showcase slots in 3-row Flash Sale GUI (slots 11, 12, 13, 14, 15)
    public static final int[] FLASH_SALE_SHOWCASE_SLOTS = {11, 12, 13, 14, 15};

    // Main menu slots (5 rows = 45 slots)
    public static final int MAIN_FLASH_SALE_SLOT = 31;
    public static final int MAIN_BALANCE_SLOT = 38;
    public static final int MAIN_SELL_GUI_SLOT = 40;
    public static final int MAIN_GUIDE_SLOT = 42;
    public static final int MAIN_CLOSE_SLOT = 44;

    // Category / Search / Editor menu footer (6 rows = 54 slots, row 6 = 45..53)
    public static final int CAT_BACK_SLOT = 45;
    public static final int CAT_SELL_GUI_SLOT = 46;
    public static final int CAT_PREV_SLOT = 47;
    public static final int CAT_BALANCE_SLOT = 49;
    public static final int CAT_NEXT_SLOT = 51;
    public static final int CAT_GUIDE_SLOT = 52;
    public static final int CAT_CLOSE_SLOT = 53;

    // Transaction detail menu (3 rows = 27 slots)
    public static final int TX_BUY_1_SLOT = 10;
    public static final int TX_BUY_MID_SLOT = 11;
    public static final int TX_BUY_STACK_SLOT = 12;
    public static final int TX_PREVIEW_SLOT = 13;
    public static final int TX_SELL_1_SLOT = 14;
    public static final int TX_SELL_MID_SLOT = 15;
    public static final int TX_SELL_ALL_SLOT = 16;
    public static final int TX_BACK_SLOT = 18;
    public static final int TX_BALANCE_SLOT = 22;
    public static final int TX_CLOSE_SLOT = 26;

    // Sell GUI footer (6 rows = 54 slots, slots 0..44 drop area, row 6 = 45..53)
    public static final int SELL_DROP_LIMIT = 45;
    public static final int SELL_BACK_SLOT = 45;
    public static final int SELL_CANCEL_SLOT = 47;
    public static final int SELL_BALANCE_SLOT = 49;
    public static final int SELL_CONFIRM_SLOT = 51;
    public static final int SELL_CLOSE_SLOT = 53;

    private final KwokkuShop plugin;
    private final Map<String, ShopCategory> categoriesById = new LinkedHashMap<>();
    private final Map<Integer, ShopCategory> categoriesBySlot = new HashMap<>();
    private final Map<Material, ShopItem> itemByMaterial = new EnumMap<>(Material.class);
    private final Map<Material, Double> baseSellPrices = new EnumMap<>(Material.class);
    private final List<ShopItem> allItems = new ArrayList<>();

    // Flash Sale state (5 discounted items rotating every hour)
    private final Map<Material, FlashDeal> activeFlashDeals = new LinkedHashMap<>();
    private long nextFlashSaleResetMillis = 0L;

    public ShopManager(KwokkuShop plugin) {
        this.plugin = plugin;
    }

    public static boolean isValidContentSlot(int slot) {
        for (int s : CONTENT_SLOTS_6ROWS) {
            if (s == slot) return true;
        }
        return false;
    }

    public boolean isValidMainCategorySlot(int slot) {
        if (slot == MAIN_FLASH_SALE_SLOT && isFlashSaleEnabled()) {
            return false;
        }
        for (int s : MAIN_CATEGORY_SLOTS) {
            if (s == slot) return true;
        }
        return false;
    }

    public void loadConfigData() {
        categoriesById.clear();
        categoriesBySlot.clear();
        itemByMaterial.clear();
        baseSellPrices.clear();
        allItems.clear();

        FileConfiguration cfg = plugin.getConfig();
        ConfigurationSection catSection = cfg.getConfigurationSection("categories");
        if (catSection == null) {
            return;
        }

        for (String catId : catSection.getKeys(false)) {
            ConfigurationSection sec = catSection.getConfigurationSection(catId);
            if (sec == null) continue;

            int slot = sec.getInt("slot", 10);
            Material icon = parseMaterial(sec.getString("icon"), Material.CHEST);
            String name = sec.getString("name", "&e" + catId);
            String title = sec.getString("title", "&8Shop » " + catId);
            List<String> lore = sec.getStringList("lore");

            ShopCategory category = new ShopCategory(catId, slot, icon, name, title, lore);

            ConfigurationSection itemsSec = sec.getConfigurationSection("items");
            if (itemsSec != null) {
                for (String itemKey : itemsSec.getKeys(false)) {
                    ConfigurationSection iSec = itemsSec.getConfigurationSection(itemKey);
                    if (iSec == null) continue;

                    Material mat = parseMaterial(iSec.getString("material"), null);
                    if (mat == null || mat.isAir()) {
                        plugin.getLogger().warning("Invalid material in config: " + catId + "." + itemKey);
                        continue;
                    }
                    String nameVi = iSec.getString("name-vi", iSec.getString("name", ""));
                    String nameEn = iSec.getString("name-en", "");
                    double buy = iSec.getDouble("buy", -1.0);
                    double sell = iSec.getDouble("sell", -1.0);
                    int page = iSec.getInt("page", -1);
                    int itemSlot = iSec.getInt("slot", -1);

                    ShopItem shopItem = new ShopItem(itemKey, catId, mat, nameVi, nameEn, buy, sell, page, itemSlot);
                    category.items.add(shopItem);
                    allItems.add(shopItem);

                    itemByMaterial.putIfAbsent(mat, shopItem);
                    if (sell > 0) {
                        baseSellPrices.merge(mat, sell, Math::max);
                    }
                }
            }

            categoriesById.put(catId.toLowerCase(Locale.ROOT), category);
            categoriesBySlot.put(slot, category);
        }
    }

    // ==================== GLOBAL PRICE MULTIPLIERS ====================

    public double getBuyMultiplier() {
        double mult = plugin.getConfig().getDouble("price-multiplier.buy", 1.0);
        return mult > 0 ? mult : 1.0;
    }

    public double getSellMultiplier() {
        double mult = plugin.getConfig().getDouble("price-multiplier.sell", 1.0);
        return mult > 0 ? mult : 1.0;
    }

    private double roundMoney(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    public double getRegularBuyPrice(ShopItem item) {
        if (item == null || item.buyPrice <= 0) return -1.0;
        double scaled = roundMoney(item.buyPrice * getBuyMultiplier());
        return Math.max(0.01, scaled);
    }

    public double getEffectiveSellPrice(ShopItem item) {
        if (item == null || item.sellPrice <= 0) return -1.0;
        double scaled = roundMoney(item.sellPrice * getSellMultiplier());
        return Math.max(0.01, scaled);
    }

    public double getSellPrice(Material material) {
        double base = baseSellPrices.getOrDefault(material, -1.0);
        if (base <= 0) return -1.0;
        double scaled = roundMoney(base * getSellMultiplier());
        return Math.max(0.01, scaled);
    }

    // ==================== SAFE MENU CLOSER (LANGUAGE SWITCH / SHUTDOWN) ====================

    public void closeAllShopMenusSafely(String noticeMessage) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory() == null) continue;
            Inventory top = player.getOpenInventory().getTopInventory();
            if (!(top.getHolder() instanceof ShopHolder holder)) continue;

            if (holder.getMenuType() == MenuType.SELL_GUI && !holder.isHandled()) {
                holder.setHandled(true);
                for (int slot = 0; slot < SELL_DROP_LIMIT; slot++) {
                    ItemStack stack = top.getItem(slot);
                    if (stack == null || stack.getType().isAir()) continue;
                    returnItemSafely(player, stack.clone());
                    top.setItem(slot, null);
                }
            }

            player.closeInventory();
            if (noticeMessage != null && !noticeMessage.isEmpty()) {
                player.sendMessage(noticeMessage);
            }
        }
    }

    // ==================== FLASH SALE ENGINE (HOURLY 5 ITEMS) ====================

    public void refreshFlashSales(boolean broadcast) {
        activeFlashDeals.clear();

        int intervalMinutes = Math.max(1, plugin.getConfig().getInt("flash-sale.interval-minutes", 60));
        this.nextFlashSaleResetMillis = System.currentTimeMillis() + (intervalMinutes * 60_000L);

        if (!plugin.getConfig().getBoolean("flash-sale.enabled", true)) {
            return;
        }

        List<ShopItem> candidates = new ArrayList<>();
        Set<Material> seen = new HashSet<>();
        for (ShopItem item : allItems) {
            if (getRegularBuyPrice(item) > 0 && seen.add(item.material)) {
                candidates.add(item);
            }
        }

        if (candidates.isEmpty()) {
            return;
        }

        Collections.shuffle(candidates, ThreadLocalRandom.current());
        int count = Math.min(5, Math.max(1, plugin.getConfig().getInt("flash-sale.item-count", 5)));
        count = Math.min(count, candidates.size());

        for (int i = 0; i < count; i++) {
            ShopItem chosen = candidates.get(i);
            double regularBuy = getRegularBuyPrice(chosen);
            int discountPercent = computeProgressiveDiscount(regularBuy);
            double discountedPrice = computeSafeDiscountedPrice(chosen, regularBuy, discountPercent);
            int actualPercent = (int) Math.round((1.0 - (discountedPrice / regularBuy)) * 100.0);
            actualPercent = Math.max(1, actualPercent);
            activeFlashDeals.put(chosen.material, new FlashDeal(chosen, actualPercent, discountedPrice));
        }

        if (broadcast && !activeFlashDeals.isEmpty()) {
            String msg = plugin.getMessage("flash-sale-broadcast",
                    "&#FACC15&l⚡ GIỜ VÀNG GIẢM GIÁ! &e5 vật phẩm mới vừa được giảm giá sập sàn trong &b/shop&e!");
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.sendMessage(msg);
                plugin.playSound(p, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.35f);
            }
        }
    }

    public void recalculateFlashSalePrices() {
        if (activeFlashDeals.isEmpty()) {
            refreshFlashSales(false);
            return;
        }
        Map<Material, FlashDeal> updated = new LinkedHashMap<>();
        for (FlashDeal oldDeal : activeFlashDeals.values()) {
            ShopItem freshItem = itemByMaterial.get(oldDeal.item.material);
            if (freshItem != null) {
                double regularBuy = getRegularBuyPrice(freshItem);
                if (regularBuy > 0) {
                    double safePrice = computeSafeDiscountedPrice(freshItem, regularBuy, oldDeal.discountPercent);
                    int pct = Math.max(1, (int) Math.round((1.0 - (safePrice / regularBuy)) * 100.0));
                    updated.put(freshItem.material, new FlashDeal(freshItem, pct, safePrice));
                }
            }
        }
        activeFlashDeals.clear();
        activeFlashDeals.putAll(updated);
    }

    private int computeProgressiveDiscount(double buyPrice) {
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        if (buyPrice < 50.0) {
            return rng.nextInt(45, 61);
        } else if (buyPrice < 500.0) {
            return rng.nextInt(25, 41);
        } else if (buyPrice < 5000.0) {
            return rng.nextInt(12, 23);
        } else {
            return rng.nextInt(5, 11);
        }
    }

    private double computeSafeDiscountedPrice(ShopItem item, double regularBuy, int targetPercent) {
        double raw = regularBuy * (1.0 - (targetPercent / 100.0));
        double rounded = Math.max(0.1, roundMoney(raw));
        double effectiveSell = getEffectiveSellPrice(item);

        if (plugin.getConfig().getBoolean("flash-sale.prevent-arbitrage", true) && effectiveSell > 0) {
            double minSafeBuy = roundMoney(effectiveSell * 1.05);
            if (rounded < minSafeBuy) {
                rounded = Math.min(regularBuy, minSafeBuy);
            }
        }
        return rounded;
    }

    public boolean isFlashSaleEnabled() {
        return plugin.getConfig().getBoolean("flash-sale.enabled", true);
    }

    public FlashDeal getFlashDeal(Material material) {
        if (!isFlashSaleEnabled()) return null;
        return activeFlashDeals.get(material);
    }

    public Collection<FlashDeal> getActiveFlashDeals() {
        return activeFlashDeals.values();
    }

    public long getNextFlashSaleResetMillis() {
        return nextFlashSaleResetMillis;
    }

    public double getEffectiveBuyPrice(ShopItem item) {
        if (item == null) return -1.0;
        FlashDeal deal = getFlashDeal(item.material);
        return deal != null ? deal.discountedPrice : getRegularBuyPrice(item);
    }

    public String formatRemainingFlashTime() {
        long diff = Math.max(0L, nextFlashSaleResetMillis - System.currentTimeMillis());
        long totalSeconds = diff / 1000L;
        long minutes = totalSeconds / 60L;
        long seconds = totalSeconds % 60L;
        if ("en".equalsIgnoreCase(plugin.getCurrentLang())) {
            return String.format("%02dm %02ds", minutes, seconds);
        }
        return String.format("%02d phút %02d giây", minutes, seconds);
    }

    // ==================== MATERIAL, PROTECTION & SEARCH HELPERS ====================

    public Material parseMaterial(String name, Material fallback) {
        if (name == null || name.isBlank()) {
            return fallback;
        }
        Material mat = Material.matchMaterial(name.trim().toUpperCase(Locale.ROOT));
        return mat != null ? mat : fallback;
    }

    public Collection<ShopCategory> getCategories() {
        return categoriesById.values();
    }

    public ShopCategory getCategoryById(String id) {
        if (id == null) return null;
        return categoriesById.get(id.toLowerCase(Locale.ROOT));
    }

    public ShopCategory getCategoryBySlot(int slot) {
        return categoriesBySlot.get(slot);
    }

    public ShopItem getShopItem(Material material) {
        return itemByMaterial.get(material);
    }

    public boolean isNonEmptyShulkerBox(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return false;
        ItemMeta meta = stack.getItemMeta();
        if (meta instanceof BlockStateMeta bsm && bsm.getBlockState() instanceof ShulkerBox shulker) {
            for (ItemStack inner : shulker.getInventory().getContents()) {
                if (inner != null && !inner.getType().isAir()) {
                    return true;
                }
            }
        }
        return false;
    }

    public boolean isBlockedSpecialItem(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return false;
        if (getSellPrice(stack.getType()) <= 0) return false;

        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            if (plugin.getConfig().getBoolean("sell.ignore-renamed-or-enchanted", true)
                    && (meta.hasDisplayName() || meta.hasEnchants())) {
                return true;
            }
            if (plugin.getConfig().getBoolean("sell.ignore-custom-lore", true)
                    && meta.hasLore() && meta.getLore() != null && !meta.getLore().isEmpty()) {
                return true;
            }
        }
        if (plugin.getConfig().getBoolean("sell.ignore-non-empty-shulker", true)
                && isNonEmptyShulkerBox(stack)) {
            return true;
        }
        return false;
    }

    public boolean isSellableItem(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return false;
        }
        if (getSellPrice(stack.getType()) <= 0) {
            return false;
        }
        return !isBlockedSpecialItem(stack);
    }

    public List<ShopItem> searchItems(String query) {
        String q = query.toLowerCase(Locale.ROOT).trim();
        List<ShopItem> result = new ArrayList<>();
        for (ShopItem item : allItems) {
            String matName = item.material.name().toLowerCase(Locale.ROOT).replace('_', ' ');
            String viStripped = ChatColor.stripColor(plugin.color(item.nameVi)).toLowerCase(Locale.ROOT);
            String enStripped = ChatColor.stripColor(plugin.color(item.nameEn)).toLowerCase(Locale.ROOT);
            if (matName.contains(q)
                    || item.id.toLowerCase(Locale.ROOT).contains(q)
                    || viStripped.contains(q)
                    || enStripped.contains(q)) {
                result.add(item);
            }
        }
        return result;
    }

    // ==================== PAGE & SLOT LAYOUT ENGINE ====================

    public static class CategoryLayout {
        public final int totalPages;
        public final Map<Integer, Map<Integer, ShopItem>> pages = new HashMap<>();

        public CategoryLayout(int totalPages) {
            this.totalPages = Math.max(1, totalPages);
            for (int p = 0; p < this.totalPages; p++) {
                pages.put(p, new LinkedHashMap<>());
            }
        }
    }

    public CategoryLayout buildCategoryLayout(ShopCategory category) {
        int maxPageIndex = 0;
        for (ShopItem item : category.items) {
            if (item.page >= 0 && isValidContentSlot(item.slot)) {
                maxPageIndex = Math.max(maxPageIndex, item.page);
            }
        }

        Map<Integer, Map<Integer, ShopItem>> placed = new HashMap<>();
        List<ShopItem> unplaced = new ArrayList<>();

        for (ShopItem item : category.items) {
            if (item.page >= 0 && isValidContentSlot(item.slot)) {
                Map<Integer, ShopItem> pageMap = placed.computeIfAbsent(item.page, k -> new LinkedHashMap<>());
                if (!pageMap.containsKey(item.slot)) {
                    pageMap.put(item.slot, item);
                } else {
                    unplaced.add(item);
                }
            } else {
                unplaced.add(item);
            }
        }

        int currentPage = 0;
        for (ShopItem item : unplaced) {
            while (true) {
                Map<Integer, ShopItem> pageMap = placed.computeIfAbsent(currentPage, k -> new LinkedHashMap<>());
                int freeSlot = findFirstFreeSlot(pageMap.keySet());
                if (freeSlot != -1) {
                    pageMap.put(freeSlot, item);
                    maxPageIndex = Math.max(maxPageIndex, currentPage);
                    break;
                }
                currentPage++;
            }
        }

        CategoryLayout layout = new CategoryLayout(maxPageIndex + 1);
        for (Map.Entry<Integer, Map<Integer, ShopItem>> entry : placed.entrySet()) {
            layout.pages.put(entry.getKey(), entry.getValue());
        }
        return layout;
    }

    private int findFirstFreeSlot(Set<Integer> usedSlots) {
        for (int slot : CONTENT_SLOTS_6ROWS) {
            if (!usedSlots.contains(slot)) {
                return slot;
            }
        }
        return -1;
    }

    // ==================== IN-GAME ADMIN ITEM & CATEGORY CRUD ====================

    public String addItemToCategory(String categoryId, Material material, double buy, double sell, int pageOneBased, int slot) {
        ShopCategory cat = getCategoryById(categoryId);
        if (cat == null) return null;

        String baseId = material.name().toLowerCase(Locale.ROOT);
        String itemId = baseId;
        int counter = 2;
        String basePath = "categories." + cat.id + ".items.";
        while (plugin.getConfig().contains(basePath + itemId)) {
            itemId = baseId + "_" + counter++;
        }

        String path = basePath + itemId;
        plugin.getConfig().set(path + ".material", material.name());
        plugin.getConfig().set(path + ".buy", buy);
        plugin.getConfig().set(path + ".sell", sell);
        if (pageOneBased >= 1 && isValidContentSlot(slot)) {
            plugin.getConfig().set(path + ".page", pageOneBased - 1);
            plugin.getConfig().set(path + ".slot", slot);
        }
        plugin.saveConfig();
        loadConfigData();
        recalculateFlashSalePrices();
        return itemId;
    }

    public boolean editItemInCategory(String categoryId, String itemId, String field, String rawValue) {
        ShopCategory cat = getCategoryById(categoryId);
        if (cat == null) return false;
        String basePath = "categories." + cat.id + ".items." + itemId;
        if (!plugin.getConfig().contains(basePath)) {
            return false;
        }

        switch (field.toLowerCase(Locale.ROOT)) {
            case "buy" -> plugin.getConfig().set(basePath + ".buy", Double.parseDouble(rawValue));
            case "sell" -> plugin.getConfig().set(basePath + ".sell", Double.parseDouble(rawValue));
            case "slot" -> {
                int s = Integer.parseInt(rawValue);
                if (s < 0) {
                    plugin.getConfig().set(basePath + ".slot", null);
                    plugin.getConfig().set(basePath + ".page", null);
                } else if (!isValidContentSlot(s)) {
                    return false;
                } else {
                    plugin.getConfig().set(basePath + ".slot", s);
                    if (!plugin.getConfig().contains(basePath + ".page")) {
                        plugin.getConfig().set(basePath + ".page", 0);
                    }
                }
            }
            case "page" -> {
                int p = Integer.parseInt(rawValue);
                if (p < 1) return false;
                plugin.getConfig().set(basePath + ".page", p - 1);
            }
            case "name", "name-vi" -> plugin.getConfig().set(basePath + ".name-vi", rawValue);
            case "name-en" -> plugin.getConfig().set(basePath + ".name-en", rawValue);
            default -> {
                return false;
            }
        }

        plugin.saveConfig();
        loadConfigData();
        recalculateFlashSalePrices();
        return true;
    }

    public boolean editCategory(String categoryId, String field, String rawValue) {
        ShopCategory cat = getCategoryById(categoryId);
        if (cat == null) return false;
        String basePath = "categories." + cat.id;

        switch (field.toLowerCase(Locale.ROOT)) {
            case "name-vi" -> {
                String currentEn = cat.getLocalizedName("en");
                plugin.getConfig().set(basePath + ".name", rawValue + " | " + currentEn);
            }
            case "name-en" -> {
                String currentVi = cat.getLocalizedName("vi");
                plugin.getConfig().set(basePath + ".name", currentVi + " | " + rawValue);
            }
            case "title-vi" -> {
                String currentEn = cat.getLocalizedTitle("en");
                plugin.getConfig().set(basePath + ".title", rawValue + " | " + currentEn);
            }
            case "title-en" -> {
                String currentVi = cat.getLocalizedTitle("vi");
                plugin.getConfig().set(basePath + ".title", currentVi + " | " + rawValue);
            }
            case "slot" -> {
                int targetSlot = Integer.parseInt(rawValue);
                if (!isValidMainCategorySlot(targetSlot)) {
                    return false;
                }
                ShopCategory occupant = getCategoryBySlot(targetSlot);
                if (occupant != null && !occupant.id.equalsIgnoreCase(cat.id)) {
                    plugin.getConfig().set("categories." + occupant.id + ".slot", cat.slot);
                }
                plugin.getConfig().set(basePath + ".slot", targetSlot);
            }
            default -> {
                return false;
            }
        }

        plugin.saveConfig();
        loadConfigData();
        return true;
    }

    public boolean moveItemPosition(String categoryId, String itemId, int targetPageZeroBased, int targetSlot) {
        ShopCategory cat = getCategoryById(categoryId);
        if (cat == null || !isValidContentSlot(targetSlot) || targetPageZeroBased < 0) {
            return false;
        }
        String basePath = "categories." + cat.id + ".items." + itemId;
        if (!plugin.getConfig().contains(basePath)) {
            return false;
        }
        plugin.getConfig().set(basePath + ".page", targetPageZeroBased);
        plugin.getConfig().set(basePath + ".slot", targetSlot);
        plugin.saveConfig();
        loadConfigData();
        return true;
    }

    public boolean deleteItemFromCategory(String categoryId, String itemId) {
        ShopCategory cat = getCategoryById(categoryId);
        if (cat == null) return false;
        String basePath = "categories." + cat.id + ".items." + itemId;
        if (!plugin.getConfig().contains(basePath)) {
            return false;
        }
        plugin.getConfig().set(basePath, null);
        plugin.saveConfig();
        loadConfigData();
        recalculateFlashSalePrices();
        return true;
    }

    // ==================== OPEN MENUS ====================

    public void openMainMenu(Player player) {
        String title = plugin.color(plugin.tr("gui.main-title", "&#F59E0B&lCửa Hàng Máy Chủ"));
        ShopHolder holder = new ShopHolder(MenuType.MAIN, null, 0, null, null);
        Inventory inv = Bukkit.createInventory(holder, 45, title);
        holder.setInventory(inv);

        fillBorder(inv, 45);

        for (ShopCategory cat : categoriesById.values()) {
            if (cat.slot >= 0 && cat.slot < 36) {
                inv.setItem(cat.slot, buildCategoryIcon(cat));
            }
        }

        if (isFlashSaleEnabled()) {
            inv.setItem(MAIN_FLASH_SALE_SLOT, createFlashSaleMainButton());
        }

        inv.setItem(MAIN_BALANCE_SLOT, createBalanceItem(player, false, 0, 0));
        inv.setItem(MAIN_SELL_GUI_SLOT, createSellShortcutItem());
        inv.setItem(MAIN_GUIDE_SLOT, createGuideItem());
        inv.setItem(MAIN_CLOSE_SLOT, createCloseItem());

        player.openInventory(inv);
        plugin.playSound(player, Sound.BLOCK_CHEST_OPEN, 0.5f, 1.2f);
    }

    public void openFlashSaleMenu(Player player) {
        String title = plugin.color(plugin.tr("gui.flash-title", "&#FACC15&l⚡ Giờ Vàng Giảm Giá"));
        ShopHolder holder = new ShopHolder(MenuType.FLASH_SALE, "flashsale", 0, null, null);
        Inventory inv = Bukkit.createInventory(holder, 27, title);
        holder.setInventory(inv);

        fillAll(inv, createFiller(getBorderMaterial()));
        ItemStack accent = createFiller(Material.YELLOW_STAINED_GLASS_PANE);
        inv.setItem(0, accent);
        inv.setItem(8, accent);
        inv.setItem(19, accent);
        inv.setItem(25, accent);

        inv.setItem(4, createButton(
                Material.CLOCK,
                plugin.tr("gui.flash-timer-title", "&#FACC15&lĐồng Hồ Đếm Ngược"),
                List.of(
                        "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                        plugin.tr("gui.flash-timer-line1", "&7Làm mới đợt mới sau: &b%time%")
                                .replace("%time%", formatRemainingFlashTime()),
                        plugin.tr("gui.flash-timer-line2", "&7Mỗi giờ xoay vòng &e5 món &7ngẫu nhiên."),
                        plugin.tr("gui.flash-timer-line3", "&7Đồ càng hiếm & đắt thì % giảm càng ít!"),
                        "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"
                ),
                true
        ));

        int idx = 0;
        for (FlashDeal deal : activeFlashDeals.values()) {
            if (idx >= FLASH_SALE_SHOWCASE_SLOTS.length) break;
            int slot = FLASH_SALE_SHOWCASE_SLOTS[idx++];
            inv.setItem(slot, buildShopItemDisplay(deal.item));
            holder.slotItems.put(slot, deal.item);
        }

        inv.setItem(TX_BACK_SLOT, createBackItem(
                plugin.tr("gui.back-main", "&c« Quay lại Menu Chính"),
                plugin.tr("gui.back-main-lore", "&7Trở về danh sách danh mục")
        ));
        inv.setItem(TX_BALANCE_SLOT, createBalanceItem(player, false, 0, 0));
        inv.setItem(TX_CLOSE_SLOT, createCloseItem());

        player.openInventory(inv);
        plugin.playSound(player, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.3f);
    }

    public void openCategoryMenu(Player player, ShopCategory category, int page) {
        CategoryLayout layout = buildCategoryLayout(category);
        int totalPages = layout.totalPages;
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        String titleBase = plugin.color(category.getLocalizedTitle(plugin.getCurrentLang()));
        String title = totalPages > 1 ? (titleBase + plugin.color(" &8(" + (safePage + 1) + "/" + totalPages + ")")) : titleBase;

        ShopHolder holder = new ShopHolder(MenuType.CATEGORY, category.id, safePage, null, null);
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.setInventory(inv);

        fillBorder(inv, 54);

        Map<Integer, ShopItem> pageItems = layout.pages.getOrDefault(safePage, Collections.emptyMap());
        for (Map.Entry<Integer, ShopItem> entry : pageItems.entrySet()) {
            int slot = entry.getKey();
            ShopItem item = entry.getValue();
            inv.setItem(slot, buildShopItemDisplay(item));
            holder.slotItems.put(slot, item);
        }

        inv.setItem(CAT_BACK_SLOT, createBackItem(
                plugin.tr("gui.back-main", "&c« Quay lại Menu Chính"),
                plugin.tr("gui.back-main-lore", "&7Trở về danh sách danh mục")
        ));
        inv.setItem(CAT_SELL_GUI_SLOT, createSellShortcutItem());
        if (safePage > 0) {
            inv.setItem(CAT_PREV_SLOT, createButton(Material.PAPER,
                    plugin.tr("gui.prev-page", "&#38BDF8« Trang trước"),
                    List.of(plugin.tr("gui.prev-page-lore", "&7Chuyển về trang &f%page%")
                            .replace("%page%", String.valueOf(safePage))),
                    false));
        }
        inv.setItem(CAT_BALANCE_SLOT, createBalanceItem(player, false, 0, 0));
        if (safePage < totalPages - 1) {
            inv.setItem(CAT_NEXT_SLOT, createButton(Material.PAPER,
                    plugin.tr("gui.next-page", "&#38BDF8Trang sau »"),
                    List.of(plugin.tr("gui.next-page-lore", "&7Chuyển sang trang &f%page%")
                            .replace("%page%", String.valueOf(safePage + 2))),
                    false));
        }
        inv.setItem(CAT_GUIDE_SLOT, createGuideItem());
        inv.setItem(CAT_CLOSE_SLOT, createCloseItem());

        player.openInventory(inv);
        plugin.playSound(player, Sound.UI_BUTTON_CLICK, 0.7f, 1.1f);
    }

    public void openEditorMenu(Player player, ShopCategory category, int page, String selectedItemId) {
        CategoryLayout layout = buildCategoryLayout(category);
        int totalPages = layout.totalPages;
        int safePage = Math.max(0, Math.min(page, totalPages));

        Map<Integer, ShopItem> pageItems = layout.pages.getOrDefault(safePage, Collections.emptyMap());
        int usedSlots = pageItems.size();
        int maxSlots = CONTENT_SLOTS_6ROWS.length;
        boolean isPageFull = usedSlots >= maxSlots;

        String title = plugin.color(plugin.tr("gui.editor-title", "&#EF4444&lChỉnh Sửa &8» &f%cat% &8(%page%/%max% | %used%/28)")
                .replace("%cat%", category.id)
                .replace("%page%", String.valueOf(safePage + 1))
                .replace("%max%", String.valueOf(Math.max(totalPages, safePage + 1)))
                .replace("%used%", String.valueOf(usedSlots)));

        ShopHolder holder = new ShopHolder(MenuType.EDITOR, category.id, safePage, null, selectedItemId);
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.setInventory(inv);

        fillBorder(inv, 54);

        for (int slot : CONTENT_SLOTS_6ROWS) {
            ShopItem item = pageItems.get(slot);
            if (item != null) {
                boolean isSelected = item.id.equals(selectedItemId);
                inv.setItem(slot, buildEditorItemDisplay(item, slot, safePage, isSelected));
                holder.slotItems.put(slot, item);
            } else if (selectedItemId != null) {
                inv.setItem(slot, createButton(
                        Material.LIME_STAINED_GLASS_PANE,
                        plugin.tr("gui.editor-empty-slot", "&a+ Đặt vào ô #%slot%")
                                .replace("%slot%", String.valueOf(slot)),
                        List.of(plugin.tr("gui.editor-empty-slot-lore", "&7Bấm để chuyển &f%id% &7vào ô này")
                                .replace("%id%", selectedItemId)),
                        false
                ));
            }
        }

        inv.setItem(CAT_BACK_SLOT, createBackItem(
                plugin.tr("gui.back-main", "&c« Quay lại Menu Chính"),
                plugin.tr("gui.back-main-lore", "&7Trở về danh sách danh mục")
        ));
        if (safePage > 0) {
            inv.setItem(CAT_PREV_SLOT, createButton(Material.PAPER,
                    plugin.tr("gui.prev-page", "&#38BDF8« Trang trước"),
                    List.of(plugin.tr("gui.prev-page-lore", "&7Chuyển về trang &f%page%")
                            .replace("%page%", String.valueOf(safePage))),
                    false));
        }

        List<String> helpLore = new ArrayList<>();
        helpLore.add("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");
        helpLore.add(plugin.tr("gui.editor-capacity-line", "&7Sức chứa trang hiện tại: %color%%used%/%max% ô")
                .replace("%color%", isPageFull ? "&c&l" : (usedSlots >= 24 ? "&e" : "&a"))
                .replace("%used%", String.valueOf(usedSlots))
                .replace("%max%", String.valueOf(maxSlots)));
        if (isPageFull) {
            helpLore.add(plugin.tr("gui.editor-capacity-full", "&c⚠ Trang này đã đầy 28/28 ô! Hãy bấm Trang sau để xếp thêm."));
        }
        helpLore.add("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");
        helpLore.addAll(plugin.trList("gui.editor-help-lore"));

        inv.setItem(CAT_BALANCE_SLOT, createButton(
                isPageFull ? Material.REDSTONE_TORCH : Material.COMPARATOR,
                plugin.tr("gui.editor-help-title", "&#FBBF24&lHướng Dẫn Sắp Xếp"),
                helpLore,
                selectedItemId != null || isPageFull
        ));

        if (safePage < totalPages) {
            inv.setItem(CAT_NEXT_SLOT, createButton(Material.PAPER,
                    plugin.tr("gui.next-page", "&#38BDF8Trang sau »"),
                    List.of(plugin.tr("gui.next-page-lore", "&7Chuyển sang trang &f%page%")
                            .replace("%page%", String.valueOf(safePage + 2))),
                    false));
        }
        inv.setItem(CAT_CLOSE_SLOT, createCloseItem());

        player.openInventory(inv);
        plugin.playSound(player, Sound.UI_BUTTON_CLICK, 0.7f, 1.15f);
    }

    public void openSearchMenu(Player player, String query, List<ShopItem> matches, int page) {
        int perPage = CONTENT_SLOTS_6ROWS.length;
        int totalPages = Math.max(1, (int) Math.ceil((double) matches.size() / perPage));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        String title = plugin.color(plugin.tr("gui.search-title", "&#38BDF8Tìm Kiếm: &f%query%")
                .replace("%query%", query)
                + (totalPages > 1 ? " &8(" + (safePage + 1) + "/" + totalPages + ")" : ""));

        ShopHolder holder = new ShopHolder(MenuType.SEARCH, null, safePage, null, query);
        holder.searchResults.addAll(matches);
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.setInventory(inv);

        fillBorder(inv, 54);

        int start = safePage * perPage;
        for (int i = 0; i < perPage; i++) {
            int idx = start + i;
            if (idx >= matches.size()) break;
            ShopItem item = matches.get(idx);
            int slot = CONTENT_SLOTS_6ROWS[i];
            inv.setItem(slot, buildShopItemDisplay(item));
            holder.slotItems.put(slot, item);
        }

        inv.setItem(CAT_BACK_SLOT, createBackItem(
                plugin.tr("gui.back-main", "&c« Quay lại Menu Chính"),
                plugin.tr("gui.back-main-lore", "&7Trở về danh sách danh mục")
        ));
        inv.setItem(CAT_SELL_GUI_SLOT, createSellShortcutItem());
        if (safePage > 0) {
            inv.setItem(CAT_PREV_SLOT, createButton(Material.PAPER,
                    plugin.tr("gui.prev-page", "&#38BDF8« Trang trước"),
                    List.of(plugin.tr("gui.prev-page-lore", "&7Chuyển về trang &f%page%")
                            .replace("%page%", String.valueOf(safePage))),
                    false));
        }
        inv.setItem(CAT_BALANCE_SLOT, createBalanceItem(player, false, 0, 0));
        if (safePage < totalPages - 1) {
            inv.setItem(CAT_NEXT_SLOT, createButton(Material.PAPER,
                    plugin.tr("gui.next-page", "&#38BDF8Trang sau »"),
                    List.of(plugin.tr("gui.next-page-lore", "&7Chuyển sang trang &f%page%")
                            .replace("%page%", String.valueOf(safePage + 2))),
                    false));
        }
        inv.setItem(CAT_GUIDE_SLOT, createGuideItem());
        inv.setItem(CAT_CLOSE_SLOT, createCloseItem());

        player.openInventory(inv);
        plugin.playSound(player, Sound.UI_BUTTON_CLICK, 0.7f, 1.15f);
    }

    public void openTransactionMenu(Player player, ShopItem item, String returnCategoryId, int returnPage) {
        String cleanName = ChatColor.stripColor(plugin.color(item.getLocalizedName(plugin.getCurrentLang())));
        String title = plugin.color(plugin.tr("gui.tx-title", "&#F59E0BGiao Dịch &8» &f%item%")
                .replace("%item%", cleanName));
        ShopHolder holder = new ShopHolder(MenuType.TRANSACTION, returnCategoryId, returnPage, item, null);
        Inventory inv = Bukkit.createInventory(holder, 27, title);
        holder.setInventory(inv);

        refreshTransactionMenu(player, inv, item);

        player.openInventory(inv);
        plugin.playSound(player, Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
    }

    public void refreshTransactionMenu(Player player, Inventory inv, ShopItem item) {
        fillAll(inv, createFiller(getBorderMaterial()));
        ItemStack accent = createFiller(getAccentMaterial());
        inv.setItem(0, accent);
        inv.setItem(8, accent);
        inv.setItem(19, accent);
        inv.setItem(25, accent);

        int maxStack = Math.max(1, item.material.getMaxStackSize());
        int midAmount = maxStack >= 16 ? 16 : Math.max(1, maxStack / 2);
        int ownedCount = countSellableInInventory(player, item.material);
        double effectiveBuy = getEffectiveBuyPrice(item);
        double effectiveSell = getEffectiveSellPrice(item);

        inv.setItem(TX_PREVIEW_SLOT, buildTransactionPreview(item, ownedCount));

        if (effectiveBuy > 0) {
            inv.setItem(TX_BUY_1_SLOT, createBuyButton(1, effectiveBuy));
            if (maxStack > 1) {
                inv.setItem(TX_BUY_MID_SLOT, createBuyButton(midAmount, effectiveBuy));
                inv.setItem(TX_BUY_STACK_SLOT, createBuyButton(maxStack, effectiveBuy));
            } else {
                ItemStack nonStack = createDisabledSlot(plugin.tr("gui.non-stackable", "&7Vật phẩm không xếp chồng"));
                inv.setItem(TX_BUY_MID_SLOT, nonStack);
                inv.setItem(TX_BUY_STACK_SLOT, nonStack);
            }
        } else {
            ItemStack noBuy = createDisabledSlot(plugin.tr("gui.not-for-sale", "&cKhông mở bán"));
            inv.setItem(TX_BUY_1_SLOT, noBuy);
            inv.setItem(TX_BUY_MID_SLOT, noBuy);
            inv.setItem(TX_BUY_STACK_SLOT, noBuy);
        }

        if (effectiveSell > 0) {
            inv.setItem(TX_SELL_1_SLOT, createSellButton(1, effectiveSell, ownedCount));
            if (maxStack > 1) {
                inv.setItem(TX_SELL_MID_SLOT, createSellButton(midAmount, effectiveSell, ownedCount));
            } else {
                inv.setItem(TX_SELL_MID_SLOT, createDisabledSlot(plugin.tr("gui.non-stackable", "&7Vật phẩm không xếp chồng")));
            }
            inv.setItem(TX_SELL_ALL_SLOT, createSellAllButton(effectiveSell, ownedCount));
        } else {
            ItemStack noSell = createDisabledSlot(plugin.tr("gui.not-buyable", "&cKhông thu mua"));
            inv.setItem(TX_SELL_1_SLOT, noSell);
            inv.setItem(TX_SELL_MID_SLOT, noSell);
            inv.setItem(TX_SELL_ALL_SLOT, noSell);
        }

        inv.setItem(TX_BACK_SLOT, createBackItem(
                plugin.tr("gui.back-cat", "&c« Quay lại danh mục"),
                plugin.tr("gui.back-cat-lore", "&7Trở về danh sách vật phẩm")
        ));
        inv.setItem(TX_BALANCE_SLOT, createBalanceItem(player, false, 0, 0));
        inv.setItem(TX_CLOSE_SLOT, createCloseItem());
    }

    public void openSellGui(Player player) {
        String title = plugin.color(plugin.tr("gui.sell-title", "&#22C55E&lRương Bán Đồ Nhanh"));
        ShopHolder holder = new ShopHolder(MenuType.SELL_GUI, null, 0, null, null);
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.setInventory(inv);

        updateSellGuiFooter(player, inv);

        player.openInventory(inv);
        plugin.playSound(player, Sound.BLOCK_CHEST_OPEN, 0.6f, 1.1f);
    }

    public void updateSellGuiFooter(Player player, Inventory inv) {
        ItemStack border = createFiller(getBorderMaterial());
        for (int slot = SELL_DROP_LIMIT; slot < 54; slot++) {
            inv.setItem(slot, border);
        }

        int sellableCount = 0;
        double previewTotal = 0.0;
        int unsellableCount = 0;

        for (int slot = 0; slot < SELL_DROP_LIMIT; slot++) {
            ItemStack stack = inv.getItem(slot);
            if (stack == null || stack.getType().isAir()) continue;
            if (isSellableItem(stack)) {
                sellableCount += stack.getAmount();
                previewTotal += getSellPrice(stack.getType()) * stack.getAmount();
            } else {
                unsellableCount += stack.getAmount();
            }
        }

        inv.setItem(SELL_BACK_SLOT, createBackItem(
                plugin.tr("gui.sell-back", "&c« Quay lại Shop"),
                plugin.tr("gui.sell-back-lore", "&7Hoàn trả đồ đang đặt và mở /shop")
        ));

        inv.setItem(SELL_CANCEL_SLOT, createButton(
                Material.RED_CONCRETE,
                plugin.tr("gui.sell-cancel-title", "&c&l✖ Hủy & Trả Đồ"),
                plugin.trList("gui.sell-cancel-lore"),
                false
        ));

        inv.setItem(SELL_BALANCE_SLOT, createBalanceItem(player, true, sellableCount, previewTotal));

        List<String> confirmLore = new ArrayList<>();
        for (String line : plugin.trList("gui.sell-confirm-lore")) {
            if (line.contains("%unsellable%") && unsellableCount <= 0) continue;
            confirmLore.add(line
                    .replace("%count%", String.valueOf(sellableCount))
                    .replace("%total%", plugin.formatMoney(previewTotal))
                    .replace("%unsellable%", String.valueOf(unsellableCount)));
        }
        confirmLore.add(sellableCount > 0
                ? plugin.tr("gui.sell-confirm-ready", "&a▸ Bấm để XÁC NHẬN BÁN NGAY")
                : plugin.tr("gui.sell-confirm-empty", "&7Hãy kéo thả đồ vào vùng phía trên"));

        inv.setItem(SELL_CONFIRM_SLOT, createButton(
                sellableCount > 0 ? Material.LIME_CONCRETE : Material.GRAY_CONCRETE,
                sellableCount > 0
                        ? plugin.tr("gui.sell-confirm-title", "&a&l✔ Xác Nhận Bán Ngay")
                        : plugin.tr("gui.sell-confirm-empty-title", "&7Chưa Có Đồ Hợp Lệ"),
                confirmLore,
                sellableCount > 0
        ));

        boolean sellOnClose = plugin.getConfig().getBoolean("sell-gui.sell-on-close", true);
        inv.setItem(SELL_CLOSE_SLOT, createButton(
                Material.BARRIER,
                plugin.tr("gui.sell-close-title", "&c&lĐóng Rương"),
                plugin.trList(sellOnClose ? "gui.sell-close-autosell-lore" : "gui.sell-close-return-lore"),
                false
        ));
    }

    // ==================== ITEM BUILDERS ====================

    private ItemStack createFlashSaleMainButton() {
        String lang = plugin.getCurrentLang();
        List<String> lore = new ArrayList<>();
        lore.add("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");
        lore.add(plugin.tr("gui.flash-main-countdown", "&7Làm mới sau: &b%time%")
                .replace("%time%", formatRemainingFlashTime()));
        lore.add("");

        if (activeFlashDeals.isEmpty()) {
            lore.add(plugin.tr("gui.flash-main-empty", "&7Đang chuẩn bị danh sách giảm giá..."));
        } else {
            for (FlashDeal deal : activeFlashDeals.values()) {
                String cleanName = ChatColor.stripColor(plugin.color(deal.item.getLocalizedName(lang)));
                lore.add("&#FACC15⚡ &f" + cleanName + " &c(-" + deal.discountPercent + "%) &8→ &a" + plugin.formatMoney(deal.discountedPrice));
            }
        }

        lore.add("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");
        lore.add(plugin.tr("gui.flash-main-open", "&#FACC15▸ Bấm để xem 5 món giảm giá sập sàn!"));

        return createButton(
                Material.CLOCK,
                plugin.tr("gui.flash-main-title", "&#FACC15&l⚡ GIỜ VÀNG GIẢM GIÁ (5 MÓN)"),
                lore,
                true
        );
    }

    private ItemStack buildCategoryIcon(ShopCategory cat) {
        String lang = plugin.getCurrentLang();
        ItemStack stack = new ItemStack(cat.icon);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(plugin.color(cat.getLocalizedName(lang)));
            List<String> lore = new ArrayList<>();
            lore.add(plugin.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
            for (String line : cat.getLocalizedLore(lang)) {
                lore.add(plugin.color(line));
            }
            lore.add("");
            lore.add(plugin.color(plugin.tr("gui.category-count", "&7Số mặt hàng: &f%count%")
                    .replace("%count%", String.valueOf(cat.items.size()))));
            lore.add(plugin.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
            lore.add(plugin.color(plugin.tr("gui.category-open", "&#FBBF24▸ Bấm để mở danh mục")));
            meta.setLore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private ItemStack buildShopItemDisplay(ShopItem item) {
        String lang = plugin.getCurrentLang();
        FlashDeal deal = getFlashDeal(item.material);
        double regularBuy = getRegularBuyPrice(item);
        double effectiveSell = getEffectiveSellPrice(item);

        ItemStack stack = new ItemStack(item.material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            String baseDisplay = item.getLocalizedName(lang);
            if (deal != null) {
                meta.setDisplayName(plugin.color("&#FACC15⚡ " + baseDisplay + " &c&l(-" + deal.discountPercent + "%)"));
                meta.setEnchantmentGlintOverride(true);
            } else {
                meta.setDisplayName(plugin.color(baseDisplay));
            }

            List<String> lore = new ArrayList<>();
            lore.add(plugin.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
            if (deal != null) {
                lore.add(plugin.color(plugin.tr("gui.flash-item-badge", "&#FACC15&l⚡ ĐANG GIẢM GIÁ SẬP SÀN (-%percent%%)")
                        .replace("%percent%", String.valueOf(deal.discountPercent))));
                lore.add(plugin.color(plugin.tr("gui.flash-item-price", "&7Giá gốc: &c&m%old%&r &8→ &7Giá ưu đãi: &a&l%new% &8/ 1 cái")
                        .replace("%old%", plugin.formatMoney(regularBuy))
                        .replace("%new%", plugin.formatMoney(deal.discountedPrice))));
                if (item.material.getMaxStackSize() > 1) {
                    int st = item.material.getMaxStackSize();
                    lore.add(plugin.color(plugin.tr("gui.item-buy-stack", "&7Giá 1 stack (%stack%): &a%price%")
                            .replace("%stack%", String.valueOf(st))
                            .replace("%price%", plugin.formatMoney(deal.discountedPrice * st))));
                }
            } else if (regularBuy > 0) {
                lore.add(plugin.color(plugin.tr("gui.item-buy-unit", "&7Giá mua: &a%price% &8/ 1 cái")
                        .replace("%price%", plugin.formatMoney(regularBuy))));
                if (item.material.getMaxStackSize() > 1) {
                    int st = item.material.getMaxStackSize();
                    lore.add(plugin.color(plugin.tr("gui.item-buy-stack", "&7Giá 1 stack (%stack%): &a%price%")
                            .replace("%stack%", String.valueOf(st))
                            .replace("%price%", plugin.formatMoney(regularBuy * st))));
                }
            } else {
                lore.add(plugin.color(plugin.tr("gui.item-buy-none", "&7Giá mua: &cKhông bán")));
            }

            if (effectiveSell > 0) {
                lore.add(plugin.color(plugin.tr("gui.item-sell-unit", "&7Giá bán: &e%price% &8/ 1 cái")
                        .replace("%price%", plugin.formatMoney(effectiveSell))));
            } else {
                lore.add(plugin.color(plugin.tr("gui.item-sell-none", "&7Giá bán: &cKhông thu mua")));
            }

            lore.add(plugin.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
            if (plugin.getConfig().getBoolean("gui.confirm-menu", true)) {
                lore.add(plugin.color(plugin.tr("gui.item-hint-confirm", "&#38BDF8▸ Bấm chuột trái: &fMở bảng chọn số lượng")));
                if (regularBuy > 0) {
                    lore.add(plugin.color(plugin.tr("gui.item-hint-shift-buy", "&a▸ Shift + Trái: &fMua nhanh %stack% cái")
                            .replace("%stack%", String.valueOf(item.material.getMaxStackSize()))));
                }
                if (effectiveSell > 0) {
                    lore.add(plugin.color(plugin.tr("gui.item-hint-shift-sell", "&e▸ Shift + Phải: &fBán hết trong túi")));
                }
            } else {
                if (regularBuy > 0) {
                    lore.add(plugin.color(plugin.tr("gui.item-hint-direct-buy", "&a▸ Chuột trái: &fMua 1 &8| &aShift+Trái: &fMua %stack%")
                            .replace("%stack%", String.valueOf(item.material.getMaxStackSize()))));
                }
                if (effectiveSell > 0) {
                    lore.add(plugin.color(plugin.tr("gui.item-hint-direct-sell", "&e▸ Chuột phải: &fBán 1 &8| &eShift+Phải: &fBán hết")));
                }
            }

            meta.setLore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private ItemStack buildEditorItemDisplay(ShopItem item, int slot, int pageZeroBased, boolean selected) {
        String lang = plugin.getCurrentLang();
        ItemStack stack = new ItemStack(item.material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            String prefix = selected ? "&a&l[ĐANG CHỌN] " : "";
            meta.setDisplayName(plugin.color(prefix + item.getLocalizedName(lang)));
            List<String> lore = new ArrayList<>();
            lore.add(plugin.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
            lore.add(plugin.color("&7ID: &f" + item.id));
            lore.add(plugin.color("&7Vị trí: &bTrang " + (pageZeroBased + 1) + " &8| &bÔ #" + slot));
            lore.add(plugin.color("&7Mua: &a" + (item.buyPrice > 0 ? plugin.formatMoney(item.buyPrice) : "N/A")
                    + " &8| &7Bán: &e" + (item.sellPrice > 0 ? plugin.formatMoney(item.sellPrice) : "N/A")));
            lore.add(plugin.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
            for (String line : plugin.trList("gui.editor-item-lore")) {
                lore.add(plugin.color(line));
            }
            if (selected) {
                meta.setEnchantmentGlintOverride(true);
            }
            meta.setLore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private ItemStack buildTransactionPreview(ShopItem item, int ownedCount) {
        String lang = plugin.getCurrentLang();
        FlashDeal deal = getFlashDeal(item.material);
        double regularBuy = getRegularBuyPrice(item);
        double effectiveSell = getEffectiveSellPrice(item);

        ItemStack stack = new ItemStack(item.material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            String baseDisplay = item.getLocalizedName(lang);
            if (deal != null) {
                meta.setDisplayName(plugin.color("&#FACC15⚡ " + baseDisplay + " &c&l(-" + deal.discountPercent + "%)"));
                meta.setEnchantmentGlintOverride(true);
            } else {
                meta.setDisplayName(plugin.color(baseDisplay));
            }
            List<String> lore = new ArrayList<>();
            lore.add(plugin.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
            if (deal != null) {
                lore.add(plugin.color(plugin.tr("gui.flash-item-price", "&7Giá gốc: &c&m%old%&r &8→ &7Giá ưu đãi: &a&l%new% &8/ 1 cái")
                        .replace("%old%", plugin.formatMoney(regularBuy))
                        .replace("%new%", plugin.formatMoney(deal.discountedPrice))));
            } else if (regularBuy > 0) {
                lore.add(plugin.color(plugin.tr("gui.item-buy-unit", "&7Giá mua: &a%price% &8/ 1 cái")
                        .replace("%price%", plugin.formatMoney(regularBuy))));
            } else {
                lore.add(plugin.color(plugin.tr("gui.item-buy-none", "&7Giá mua: &cKhông bán")));
            }
            lore.add(plugin.color(effectiveSell > 0
                    ? plugin.tr("gui.item-sell-unit", "&7Giá bán: &e%price% &8/ 1 cái").replace("%price%", plugin.formatMoney(effectiveSell))
                    : plugin.tr("gui.item-sell-none", "&7Giá bán: &cKhông thu mua")));
            lore.add(plugin.color(plugin.tr("gui.tx-owned", "&7Đang có trong túi: &f%owned% cái")
                    .replace("%owned%", String.valueOf(ownedCount))));
            lore.add(plugin.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
            lore.add(plugin.color(plugin.tr("gui.tx-hint", "&7Chọn số lượng mua/bán ở hai bên.")));
            meta.setLore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private ItemStack createBuyButton(int amount, double unitPrice) {
        double total = unitPrice * amount;
        List<String> lore = new ArrayList<>();
        for (String line : plugin.trList("gui.tx-buy-lore")) {
            lore.add(line
                    .replace("%amount%", String.valueOf(amount))
                    .replace("%total%", plugin.formatMoney(total)));
        }
        ItemStack btn = createButton(
                Material.LIME_STAINED_GLASS_PANE,
                plugin.tr("gui.tx-buy-title", "&a&l+ Mua %amount% cái").replace("%amount%", String.valueOf(amount)),
                lore,
                amount >= 64
        );
        btn.setAmount(Math.min(64, Math.max(1, amount)));
        return btn;
    }

    private ItemStack createSellButton(int amount, double unitPrice, int owned) {
        double total = unitPrice * amount;
        boolean hasEnough = owned >= amount;
        List<String> lore = new ArrayList<>();
        for (String line : plugin.trList("gui.tx-sell-lore")) {
            lore.add(line
                    .replace("%amount%", String.valueOf(amount))
                    .replace("%total%", plugin.formatMoney(total))
                    .replace("%owned%", (hasEnough ? "&a" : "&c") + owned));
        }
        lore.add(hasEnough
                ? plugin.tr("gui.tx-sell-ready", "&e▸ Bấm để bán ngay")
                : plugin.tr("gui.tx-sell-not-enough", "&cBạn không đủ số lượng"));

        ItemStack btn = createButton(
                hasEnough ? Material.ORANGE_STAINED_GLASS_PANE : Material.GRAY_STAINED_GLASS_PANE,
                plugin.tr(hasEnough ? "gui.tx-sell-title" : "gui.tx-sell-disabled-title", "&e&l- Bán %amount% cái")
                        .replace("%amount%", String.valueOf(amount)),
                lore,
                false
        );
        btn.setAmount(Math.min(64, Math.max(1, amount)));
        return btn;
    }

    private ItemStack createSellAllButton(double unitPrice, int owned) {
        double total = unitPrice * owned;
        List<String> lore = new ArrayList<>();
        for (String line : plugin.trList("gui.tx-sellall-lore")) {
            lore.add(line
                    .replace("%owned%", String.valueOf(owned))
                    .replace("%total%", plugin.formatMoney(total)));
        }
        lore.add(owned > 0
                ? plugin.tr("gui.tx-sellall-ready", "&6▸ Bấm để bán tất cả")
                : plugin.tr("gui.tx-sellall-empty", "&cKhông có vật phẩm để bán"));

        return createButton(
                owned > 0 ? Material.GOLD_BLOCK : Material.GRAY_STAINED_GLASS_PANE,
                owned > 0
                        ? plugin.tr("gui.tx-sellall-title", "&6&l★ Bán Tất Cả (%owned%)").replace("%owned%", String.valueOf(owned))
                        : plugin.tr("gui.tx-sellall-empty-title", "&7Bán Tất Cả (0)"),
                lore,
                owned > 0
        );
    }

    public ItemStack createBalanceItem(Player player, boolean includeSellPreview, int sellCount, double sellValue) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        double balance = plugin.getEconomy().getBalance(player);
        ItemMeta meta = head.getItemMeta();
        if (meta instanceof SkullMeta skullMeta) {
            skullMeta.setOwningPlayer(player);
            skullMeta.setDisplayName(plugin.color(
                    plugin.tr("gui.balance-title", "&#FBBF24&lVí Tiền Của %player%")
                            .replace("%player%", player.getName())));
            List<String> lore = new ArrayList<>();
            lore.add(plugin.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
            lore.add(plugin.color(plugin.tr("gui.balance-current", "&7Số dư hiện có: &a&l%balance%")
                    .replace("%balance%", plugin.formatMoney(balance))));
            if (includeSellPreview) {
                lore.add(plugin.color(plugin.tr("gui.balance-sell-count", "&7Đồ trong rương: &f%count% cái")
                        .replace("%count%", String.valueOf(sellCount))));
                lore.add(plugin.color(plugin.tr("gui.balance-sell-gain", "&7Dự kiến nhận: &e+%gain%")
                        .replace("%gain%", plugin.formatMoney(sellValue))));
                lore.add(plugin.color(plugin.tr("gui.balance-sell-after", "&7Số dư sau bán: &#38BDF8%after%")
                        .replace("%after%", plugin.formatMoney(balance + sellValue))));
            }
            double buyMult = getBuyMultiplier();
            double sellMult = getSellMultiplier();
            if (Math.abs(buyMult - 1.0) > 0.001 || Math.abs(sellMult - 1.0) > 0.001) {
                lore.add(plugin.color(plugin.tr("gui.balance-event-mult", "&d★ Sự kiện giá: &aMua x%buy% &8| &eBán x%sell%")
                        .replace("%buy%", String.valueOf(buyMult))
                        .replace("%sell%", String.valueOf(sellMult))));
            }
            lore.add(plugin.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
            lore.add(plugin.color(plugin.tr("gui.balance-refresh", "&7Bấm để làm mới số dư")));
            skullMeta.setLore(lore);
            head.setItemMeta(skullMeta);
        }
        return head;
    }

    private ItemStack createSellShortcutItem() {
        return createButton(
                Material.GOLD_INGOT,
                plugin.tr("gui.sell-shortcut-title", "&#22C55E&lMở Rương Bán Đồ"),
                plugin.trList("gui.sell-shortcut-lore"),
                true
        );
    }

    private ItemStack createGuideItem() {
        return createButton(
                Material.BOOK,
                plugin.tr("gui.guide-title", "&#38BDF8&lHướng Dẫn & Lệnh Nhanh"),
                plugin.trList("gui.guide-lore"),
                false
        );
    }

    private ItemStack createBackItem(String name, String subtitle) {
        return createButton(Material.ARROW, name, List.of(subtitle), false);
    }

    private ItemStack createCloseItem() {
        return createButton(
                Material.BARRIER,
                plugin.tr("gui.close-title", "&c&lĐóng Menu"),
                List.of(plugin.tr("gui.close-lore", "&7Bấm để thoát giao diện")),
                false
        );
    }

    private ItemStack createDisabledSlot(String label) {
        return createButton(Material.GRAY_STAINED_GLASS_PANE, label, List.of(), false);
    }

    private ItemStack createButton(Material material, String name, List<String> loreLines, boolean glow) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(plugin.color(name));
            if (loreLines != null && !loreLines.isEmpty()) {
                List<String> colored = new ArrayList<>();
                for (String line : loreLines) {
                    colored.add(plugin.color(line));
                }
                meta.setLore(colored);
            }
            if (glow) {
                meta.setEnchantmentGlintOverride(true);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private Material getBorderMaterial() {
        return parseMaterial(plugin.getConfig().getString("gui.border-material"), Material.BLACK_STAINED_GLASS_PANE);
    }

    private Material getAccentMaterial() {
        return parseMaterial(plugin.getConfig().getString("gui.accent-material"), Material.CYAN_STAINED_GLASS_PANE);
    }

    private ItemStack createFiller(Material material) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(" ");
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private void fillAll(Inventory inv, ItemStack filler) {
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, filler);
        }
    }

    private void fillBorder(Inventory inv, int size) {
        ItemStack border = createFiller(getBorderMaterial());
        ItemStack accent = createFiller(getAccentMaterial());
        int rows = size / 9;

        for (int i = 0; i < size; i++) {
            int row = i / 9;
            int col = i % 9;
            boolean isEdge = (row == 0 || row == rows - 1 || col == 0 || col == 8);
            if (!isEdge) continue;

            boolean isCorner = (row == 0 || row == rows - 1) && (col == 0 || col == 8);
            inv.setItem(i, isCorner ? accent : border);
        }
    }

    // ==================== INVENTORY UTILITIES ====================

    public int countSellableInInventory(Player player, Material material) {
        int total = 0;
        for (ItemStack stack : player.getInventory().getStorageContents()) {
            if (stack != null && stack.getType() == material && isSellableItem(stack)) {
                total += stack.getAmount();
            }
        }
        return total;
    }

    public int getAvailableSpace(Player player, Material material) {
        int maxStack = Math.max(1, material.getMaxStackSize());
        ItemStack sample = new ItemStack(material);
        int space = 0;
        for (ItemStack slot : player.getInventory().getStorageContents()) {
            if (slot == null || slot.getType().isAir()) {
                space += maxStack;
            } else if (slot.isSimilar(sample) && slot.getAmount() < maxStack) {
                space += (maxStack - slot.getAmount());
            }
        }
        return space;
    }

    public void giveItems(Player player, Material material, int amount) {
        int maxStack = Math.max(1, material.getMaxStackSize());
        int remaining = amount;
        while (remaining > 0) {
            int give = Math.min(remaining, maxStack);
            Map<Integer, ItemStack> overflow = player.getInventory().addItem(new ItemStack(material, give));
            for (ItemStack drop : overflow.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), drop);
            }
            remaining -= give;
        }
    }

    public int removeSellableItems(Player player, Material material, int maxToRemove) {
        int removed = 0;
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (int i = 0; i < contents.length && removed < maxToRemove; i++) {
            ItemStack stack = contents[i];
            if (stack == null || stack.getType() != material || !isSellableItem(stack)) {
                continue;
            }
            int take = Math.min(stack.getAmount(), maxToRemove - removed);
            int left = stack.getAmount() - take;
            if (left <= 0) {
                contents[i] = null;
            } else {
                stack.setAmount(left);
            }
            removed += take;
        }
        player.getInventory().setStorageContents(contents);
        return removed;
    }

    public void returnItemSafely(Player player, ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return;
        Map<Integer, ItemStack> overflow = player.getInventory().addItem(stack);
        for (ItemStack drop : overflow.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), drop);
        }
    }

    public String getReadableMaterialName(Material mat) {
        ShopItem item = itemByMaterial.get(mat);
        if (item != null) {
            String localized = item.getLocalizedName(plugin.getCurrentLang());
            if (localized != null && !localized.isBlank()) {
                return ChatColor.stripColor(plugin.color(localized));
            }
        }
        return formatMaterialEnglish(mat);
    }

    public static String formatMaterialEnglish(Material mat) {
        String[] words = mat.name().toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (String w : words) {
            if (w.isEmpty()) continue;
            sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1)).append(' ');
        }
        return sb.toString().trim();
    }

    // ==================== INNER TYPES ====================

    public enum MenuType {
        MAIN,
        FLASH_SALE,
        CATEGORY,
        SEARCH,
        TRANSACTION,
        SELL_GUI,
        EDITOR
    }

    public static class FlashDeal {
        public final ShopItem item;
        public final int discountPercent;
        public final double discountedPrice;

        public FlashDeal(ShopItem item, int discountPercent, double discountedPrice) {
            this.item = item;
            this.discountPercent = discountPercent;
            this.discountedPrice = discountedPrice;
        }
    }

    public static class ShopCategory {
        public final String id;
        public final int slot;
        public final Material icon;
        public final String name;
        public final String title;
        public final List<String> lore;
        public final List<ShopItem> items = new ArrayList<>();

        public ShopCategory(String id, int slot, Material icon, String name, String title, List<String> lore) {
            this.id = id;
            this.slot = slot;
            this.icon = icon;
            this.name = name;
            this.title = title;
            this.lore = lore != null ? lore : new ArrayList<>();
        }

        public String getLocalizedName(String lang) {
            if ("en".equalsIgnoreCase(lang) && name.contains("|")) {
                return name.split("\\|", 2)[1].trim();
            }
            if (name.contains("|")) {
                return name.split("\\|", 2)[0].trim();
            }
            return name;
        }

        public String getLocalizedTitle(String lang) {
            if ("en".equalsIgnoreCase(lang) && title.contains("|")) {
                return title.split("\\|", 2)[1].trim();
            }
            if (title.contains("|")) {
                return title.split("\\|", 2)[0].trim();
            }
            return title;
        }

        public List<String> getLocalizedLore(String lang) {
            List<String> out = new ArrayList<>();
            boolean isEn = "en".equalsIgnoreCase(lang);
            for (String line : lore) {
                if (line.contains("|")) {
                    String[] parts = line.split("\\|", 2);
                    out.add(isEn ? parts[1].trim() : parts[0].trim());
                } else {
                    out.add(line);
                }
            }
            return out;
        }
    }

    public static class ShopItem {
        public final String id;
        public final String categoryId;
        public final Material material;
        public final String nameVi;
        public final String nameEn;
        public final double buyPrice;
        public final double sellPrice;
        public final int page;
        public final int slot;

        public ShopItem(String id, String categoryId, Material material, String nameVi, String nameEn,
                        double buyPrice, double sellPrice, int page, int slot) {
            this.id = id;
            this.categoryId = categoryId;
            this.material = material;
            this.nameVi = nameVi != null ? nameVi : "";
            this.nameEn = nameEn != null ? nameEn : "";
            this.buyPrice = buyPrice;
            this.sellPrice = sellPrice;
            this.page = page;
            this.slot = slot;
        }

        public String getLocalizedName(String lang) {
            if ("en".equalsIgnoreCase(lang)) {
                if (!nameEn.isBlank()) return nameEn;
                return "&f" + formatMaterialEnglish(material);
            }
            if (!nameVi.isBlank()) return nameVi;
            if (!nameEn.isBlank()) return nameEn;
            return "&f" + formatMaterialEnglish(material);
        }
    }

    public static class ShopHolder implements InventoryHolder {
        private final MenuType menuType;
        private final String categoryId;
        private final int page;
        private final ShopItem activeItem;
        private final String contextString;
        private Inventory inventory;
        private boolean handled;
        public final Map<Integer, ShopItem> slotItems = new HashMap<>();
        public final List<ShopItem> searchResults = new ArrayList<>();

        public ShopHolder(MenuType menuType, String categoryId, int page, ShopItem activeItem, String contextString) {
            this.menuType = menuType;
            this.categoryId = categoryId;
            this.page = page;
            this.activeItem = activeItem;
            this.contextString = contextString;
        }

        public MenuType getMenuType() {
            return menuType;
        }

        public String getCategoryId() {
            return categoryId;
        }

        public int getPage() {
            return page;
        }

        public ShopItem getActiveItem() {
            return activeItem;
        }

        public String getContextString() {
            return contextString;
        }

        public boolean isHandled() {
            return handled;
        }

        public void setHandled(boolean handled) {
            this.handled = handled;
        }

        public void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
