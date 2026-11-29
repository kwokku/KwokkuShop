package vn.kwokku.shop;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

public class ShopManager {

    public static class ShopItem {
        public final String key;
        public final Material material;
        public final int slot;
        public final double buyPrice;
        public final double sellPrice;

        public ShopItem(String key, Material material, int slot, double buyPrice, double sellPrice) {
            this.key = key;
            this.material = material;
            this.slot = slot;
            this.buyPrice = buyPrice;
            this.sellPrice = sellPrice;
        }
    }

    public static class ShopCategory {
        public final String id;
        public final int slot;
        public final Material icon;
        public final String name;
        public final String title;
        public final int rows;
        public final List<String> lore;
        public final Map<Integer, ShopItem> slotItems = new HashMap<>();

        public ShopCategory(String id, int slot, Material icon, String name, String title, int rows, List<String> lore) {
            this.id = id;
            this.slot = slot;
            this.icon = icon;
            this.name = name;
            this.title = title;
            this.rows = rows;
            this.lore = lore;
        }
    }

    public enum MenuType {
        MAIN, CATEGORY, SELL
    }

    public static class ShopHolder implements InventoryHolder {
        public final MenuType type;
        public final String categoryId;
        private Inventory inventory;

        public ShopHolder(MenuType type, String categoryId) {
            this.type = type;
            this.categoryId = categoryId;
        }

        public void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final KwokkuShop plugin;
    private final Map<String, ShopCategory> categories = new LinkedHashMap<>();
    private final Map<Integer, ShopCategory> mainSlotMap = new HashMap<>();
    private final Map<Material, Double> sellPriceMap = new EnumMap<>(Material.class);

    public ShopManager(KwokkuShop plugin) {
        this.plugin = plugin;
    }

    public void loadConfigData() {
        categories.clear();
        mainSlotMap.clear();
        sellPriceMap.clear();

        ConfigurationSection catSec = plugin.getConfig().getConfigurationSection("categories");
        if (catSec == null) return;

        for (String catId : catSec.getKeys(false)) {
            ConfigurationSection sec = catSec.getConfigurationSection(catId);
            if (sec == null) continue;

            int slot = sec.getInt("slot", 0);
            Material icon = Material.matchMaterial(sec.getString("icon", "CHEST"));
            if (icon == null) icon = Material.CHEST;
            String name = plugin.color(sec.getString("name", catId));
            String title = plugin.color(sec.getString("title", catId));
            int rows = Math.max(2, Math.min(6, sec.getInt("rows", 4)));
            List<String> lore = new ArrayList<>();
            for (String line : sec.getStringList("lore")) {
                lore.add(plugin.color(line));
            }

            ShopCategory category = new ShopCategory(catId, slot, icon, name, title, rows, lore);

            ConfigurationSection itemsSec = sec.getConfigurationSection("items");
            if (itemsSec != null) {
                for (String itemKey : itemsSec.getKeys(false)) {
                    ConfigurationSection iSec = itemsSec.getConfigurationSection(itemKey);
                    if (iSec == null) continue;

                    Material mat = Material.matchMaterial(iSec.getString("material", ""));
                    if (mat == null || mat == Material.AIR) {
                        plugin.getLogger().warning("Vật phẩm không hợp lệ trong config: " + itemKey);
                        continue;
                    }
                    int iSlot = iSec.getInt("slot", 0);
                    double buy = iSec.getDouble("buy", -1.0);
                    double sell = iSec.getDouble("sell", -1.0);

                    ShopItem sItem = new ShopItem(itemKey, mat, iSlot, buy, sell);
                    category.slotItems.put(iSlot, sItem);

                    if (sell > 0.0) {
                        sellPriceMap.put(mat, sell);
                    }
                }
            }

            categories.put(catId, category);
            mainSlotMap.put(slot, category);
        }
    }

    public void openMainMenu(Player player) {
        int rows = Math.max(1, Math.min(6, plugin.getConfig().getInt("gui.main-rows", 3)));
        String title = plugin.color(plugin.getConfig().getString("gui.main-title", "&8Cửa Hàng"));
        ShopHolder holder = new ShopHolder(MenuType.MAIN, null);
        Inventory inv = Bukkit.createInventory(holder, rows * 9, title);
        holder.setInventory(inv);

        fillGlass(inv);

        for (ShopCategory cat : categories.values()) {
            if (cat.slot >= 0 && cat.slot < inv.getSize()) {
                ItemStack stack = new ItemStack(cat.icon);
                ItemMeta meta = stack.getItemMeta();
                if (meta != null) {
                    meta.setDisplayName(cat.name);
                    meta.setLore(cat.lore);
                    stack.setItemMeta(meta);
                }
                inv.setItem(cat.slot, stack);
            }
        }

        player.openInventory(inv);
    }

    public void openCategoryMenu(Player player, ShopCategory cat) {
        ShopHolder holder = new ShopHolder(MenuType.CATEGORY, cat.id);
        Inventory inv = Bukkit.createInventory(holder, cat.rows * 9, cat.title);
        holder.setInventory(inv);

        fillBottomBar(inv);

        for (ShopItem item : cat.slotItems.values()) {
            if (item.slot >= 0 && item.slot < inv.getSize() - 9) {
                ItemStack stack = new ItemStack(item.material);
                ItemMeta meta = stack.getItemMeta();
                if (meta != null) {
                    List<String> lore = new ArrayList<>();
                    lore.add("");
                    if (item.buyPrice > 0) {
                        lore.add(plugin.color("&7Giá mua: &a" + plugin.formatMoney(item.buyPrice) + " &8/ 1 cái"));
                    } else {
                        lore.add(plugin.color("&7Giá mua: &cKhông bán"));
                    }
                    if (item.sellPrice > 0) {
                        lore.add(plugin.color("&7Giá bán: &e" + plugin.formatMoney(item.sellPrice) + " &8/ 1 cái"));
                    } else {
                        lore.add(plugin.color("&7Giá bán: &cKhông thu mua"));
                    }
                    lore.add("");
                    if (item.buyPrice > 0) {
                        lore.add(plugin.color("&e» Chuột trái: &fMua 1 cái"));
                        lore.add(plugin.color("&e» Chuột phải: &fMua 1 stack (64)"));
                    }
                    meta.setLore(lore);
                    stack.setItemMeta(meta);
                }
                inv.setItem(item.slot, stack);
            }
        }

        // Back button at bottom center
        Material backMat = Material.matchMaterial(plugin.getConfig().getString("gui.back-button.material", "ARROW"));
        if (backMat == null) backMat = Material.ARROW;
        ItemStack back = new ItemStack(backMat);
        ItemMeta bMeta = back.getItemMeta();
        if (bMeta != null) {
            bMeta.setDisplayName(plugin.color(plugin.getConfig().getString("gui.back-button.name", "&c« Quay lại")));
            List<String> bLore = new ArrayList<>();
            for (String l : plugin.getConfig().getStringList("gui.back-button.lore")) {
                bLore.add(plugin.color(l));
            }
            bMeta.setLore(bLore);
            back.setItemMeta(bMeta);
        }
        inv.setItem(inv.getSize() - 5, back);

        player.openInventory(inv);
    }

    public void openSellMenu(Player player) {
        int rows = Math.max(1, Math.min(6, plugin.getConfig().getInt("gui.sell-rows", 4)));
        String title = plugin.color(plugin.getConfig().getString("gui.sell-title", "&8Kéo Thả Đồ Vào Đây Để Bán"));
        ShopHolder holder = new ShopHolder(MenuType.SELL, null);
        Inventory inv = Bukkit.createInventory(holder, rows * 9, title);
        holder.setInventory(inv);
        player.openInventory(inv);
    }

    public double getSellPrice(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return -1.0;
        // Không thu mua vật phẩm đã đổi tên hoặc có lore/enchant đặc biệt để tránh bán nhầm đồ quý
        if (item.hasItemMeta()) {
            ItemMeta meta = item.getItemMeta();
            if (meta != null && (meta.hasDisplayName() || meta.hasLore() || meta.hasEnchants())) {
                return -1.0;
            }
        }
        return sellPriceMap.getOrDefault(item.getType(), -1.0);
    }

    public ShopCategory getCategoryByMainSlot(int slot) {
        return mainSlotMap.get(slot);
    }

    public ShopCategory getCategory(String id) {
        return categories.get(id);
    }

    private void fillGlass(Inventory inv) {
        ItemStack pane = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(" ");
            pane.setItemMeta(meta);
        }
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, pane);
        }
    }

    private void fillBottomBar(Inventory inv) {
        ItemStack pane = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(" ");
            pane.setItemMeta(meta);
        }
        for (int i = inv.getSize() - 9; i < inv.getSize(); i++) {
            inv.setItem(i, pane);
        }
    }
}
