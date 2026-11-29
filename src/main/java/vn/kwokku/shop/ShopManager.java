package vn.kwokku.shop;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class ShopManager {

    public static final int[] CONTENT_SLOTS_6ROWS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    // Main menu footer (5 rows = 45 slots, row 5 = 36..44)
    public static final int MAIN_BALANCE_SLOT = 38;
    public static final int MAIN_SELL_GUI_SLOT = 40;
    public static final int MAIN_GUIDE_SLOT = 42;
    public static final int MAIN_CLOSE_SLOT = 44;

    // Category / Search menu footer (6 rows = 54 slots, row 6 = 45..53)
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
    private final Map<Material, Double> sellPrices = new EnumMap<>(Material.class);
    private final List<ShopItem> allItems = new ArrayList<>();

    public ShopManager(KwokkuShop plugin) {
        this.plugin = plugin;
    }

    public void loadConfigData() {
        categoriesById.clear();
        categoriesBySlot.clear();
        itemByMaterial.clear();
        sellPrices.clear();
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
                        plugin.getLogger().warning("Vat pham khong hop le trong config: " + catId + "." + itemKey);
                        continue;
                    }
                    String displayName = iSec.getString("name", "");
                    double buy = iSec.getDouble("buy", -1.0);
                    double sell = iSec.getDouble("sell", -1.0);

                    ShopItem shopItem = new ShopItem(itemKey, catId, mat, displayName, buy, sell);
                    category.items.add(shopItem);
                    allItems.add(shopItem);

                    itemByMaterial.putIfAbsent(mat, shopItem);
                    if (sell > 0) {
                        sellPrices.merge(mat, sell, Math::max);
                    }
                }
            }

            categoriesById.put(catId.toLowerCase(Locale.ROOT), category);
            categoriesBySlot.put(slot, category);
        }
    }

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

    public double getSellPrice(Material material) {
        return sellPrices.getOrDefault(material, -1.0);
    }

    public boolean isSellableItem(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return false;
        }
        if (getSellPrice(stack.getType()) <= 0) {
            return false;
        }
        if (plugin.getConfig().getBoolean("sell.ignore-renamed-or-enchanted", true)) {
            ItemMeta meta = stack.getItemMeta();
            if (meta != null && (meta.hasDisplayName() || meta.hasEnchants())) {
                return false;
            }
        }
        return true;
    }

    public boolean isBlockedSpecialItem(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return false;
        if (getSellPrice(stack.getType()) <= 0) return false;
        if (!plugin.getConfig().getBoolean("sell.ignore-renamed-or-enchanted", true)) return false;
        ItemMeta meta = stack.getItemMeta();
        return meta != null && (meta.hasDisplayName() || meta.hasEnchants());
    }

    public List<ShopItem> searchItems(String query) {
        String q = query.toLowerCase(Locale.ROOT).trim();
        List<ShopItem> result = new ArrayList<>();
        for (ShopItem item : allItems) {
            String matName = item.material.name().toLowerCase(Locale.ROOT).replace('_', ' ');
            String stripped = ChatColor.stripColor(plugin.color(item.getEffectiveName())).toLowerCase(Locale.ROOT);
            if (matName.contains(q) || item.id.toLowerCase(Locale.ROOT).contains(q) || stripped.contains(q)) {
                result.add(item);
            }
        }
        return result;
    }

    // ==================== OPEN MENUS ====================

    public void openMainMenu(Player player) {
        String title = plugin.color(plugin.getConfig().getString("gui.main-title", "&#F59E0B&lCửa Hàng Máy Chủ"));
        ShopHolder holder = new ShopHolder(MenuType.MAIN, null, 0, null, null);
        Inventory inv = Bukkit.createInventory(holder, 45, title);
        holder.setInventory(inv);

        fillBorder(inv, 45);

        for (ShopCategory cat : categoriesById.values()) {
            if (cat.slot >= 0 && cat.slot < 36) {
                inv.setItem(cat.slot, buildCategoryIcon(cat));
            }
        }

        inv.setItem(MAIN_BALANCE_SLOT, createBalanceItem(player, false, 0, 0));
        inv.setItem(MAIN_SELL_GUI_SLOT, createSellShortcutItem());
        inv.setItem(MAIN_GUIDE_SLOT, createGuideItem());
        inv.setItem(MAIN_CLOSE_SLOT, createCloseItem());

        player.openInventory(inv);
        plugin.playSound(player, Sound.BLOCK_CHEST_OPEN, 0.5f, 1.2f);
    }

    public void openCategoryMenu(Player player, ShopCategory category, int page) {
        int totalItems = category.items.size();
        int perPage = CONTENT_SLOTS_6ROWS.length;
        int totalPages = Math.max(1, (int) Math.ceil((double) totalItems / perPage));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        String titleBase = plugin.color(category.title);
        String title = totalPages > 1 ? (titleBase + plugin.color(" &8(" + (safePage + 1) + "/" + totalPages + ")")) : titleBase;

        ShopHolder holder = new ShopHolder(MenuType.CATEGORY, category.id, safePage, null, null);
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.setInventory(inv);

        fillBorder(inv, 54);

        int start = safePage * perPage;
        for (int i = 0; i < perPage; i++) {
            int idx = start + i;
            if (idx >= totalItems) break;
            ShopItem item = category.items.get(idx);
            int slot = CONTENT_SLOTS_6ROWS[i];
            inv.setItem(slot, buildShopItemDisplay(item));
            holder.slotItems.put(slot, item);
        }

        inv.setItem(CAT_BACK_SLOT, createBackItem("&c« Quay lại Menu Chính", "&7Trở về danh sách danh mục"));
        inv.setItem(CAT_SELL_GUI_SLOT, createSellShortcutItem());
        if (safePage > 0) {
            inv.setItem(CAT_PREV_SLOT, createButton(Material.PAPER, "&#38BDF8« Trang trước",
                    List.of("&7Chuyển về trang &f" + safePage), false));
        }
        inv.setItem(CAT_BALANCE_SLOT, createBalanceItem(player, false, 0, 0));
        if (safePage < totalPages - 1) {
            inv.setItem(CAT_NEXT_SLOT, createButton(Material.PAPER, "&#38BDF8Trang sau »",
                    List.of("&7Chuyển sang trang &f" + (safePage + 2)), false));
        }
        inv.setItem(CAT_GUIDE_SLOT, createGuideItem());
        inv.setItem(CAT_CLOSE_SLOT, createCloseItem());

        player.openInventory(inv);
        plugin.playSound(player, Sound.UI_BUTTON_CLICK, 0.7f, 1.1f);
    }

    public void openSearchMenu(Player player, String query, List<ShopItem> matches, int page) {
        int perPage = CONTENT_SLOTS_6ROWS.length;
        int totalPages = Math.max(1, (int) Math.ceil((double) matches.size() / perPage));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        String title = plugin.color("&#38BDF8Tìm Kiếm: &f" + query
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

        inv.setItem(CAT_BACK_SLOT, createBackItem("&c« Quay lại Menu Chính", "&7Trở về trang chính cửa hàng"));
        inv.setItem(CAT_SELL_GUI_SLOT, createSellShortcutItem());
        if (safePage > 0) {
            inv.setItem(CAT_PREV_SLOT, createButton(Material.PAPER, "&#38BDF8« Trang trước",
                    List.of("&7Xem trang kết quả trước"), false));
        }
        inv.setItem(CAT_BALANCE_SLOT, createBalanceItem(player, false, 0, 0));
        if (safePage < totalPages - 1) {
            inv.setItem(CAT_NEXT_SLOT, createButton(Material.PAPER, "&#38BDF8Trang sau »",
                    List.of("&7Xem trang kết quả tiếp theo"), false));
        }
        inv.setItem(CAT_GUIDE_SLOT, createGuideItem());
        inv.setItem(CAT_CLOSE_SLOT, createCloseItem());

        player.openInventory(inv);
        plugin.playSound(player, Sound.UI_BUTTON_CLICK, 0.7f, 1.15f);
    }

    public void openTransactionMenu(Player player, ShopItem item, String returnCategoryId, int returnPage) {
        String title = plugin.color("&#F59E0BGiao Dịch &8» &f" + ChatColor.stripColor(plugin.color(item.getEffectiveName())));
        ShopHolder holder = new ShopHolder(MenuType.TRANSACTION, returnCategoryId, returnPage, item, null);
        Inventory inv = Bukkit.createInventory(holder, 27, title);
        holder.setInventory(inv);

        refreshTransactionMenu(player, inv, item);

        player.openInventory(inv);
        plugin.playSound(player, Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
    }

    public void refreshTransactionMenu(Player player, Inventory inv, ShopItem item) {
        fillAll(inv, createFiller(getBorderMaterial()));
        // Highlight corners
        ItemStack accent = createFiller(getAccentMaterial());
        inv.setItem(0, accent);
        inv.setItem(8, accent);
        inv.setItem(19, accent);
        inv.setItem(25, accent);

        int maxStack = Math.max(1, item.material.getMaxStackSize());
        int midAmount = maxStack >= 16 ? 16 : Math.max(1, maxStack / 2);
        int ownedCount = countSellableInInventory(player, item.material);

        // Center preview item
        inv.setItem(TX_PREVIEW_SLOT, buildTransactionPreview(item, ownedCount));

        // Left side: BUY buttons
        if (item.buyPrice > 0) {
            inv.setItem(TX_BUY_1_SLOT, createBuyButton(1, item.buyPrice));
            if (maxStack > 1) {
                inv.setItem(TX_BUY_MID_SLOT, createBuyButton(midAmount, item.buyPrice));
                inv.setItem(TX_BUY_STACK_SLOT, createBuyButton(maxStack, item.buyPrice));
            } else {
                inv.setItem(TX_BUY_MID_SLOT, createDisabledSlot("&7Vật phẩm không xếp chồng"));
                inv.setItem(TX_BUY_STACK_SLOT, createDisabledSlot("&7Vật phẩm không xếp chồng"));
            }
        } else {
            ItemStack noBuy = createDisabledSlot("&cKhông mở bán");
            inv.setItem(TX_BUY_1_SLOT, noBuy);
            inv.setItem(TX_BUY_MID_SLOT, noBuy);
            inv.setItem(TX_BUY_STACK_SLOT, noBuy);
        }

        // Right side: SELL buttons
        if (item.sellPrice > 0) {
            inv.setItem(TX_SELL_1_SLOT, createSellButton(1, item.sellPrice, ownedCount));
            if (maxStack > 1) {
                inv.setItem(TX_SELL_MID_SLOT, createSellButton(midAmount, item.sellPrice, ownedCount));
            } else {
                inv.setItem(TX_SELL_MID_SLOT, createDisabledSlot("&7Vật phẩm không xếp chồng"));
            }
            inv.setItem(TX_SELL_ALL_SLOT, createSellAllButton(item.sellPrice, ownedCount));
        } else {
            ItemStack noSell = createDisabledSlot("&cKhông thu mua");
            inv.setItem(TX_SELL_1_SLOT, noSell);
            inv.setItem(TX_SELL_MID_SLOT, noSell);
            inv.setItem(TX_SELL_ALL_SLOT, noSell);
        }

        inv.setItem(TX_BACK_SLOT, createBackItem("&c« Quay lại danh mục", "&7Trở về danh sách vật phẩm"));
        inv.setItem(TX_BALANCE_SLOT, createBalanceItem(player, false, 0, 0));
        inv.setItem(TX_CLOSE_SLOT, createCloseItem());
    }

    public void openSellGui(Player player) {
        String title = plugin.color(plugin.getConfig().getString("gui.sell-title", "&#22C55E&lRương Bán Đồ Nhanh"));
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

        inv.setItem(SELL_BACK_SLOT, createBackItem("&c« Quay lại Shop", "&7Hoàn trả đồ đang đặt và mở /shop"));

        List<String> cancelLore = new ArrayList<>();
        cancelLore.add("&7Trả lại toàn bộ đồ đang đặt");
        cancelLore.add("&7trong rương về túi đồ của bạn.");
        cancelLore.add("");
        cancelLore.add("&c▸ Bấm để hủy và lấy lại đồ");
        inv.setItem(SELL_CANCEL_SLOT, createButton(Material.RED_CONCRETE, "&c&l✖ Hủy & Trả Đồ", cancelLore, false));

        inv.setItem(SELL_BALANCE_SLOT, createBalanceItem(player, true, sellableCount, previewTotal));

        List<String> confirmLore = new ArrayList<>();
        confirmLore.add("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");
        confirmLore.add("&7Vật phẩm hợp lệ: &f" + sellableCount + " cái");
        confirmLore.add("&7Tổng tiền nhận được: &a&l" + plugin.formatMoney(previewTotal));
        if (unsellableCount > 0) {
            confirmLore.add("&e⚠ " + unsellableCount + " vật phẩm không bán được sẽ tự trả lại.");
        }
        confirmLore.add("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");
        confirmLore.add(sellableCount > 0 ? "&a▸ Bấm để XÁC NHẬN BÁN NGAY" : "&7Hãy kéo thả đồ vào vùng phía trên");
        inv.setItem(SELL_CONFIRM_SLOT, createButton(
                sellableCount > 0 ? Material.LIME_CONCRETE : Material.GRAY_CONCRETE,
                sellableCount > 0 ? "&a&l✔ Xác Nhận Bán Ngay" : "&7Chưa Có Đồ Hợp Lệ",
                confirmLore,
                sellableCount > 0
        ));

        boolean sellOnClose = plugin.getConfig().getBoolean("sell-gui.sell-on-close", true);
        inv.setItem(SELL_CLOSE_SLOT, createButton(
                Material.BARRIER,
                "&c&lĐóng Rương",
                List.of(sellOnClose
                        ? "&7Đóng rương sẽ tự bán đồ hợp lệ"
                        : "&7Đóng rương sẽ trả lại đồ về túi",
                        "&7và giữ an toàn cho đồ không bán được."),
                false
        ));
    }

    // ==================== ITEM BUILDERS ====================

    private ItemStack buildCategoryIcon(ShopCategory cat) {
        ItemStack stack = new ItemStack(cat.icon);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(plugin.color(cat.name));
            List<String> lore = new ArrayList<>();
            lore.add(plugin.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
            for (String line : cat.lore) {
                lore.add(plugin.color(line));
            }
            lore.add("");
            lore.add(plugin.color("&7Số mặt hàng: &f" + cat.items.size()));
            lore.add(plugin.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
            lore.add(plugin.color("&#FBBF24▸ Bấm để mở danh mục"));
            meta.setLore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private ItemStack buildShopItemDisplay(ShopItem item) {
        ItemStack stack = new ItemStack(item.material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(plugin.color(item.getEffectiveName()));
            List<String> lore = new ArrayList<>();
            lore.add(plugin.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
            if (item.buyPrice > 0) {
                lore.add(plugin.color("&7Giá mua: &a" + plugin.formatMoney(item.buyPrice) + " &8/ 1 cái"));
                if (item.material.getMaxStackSize() > 1) {
                    int st = item.material.getMaxStackSize();
                    lore.add(plugin.color("&7Giá 1 stack (" + st + "): &a" + plugin.formatMoney(item.buyPrice * st)));
                }
            } else {
                lore.add(plugin.color("&7Giá mua: &cKhông bán"));
            }

            if (item.sellPrice > 0) {
                lore.add(plugin.color("&7Giá bán: &e" + plugin.formatMoney(item.sellPrice) + " &8/ 1 cái"));
            } else {
                lore.add(plugin.color("&7Giá bán: &cKhông thu mua"));
            }

            lore.add(plugin.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
            if (plugin.getConfig().getBoolean("gui.confirm-menu", true)) {
                lore.add(plugin.color("&#38BDF8▸ Bấm chuột trái: &fMở bảng chọn số lượng"));
                if (item.buyPrice > 0) {
                    lore.add(plugin.color("&a▸ Shift + Trái: &fMua nhanh " + item.material.getMaxStackSize() + " cái"));
                }
                if (item.sellPrice > 0) {
                    lore.add(plugin.color("&e▸ Shift + Phải: &fBán hết trong túi"));
                }
            } else {
                if (item.buyPrice > 0) {
                    lore.add(plugin.color("&a▸ Chuột trái: &fMua 1 &8| &aShift+Trái: &fMua " + item.material.getMaxStackSize()));
                }
                if (item.sellPrice > 0) {
                    lore.add(plugin.color("&e▸ Chuột phải: &fBán 1 &8| &eShift+Phải: &fBán hết"));
                }
            }

            meta.setLore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private ItemStack buildTransactionPreview(ShopItem item, int ownedCount) {
        ItemStack stack = new ItemStack(item.material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(plugin.color(item.getEffectiveName()));
            List<String> lore = new ArrayList<>();
            lore.add(plugin.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
            lore.add(plugin.color("&7Giá mua: " + (item.buyPrice > 0 ? "&a" + plugin.formatMoney(item.buyPrice) : "&cKhông bán")));
            lore.add(plugin.color("&7Giá bán: " + (item.sellPrice > 0 ? "&e" + plugin.formatMoney(item.sellPrice) : "&cKhông thu mua")));
            lore.add(plugin.color("&7Đang có trong túi: &f" + ownedCount + " cái"));
            lore.add(plugin.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
            lore.add(plugin.color("&7Chọn số lượng mua/bán ở hai bên."));
            meta.setLore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private ItemStack createBuyButton(int amount, double unitPrice) {
        double total = unitPrice * amount;
        List<String> lore = List.of(
                "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                "&7Số lượng: &f" + amount + " cái",
                "&7Thành tiền: &a&l" + plugin.formatMoney(total),
                "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                "&a▸ Bấm để mua ngay"
        );
        ItemStack btn = createButton(Material.LIME_STAINED_GLASS_PANE, "&a&l+ Mua " + amount + " cái", lore, amount >= 64);
        btn.setAmount(Math.min(64, Math.max(1, amount)));
        return btn;
    }

    private ItemStack createSellButton(int amount, double unitPrice, int owned) {
        double total = unitPrice * amount;
        boolean hasEnough = owned >= amount;
        List<String> lore = List.of(
                "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                "&7Số lượng: &f" + amount + " cái",
                "&7Nhận được: &e&l" + plugin.formatMoney(total),
                "&7Trong túi: " + (hasEnough ? "&a" : "&c") + owned + " cái",
                "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                hasEnough ? "&e▸ Bấm để bán ngay" : "&cBạn không đủ số lượng"
        );
        ItemStack btn = createButton(
                hasEnough ? Material.ORANGE_STAINED_GLASS_PANE : Material.GRAY_STAINED_GLASS_PANE,
                (hasEnough ? "&e&l- Bán " : "&7- Bán ") + amount + " cái",
                lore,
                false
        );
        btn.setAmount(Math.min(64, Math.max(1, amount)));
        return btn;
    }

    private ItemStack createSellAllButton(double unitPrice, int owned) {
        double total = unitPrice * owned;
        List<String> lore = List.of(
                "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                "&7Đang có: &f" + owned + " cái",
                "&7Tổng nhận: &e&l" + plugin.formatMoney(total),
                "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                owned > 0 ? "&6▸ Bấm để bán tất cả" : "&cKhông có vật phẩm để bán"
        );
        return createButton(
                owned > 0 ? Material.GOLD_BLOCK : Material.GRAY_STAINED_GLASS_PANE,
                owned > 0 ? "&6&l★ Bán Tất Cả (" + owned + ")" : "&7Bán Tất Cả (0)",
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
            skullMeta.setDisplayName(plugin.color("&#FBBF24&lVí Tiền Của " + player.getName()));
            List<String> lore = new ArrayList<>();
            lore.add(plugin.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
            lore.add(plugin.color("&7Số dư hiện có: &a&l" + plugin.formatMoney(balance)));
            if (includeSellPreview) {
                lore.add(plugin.color("&7Đồ trong rương: &f" + sellCount + " cái"));
                lore.add(plugin.color("&7Dự kiến nhận: &e+" + plugin.formatMoney(sellValue)));
                lore.add(plugin.color("&7Số dư sau bán: &#38BDF8" + plugin.formatMoney(balance + sellValue)));
            }
            lore.add(plugin.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
            lore.add(plugin.color("&7Bấm để làm mới số dư"));
            skullMeta.setLore(lore);
            head.setItemMeta(skullMeta);
        }
        return head;
    }

    private ItemStack createSellShortcutItem() {
        return createButton(
                Material.GOLD_INGOT,
                "&#22C55E&lMở Rương Bán Đồ",
                List.of(
                        "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                        "&7Kéo thả vật phẩm vào rương,",
                        "&7xem tổng tiền trực tiếp và bấm bán.",
                        "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                        "&a▸ Bấm để mở /sell gui"
                ),
                true
        );
    }

    private ItemStack createGuideItem() {
        return createButton(
                Material.BOOK,
                "&#38BDF8&lHướng Dẫn & Lệnh Nhanh",
                List.of(
                        "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                        "&e/shop &8- &7Mở cửa hàng chính",
                        "&e/shop search <tên> &8- &7Tìm nhanh đồ",
                        "&e/sell gui &8- &7Mở rương bán đồ",
                        "&e/sell hand &8- &7Bán đồ đang cầm",
                        "&e/sell all &8- &7Bán hết đồ trong túi",
                        "&e/sell price &8- &7Xem giá đồ đang cầm",
                        "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                        "&7Mẹo: Đồ đổi tên hoặc phù phép được",
                        "&7tự động bảo vệ, tránh bán nhầm!"
                ),
                false
        );
    }

    private ItemStack createBackItem(String name, String subtitle) {
        return createButton(Material.ARROW, name, List.of(subtitle), false);
    }

    private ItemStack createCloseItem() {
        return createButton(Material.BARRIER, "&c&lĐóng Menu", List.of("&7Bấm để thoát giao diện"), false);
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
        if (item != null && item.displayName != null && !item.displayName.isBlank()) {
            return ChatColor.stripColor(plugin.color(item.displayName));
        }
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
        CATEGORY,
        SEARCH,
        TRANSACTION,
        SELL_GUI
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
    }

    public static class ShopItem {
        public final String id;
        public final String categoryId;
        public final Material material;
        public final String displayName;
        public final double buyPrice;
        public final double sellPrice;

        public ShopItem(String id, String categoryId, Material material, String displayName, double buyPrice, double sellPrice) {
            this.id = id;
            this.categoryId = categoryId;
            this.material = material;
            this.displayName = displayName;
            this.buyPrice = buyPrice;
            this.sellPrice = sellPrice;
        }

        public String getEffectiveName() {
            if (displayName != null && !displayName.isBlank()) {
                return displayName;
            }
            String[] words = material.name().toLowerCase(Locale.ROOT).split("_");
            StringBuilder sb = new StringBuilder("&f");
            for (String w : words) {
                if (w.isEmpty()) continue;
                sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1)).append(' ');
            }
            return sb.toString().trim();
        }
    }

    public static class ShopHolder implements InventoryHolder {
        private final MenuType menuType;
        private final String categoryId;
        private final int page;
        private final ShopItem activeItem;
        private final String searchQuery;
        private Inventory inventory;
        private boolean handled;
        public final Map<Integer, ShopItem> slotItems = new HashMap<>();
        public final List<ShopItem> searchResults = new ArrayList<>();

        public ShopHolder(MenuType menuType, String categoryId, int page, ShopItem activeItem, String searchQuery) {
            this.menuType = menuType;
            this.categoryId = categoryId;
            this.page = page;
            this.activeItem = activeItem;
            this.searchQuery = searchQuery;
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

        public String getSearchQuery() {
            return searchQuery;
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
