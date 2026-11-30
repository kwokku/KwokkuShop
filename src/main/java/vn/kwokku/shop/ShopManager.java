package vn.kwokku.shop;

import net.md_5.bungee.api.ChatColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.CommandSender;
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
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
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

    // Cung & Cầu thị trường: giá trị dương (+) = player bán nhiều (cung dư -> giá bán giảm), âm (-) = player mua nhiều (cầu cao -> giá mua tăng)
    private final Map<String, Integer> marketPressure = new ConcurrentHashMap<>();

    // Lịch sử giao dịch gần nhất (tối đa 15 dòng/người chơi)
    private final Map<UUID, Deque<String>> transactionHistory = new ConcurrentHashMap<>();

    private long flashSaleEndTime = 0L;
    private FileConfiguration langConfig;
    private String currentLang = "vi";

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final Pattern HEX_PATTERN = Pattern.compile("&#([A-Fa-f0-9]{6})");
    public static final int[] CONTENT_SLOTS = {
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

    public Material resolveMaterial(String rawName) {
        if (rawName == null || rawName.isEmpty()) return null;
        String upper = rawName.trim().toUpperCase(Locale.ROOT);
        Material mat = Material.matchMaterial(upper);
        if (mat != null) return mat;

        if (upper.equals("SCUTE")) return Material.matchMaterial("TURTLE_SCUTE");
        if (upper.equals("TURTLE_SCUTE")) return Material.matchMaterial("SCUTE");
        if (upper.equals("GRASS")) return Material.matchMaterial("SHORT_GRASS");
        if (upper.equals("SHORT_GRASS")) return Material.matchMaterial("GRASS");
        return null;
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
                Material icon = resolveMaterial(c.getString("icon", "CHEST"));
                if (icon == null) icon = Material.CHEST;
                int slot = c.getInt("slot", 12);
                if (slot == 31) slot = 23;
                String nameVi = c.getString("name-vi", catId);
                String nameEn = c.getString("name-en", catId);
                ShopCategory category = new ShopCategory(catId, icon, slot, nameVi, nameEn);

                ConfigurationSection itemsSec = c.getConfigurationSection("items");
                if (itemsSec != null) {
                    for (String itemId : itemsSec.getKeys(false)) {
                        ConfigurationSection is = itemsSec.getConfigurationSection(itemId);
                        if (is == null) continue;
                        String matName = is.getString("material", "STONE").toUpperCase(Locale.ROOT);
                        Material mat = resolveMaterial(matName);
                        String resolvedName = mat != null ? mat.name() : matName;
                        double buy = is.getDouble("buy", -1);
                        double sell = is.getDouble("sell", -1);
                        String nVi = is.getString("name-vi", formatMaterialName(resolvedName));
                        String nEn = is.getString("name-en", formatMaterialName(resolvedName));
                        int minProto = is.getInt("min-protocol", 763);
                        String minVerLabel = is.getString("min-version", getVersionLabelFromProtocol(minProto));

                        ShopItem item = new ShopItem(itemId, catId, resolvedName, mat, buy, sell, nVi, nEn, minProto, minVerLabel);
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
        rotateFlashSales(false);
    }

    public List<String> validateConfig() {
        List<String> warnings = new ArrayList<>();
        FileConfiguration cfg = plugin.getConfig();
        ConfigurationSection catSec = cfg.getConfigurationSection("categories");
        if (catSec == null || catSec.getKeys(false).isEmpty()) {
            warnings.add("Missing or empty 'categories' section in config.yml");
            return warnings;
        }
        Set<Integer> usedSlots = new HashSet<>();
        for (String catId : catSec.getKeys(false)) {
            ConfigurationSection c = catSec.getConfigurationSection(catId);
            if (c == null) continue;
            int slot = c.getInt("slot", -1);
            if (slot == 31) {
                warnings.add("Category '" + catId + "' uses slot 31 (reserved for Flash Sale Clock)");
            } else if (!usedSlots.add(slot)) {
                warnings.add("Duplicate category slot " + slot + " in category '" + catId + "'");
            }
            String iconName = c.getString("icon", "");
            if (resolveMaterial(iconName) == null) {
                warnings.add("Category '" + catId + "' has invalid icon material: " + iconName);
            }
            ConfigurationSection itemsSec = c.getConfigurationSection("items");
            if (itemsSec != null) {
                for (String itemId : itemsSec.getKeys(false)) {
                    ConfigurationSection is = itemsSec.getConfigurationSection(itemId);
                    if (is == null) continue;
                    String matName = is.getString("material", "");
                    if (resolveMaterial(matName) == null) {
                        warnings.add("Item '" + itemId + "' in '" + catId + "' has unknown material: " + matName);
                    }
                    double buy = is.getDouble("buy", -1);
                    double sell = is.getDouble("sell", -1);
                    if (buy > 0 && sell > buy) {
                        warnings.add("Item '" + itemId + "' has sell price (" + sell + ") higher than buy price (" + buy + ")");
                    }
                }
            }
        }
        return warnings;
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
            } else {
                syncLangDefaults(f, "lang/messages_" + l + ".yml");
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

    private void syncLangDefaults(File file, String resourcePath) {
        try (InputStream defStream = plugin.getResource(resourcePath)) {
            if (defStream == null) return;
            YamlConfiguration existing = YamlConfiguration.loadConfiguration(file);
            YamlConfiguration defaults = YamlConfiguration.loadConfiguration(new InputStreamReader(defStream, StandardCharsets.UTF_8));
            boolean changed = false;

            if (!existing.isList("item-lore.click-guide") && defaults.isList("item-lore.click-guide")) {
                existing.set("item-lore.click-guide", defaults.getStringList("item-lore.click-guide"));
                changed = true;
            }
            if (defaults.isList("help.player") && existing.getStringList("help.player").size() < defaults.getStringList("help.player").size()) {
                existing.set("help.player", defaults.getStringList("help.player"));
                changed = true;
            }
            if (defaults.isList("help.admin") && existing.getStringList("help.admin").size() < defaults.getStringList("help.admin").size()) {
                existing.set("help.admin", defaults.getStringList("help.admin"));
                changed = true;
            }

            for (String key : defaults.getKeys(true)) {
                if (!defaults.isConfigurationSection(key) && !existing.contains(key)) {
                    existing.set(key, defaults.get(key));
                    changed = true;
                }
            }
            if (changed) {
                existing.save(file);
            }
        } catch (IOException ignored) {}
    }

    // =========================================================================
    // CUNG & CẦU ĐỘNG (DYNAMIC SUPPLY & DEMAND)
    // =========================================================================

    public void recordSellVolume(String itemId, int amount) {
        if (!plugin.getConfig().getBoolean("dynamic-economy.enabled", true) || amount <= 0) return;
        marketPressure.merge(itemId, amount, Integer::sum);
    }

    public void recordBuyVolume(String itemId, int amount) {
        if (!plugin.getConfig().getBoolean("dynamic-economy.enabled", true) || amount <= 0) return;
        marketPressure.merge(itemId, -amount, Integer::sum);
    }

    public void recoverMarketSupply() {
        if (!plugin.getConfig().getBoolean("dynamic-economy.enabled", true)) return;
        int recovery = Math.max(1, plugin.getConfig().getInt("dynamic-economy.recovery-items-per-minute", 32));
        for (Map.Entry<String, Integer> entry : marketPressure.entrySet()) {
            int val = entry.getValue();
            if (val > 0) {
                int next = Math.max(0, val - recovery);
                if (next == 0) marketPressure.remove(entry.getKey());
                else entry.setValue(next);
            } else if (val < 0) {
                int next = Math.min(0, val + recovery);
                if (next == 0) marketPressure.remove(entry.getKey());
                else entry.setValue(next);
            }
        }
    }

    public double getBaseBuyPrice(ShopItem item) {
        if (item.buyPrice <= 0) return -1;
        double mult = plugin.getConfig().getDouble("price-multiplier.buy", 1.0);
        return Math.round((item.buyPrice * mult) * 100.0) / 100.0;
    }

    public double getBaseSellPrice(ShopItem item) {
        if (item.sellPrice <= 0) return -1;
        double mult = plugin.getConfig().getDouble("price-multiplier.sell", 1.0);
        return Math.round((item.sellPrice * mult) * 100.0) / 100.0;
    }

    /**
     * Giá mua hiện tại:
     * - Ít mua -> chênh lệch ít; mua nhiều vượt ngưỡng -> tăng giá mua dần (hiển thị gạch ngang giá cũ).
     * - Nếu đang Flash Sale -> ưu tiên áp dụng giảm giá Flash Sale.
     */
    public double getEffectiveBuyPrice(ShopItem item) {
        double base = getBaseBuyPrice(item);
        if (base <= 0) return -1;

        double price = base;
        if (plugin.getConfig().getBoolean("dynamic-economy.enabled", true)) {
            int pressure = marketPressure.getOrDefault(item.id, 0);
            int threshold = Math.max(1, plugin.getConfig().getInt("dynamic-economy.threshold-items", 192));
            if (pressure < -threshold) {
                int excess = (-pressure) - threshold;
                int step = Math.max(1, plugin.getConfig().getInt("dynamic-economy.buy-step-items", 64));
                double surgePerStep = plugin.getConfig().getDouble("dynamic-economy.buy-surge-per-step", 0.025);
                double maxSurge = plugin.getConfig().getDouble("dynamic-economy.max-buy-surge", 0.50);
                int steps = 1 + (excess / step);
                double surge = Math.min(maxSurge, steps * surgePerStep);
                price = base * (1.0 + surge);
            }
        }

        Double disc = activeFlashSales.get(item.id);
        if (disc != null) {
            price = base * (1.0 - disc);
        }

        return Math.max(0.01, Math.round(price * 100.0) / 100.0);
    }

    /**
     * Giá bán lại hiện tại:
     * - Khi người chơi bán từ 3 stack (192 cái) trở lên -> giá bán bắt đầu giảm nhẹ & gạch giá cũ.
     * - Không bao giờ giảm thấp hơn 10% giá gốc hoặc bằng 0.
     */
    public double getEffectiveSellPrice(ShopItem item) {
        double base = getBaseSellPrice(item);
        if (base <= 0) return -1;

        double price = base;
        if (plugin.getConfig().getBoolean("dynamic-economy.enabled", true)) {
            int pressure = marketPressure.getOrDefault(item.id, 0);
            int threshold = Math.max(1, plugin.getConfig().getInt("dynamic-economy.threshold-items", 192));
            if (pressure >= threshold) {
                int excess = pressure - threshold;
                int step = Math.max(1, plugin.getConfig().getInt("dynamic-economy.sell-step-items", 64));
                double dropPerStep = plugin.getConfig().getDouble("dynamic-economy.sell-drop-per-step", 0.03);
                double maxDrop = plugin.getConfig().getDouble("dynamic-economy.max-sell-drop", 0.45);
                int steps = 1 + (excess / step);
                double drop = Math.min(maxDrop, steps * dropPerStep);
                price = base * (1.0 - drop);
            } else if (pressure <= -threshold) {
                int excess = (-pressure) - threshold;
                int step = Math.max(1, plugin.getConfig().getInt("dynamic-economy.sell-step-items", 64));
                int steps = 1 + (excess / step);
                double boost = Math.min(0.25, steps * 0.02);
                price = base * (1.0 + boost);
            }
        }

        // Đảm bảo không bao giờ phát sinh lỗ hổng mua rẻ hơn bán đắt
        double currentBuy = getEffectiveBuyPrice(item);
        if (currentBuy > 0 && price >= currentBuy * 0.95) {
            price = currentBuy * 0.90;
        }

        return Math.max(0.01, Math.round(price * 100.0) / 100.0);
    }

    public String getAverageMarketRateText() {
        if (marketPressure.isEmpty()) return "x1.00";
        long sum = 0;
        for (int v : marketPressure.values()) sum += v;
        double avgShift = Math.max(-0.50, Math.min(0.50, -(sum / (double) Math.max(1, marketPressure.size())) / 2000.0));
        return String.format("x%.2f", 1.0 + avgShift);
    }

    // =========================================================================
    // LỊCH SỬ GIAO DỊCH (/shop history)
    // =========================================================================

    public void logTransaction(Player player, boolean isBuy, int amount, ShopItem item, double totalMoney) {
        String itemName = ChatColor.stripColor(color(currentLang.equals("en") ? item.nameEn : item.nameVi));
        String timeStr = LocalTime.now().format(TIME_FMT);
        String template = isBuy ? msg("history.buy-line") : msg("history.sell-line");
        String line = template
                .replace("%time%", timeStr)
                .replace("%amount%", String.valueOf(amount))
                .replace("%item%", itemName)
                .replace("%price%", formatMoney(totalMoney));

        Deque<String> deque = transactionHistory.computeIfAbsent(player.getUniqueId(), k -> new ArrayDeque<>());
        synchronized (deque) {
            deque.addFirst(line);
            while (deque.size() > 15) {
                deque.removeLast();
            }
        }
    }

    public void sendHistoryMessage(Player player) {
        player.sendMessage(msg("history.header"));
        Deque<String> deque = transactionHistory.get(player.getUniqueId());
        if (deque == null || deque.isEmpty()) {
            player.sendMessage(msg("history.empty"));
        } else {
            synchronized (deque) {
                for (String line : deque) {
                    player.sendMessage(line);
                }
            }
        }
        player.sendMessage(msg("history.footer"));
    }

    public String getLastTransactionSummary(UUID uuid) {
        Deque<String> deque = transactionHistory.get(uuid);
        if (deque == null || deque.isEmpty()) return "-";
        synchronized (deque) {
            return ChatColor.stripColor(deque.peekFirst());
        }
    }

    // =========================================================================
    // GIAO DIỆN & HIỂN THỊ GIÁ GẠCH NGANG KIỂU ECONOMYSHOPGUI PREMIUM
    // =========================================================================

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
            double baseBuy = getBaseBuyPrice(item);
            double buyPrice = getEffectiveBuyPrice(item);
            double baseSell = getBaseSellPrice(item);
            double sellPrice = getEffectiveSellPrice(item);
            Double discount = activeFlashSales.get(item.id);

            String prefix = discount != null ? "&e⚡ " : "&f";
            meta.setDisplayName(color(prefix + displayName));

            List<String> lore = new ArrayList<>();

            // Hiển thị giá mua (gạch giá cũ nếu Flash Sale hoặc Cầu cao tăng giá)
            if (discount != null && baseBuy > 0) {
                lore.add(color(msg("item-lore.flash-sale-tag").replace("%percent%", String.valueOf(Math.round(discount * 100)))));
                lore.add(color(msg("item-lore.buy-discount")
                        .replace("%old_price%", formatMoney(baseBuy))
                        .replace("%price%", formatMoney(buyPrice))));
            } else if (buyPrice > 0 && baseBuy > 0 && buyPrice > baseBuy + 0.009) {
                int surgePct = (int) Math.round(((buyPrice - baseBuy) / baseBuy) * 100.0);
                lore.add(color(msg("item-lore.buy-surge")
                        .replace("%old_price%", formatMoney(baseBuy))
                        .replace("%price%", formatMoney(buyPrice))
                        .replace("%percent%", String.valueOf(Math.max(1, surgePct)))));
            } else if (buyPrice > 0) {
                lore.add(color(msg("item-lore.buy").replace("%price%", formatMoney(buyPrice))));
            } else {
                lore.add(color(msg("item-lore.cannot-buy")));
            }

            // Hiển thị giá bán lại (gạch giá cũ nếu Cung dư giảm giá hoặc Cầu cao tăng giá)
            if (sellPrice > 0 && baseSell > 0 && sellPrice < baseSell - 0.009) {
                int dropPct = (int) Math.round(((baseSell - sellPrice) / baseSell) * 100.0);
                lore.add(color(msg("item-lore.sell-drop")
                        .replace("%old_price%", formatMoney(baseSell))
                        .replace("%price%", formatMoney(sellPrice))
                        .replace("%percent%", String.valueOf(Math.max(1, dropPct)))));
            } else if (sellPrice > 0 && baseSell > 0 && sellPrice > baseSell + 0.009) {
                int boostPct = (int) Math.round(((sellPrice - baseSell) / baseSell) * 100.0);
                lore.add(color(msg("item-lore.sell-boost")
                        .replace("%old_price%", formatMoney(baseSell))
                        .replace("%price%", formatMoney(sellPrice))
                        .replace("%percent%", String.valueOf(Math.max(1, boostPct)))));
            } else if (sellPrice > 0) {
                lore.add(color(msg("item-lore.sell").replace("%price%", formatMoney(sellPrice))));
            } else {
                lore.add(color(msg("item-lore.cannot-sell")));
            }

            lore.add("");
            List<String> guides = msgList("item-lore.click-guide");
            if (!guides.isEmpty()) {
                lore.addAll(guides);
            } else {
                lore.add(msg("item-lore.click-guide"));
            }

            meta.setLore(lore);

            if (discount != null) {
                addGlow(meta);
            }

            meta.getPersistentDataContainer().set(itemKey, PersistentDataType.STRING, item.id);
            stack.setItemMeta(meta);
        }
        return stack;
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

            // Ô 24: Nút "Bán Toàn Bộ Loại Này" (Sell Stack / All Of Type)
            int owned = countCleanMaterial(player, item.material);
            ItemStack sellTypeBtn = createNavButton(Material.HOPPER, msg("gui.sell-type-btn"), "SELL_ALL");
            ItemMeta stm = sellTypeBtn.getItemMeta();
            if (stm != null) {
                List<String> lore = new ArrayList<>();
                for (String line : msgList("gui.sell-type-lore")) {
                    lore.add(line
                            .replace("%owned%", String.valueOf(owned))
                            .replace("%total%", formatMoney(owned * sellPrice)));
                }
                stm.setLore(lore);
                sellTypeBtn.setItemMeta(stm);
            }
            inv.setItem(24, sellTypeBtn);
        }

        inv.setItem(22, createNavButton(Material.BARRIER, msg("gui.back-main"), "BACK_CAT:" + item.categoryId));
        player.openInventory(inv);
    }

    public int countCleanMaterial(Player player, Material mat) {
        if (mat == null) return 0;
        int count = 0;
        for (ItemStack is : player.getInventory().getStorageContents()) {
            if (is != null && is.getType() == mat && !is.hasItemMeta()) count += is.getAmount();
        }
        return count;
    }

    public String getFlashSaleItemsSummary() {
        if (activeFlashSales.isEmpty()) return "-";
        List<String> names = new ArrayList<>();
        for (Map.Entry<String, Double> e : activeFlashSales.entrySet()) {
            ShopItem si = allItems.get(e.getKey());
            if (si == null) continue;
            String n = ChatColor.stripColor(color(currentLang.equals("en") ? si.nameEn : si.nameVi));
            names.add(n + " (-" + Math.round(e.getValue() * 100) + "%)");
        }
        return String.join(", ", names);
    }

    public String msg(String path) {
        String raw = langConfig != null ? langConfig.getString(path, path) : path;
        return color(raw);
    }

    public List<String> msgList(String path) {
        if (langConfig == null) return Collections.emptyList();
        List<String> raw = langConfig.getStringList(path);
        List<String> colored = new ArrayList<>(raw.size());
        for (String line : raw) {
            colored.add(color(line));
        }
        return colored;
    }

    public void sendHelpMessage(CommandSender sender) {
        sender.sendMessage(msg("help.header"));
        for (String line : msgList("help.player")) {
            sender.sendMessage(line);
        }
        if (sender.hasPermission("kwokkushop.admin")) {
            sender.sendMessage(msg("help.admin-header"));
            for (String line : msgList("help.admin")) {
                sender.sendMessage(line);
            }
        }
        sender.sendMessage(msg("help.footer"));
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

    public void playSound(Player player, String soundKey, float volume, float pitch) {
        try {
            player.playSound(player.getLocation(), soundKey, volume, pitch);
        } catch (Throwable ignored) {}
    }

    @SuppressWarnings("deprecation")
    public void addGlow(ItemMeta meta) {
        try {
            Enchantment ench = Enchantment.getByKey(NamespacedKey.minecraft("unbreaking"));
            if (ench != null) {
                meta.addEnchant(ench, 1, true);
                meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            }
        } catch (Throwable ignored) {}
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
        String bukkitVer = Bukkit.getBukkitVersion();
        String ver = bukkitVer.contains("-") ? bukkitVer.split("-")[0] : bukkitVer;
        String[] parts = ver.split("\\.");
        try {
            int major = parts.length > 0 ? Integer.parseInt(parts[0].replaceAll("[^0-9]", "")) : 1;
            int minor = parts.length > 1 ? Integer.parseInt(parts[1].replaceAll("[^0-9]", "")) : 21;
            int patch = parts.length > 2 ? Integer.parseInt(parts[2].replaceAll("[^0-9]", "")) : 0;

            if (major >= 26) return 800;
            if (major == 1 && minor >= 22) return 790;
            if (major == 1 && minor == 21) {
                if (patch >= 10) return 775;
                if (patch >= 8) return 773;
                if (patch >= 6) return 771;
                if (patch == 5) return 770;
                if (patch == 4) return 769;
                if (patch >= 2) return 768;
                return 767;
            }
            if (major == 1 && minor == 20) {
                if (patch >= 5) return 766;
                if (patch >= 3) return 765;
                return 763;
            }
        } catch (NumberFormatException ignored) {}
        return 767;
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

    public ItemStack buildFlashSaleClockItem(boolean includeOpenHint) {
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
            if (includeOpenHint) {
                lore.add("");
                lore.add(msg("gui.click-to-open"));
                cMeta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, "OPEN_FLASHSALE");
            }
            cMeta.setLore(lore);
            addGlow(cMeta);
            clock.setItemMeta(cMeta);
        }
        return clock;
    }

    public ItemStack buildQuickSellButton() {
        ItemStack item = new ItemStack(Material.GOLD_INGOT);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(msg("gui.quick-sell-button"));
            meta.setLore(msgList("gui.quick-sell-lore"));
            meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, "OPEN_SELL_GUI");
            item.setItemMeta(meta);
        }
        return item;
    }

    public ItemStack buildHelpButton() {
        ItemStack item = new ItemStack(Material.BOOK);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(msg("gui.help-button"));
            meta.setLore(msgList("gui.help-button-lore"));
            meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, "OPEN_HELP");
            item.setItemMeta(meta);
        }
        return item;
    }

    public void tickFlashSale() {
        if (!plugin.getConfig().getBoolean("flash-sale.enabled", true)) return;

        if (System.currentTimeMillis() >= flashSaleEndTime) {
            rotateFlashSales(true);
            return;
        }

        ItemStack mainClock = buildFlashSaleClockItem(true);
        ItemStack flashClock = buildFlashSaleClockItem(false);

        for (Player player : Bukkit.getOnlinePlayers()) {
            Inventory top = player.getOpenInventory().getTopInventory();
            if (top.getHolder() instanceof ShopHolder) {
                ShopHolder holder = (ShopHolder) top.getHolder();
                if (holder.type.equals("MAIN")) {
                    top.setItem(31, mainClock);
                } else if (holder.type.equals("FLASHSALE")) {
                    top.setItem(4, flashClock);
                }
            }
        }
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
            if (cat.slot >= 0 && cat.slot < 36 && cat.slot != 31) {
                inv.setItem(cat.slot, icon);
            }
        }

        if (plugin.getConfig().getBoolean("flash-sale.enabled", true)) {
            inv.setItem(31, buildFlashSaleClockItem(true));
        }

        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta sMeta = (SkullMeta) head.getItemMeta();
        if (sMeta != null) {
            sMeta.setOwningPlayer(player);
            double bal = plugin.getEconomy() != null ? plugin.getEconomy().getBalance(player) : 0;
            sMeta.setDisplayName(color(msg("gui.wallet-title").replace("%player%", player.getName())));
            sMeta.setLore(Collections.singletonList(color(msg("gui.wallet-balance").replace("%balance%", formatMoney(bal)))));
            head.setItemMeta(sMeta);
        }
        inv.setItem(37, head);
        inv.setItem(39, buildQuickSellButton());
        inv.setItem(41, buildHelpButton());
        inv.setItem(43, createNavButton(Material.BARRIER, msg("gui.close-menu"), "CLOSE_MENU"));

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
        inv.setItem(47, buildQuickSellButton());
        inv.setItem(49, createNavButton(Material.BARRIER, msg("gui.back-main"), "BACK_MAIN"));
        inv.setItem(51, buildHelpButton());
        if (safePage + 1 < totalPages) inv.setItem(53, createNavButton(Material.ARROW, msg("gui.next-page"), "NEXT_PAGE"));
        player.openInventory(inv);
    }

    public void openFlashSaleMenu(Player player) {
        Inventory inv = Bukkit.createInventory(new ShopHolder("FLASHSALE", null, 0), 36, msg("gui.flash-sale-title"));
        fillBorder(inv, 36);
        inv.setItem(4, buildFlashSaleClockItem(false));
        populateFlashSaleSlots(player, inv);
        inv.setItem(29, buildQuickSellButton());
        inv.setItem(31, createNavButton(Material.BARRIER, msg("gui.back-main"), "BACK_MAIN"));
        inv.setItem(33, buildHelpButton());
        player.openInventory(inv);
    }

    private void populateFlashSaleSlots(Player player, Inventory inv) {
        int[] slots = {11, 12, 13, 14, 15};
        for (int s : slots) inv.setItem(s, null);
        int idx = 0;
        for (String itemId : activeFlashSales.keySet()) {
            if (idx >= slots.length) break;
            ShopItem item = allItems.get(itemId);
            if (item != null) inv.setItem(slots[idx++], buildShopDisplayItem(player, item));
        }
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
        inv.setItem(47, buildQuickSellButton());
        inv.setItem(49, createNavButton(Material.BARRIER, msg("gui.back-main"), "BACK_MAIN"));
        inv.setItem(51, buildHelpButton());
        if (safePage + 1 < totalPages) inv.setItem(53, createNavButton(Material.ARROW, msg("gui.next-page"), "NEXT_PAGE"));
        player.openInventory(inv);
    }

    public void openEditorMenu(Player player, String catId, int page, int selectedIdx) {
        ShopCategory cat = categories.get(catId);
        if (cat == null) return;
        int totalPages = Math.max(1, (int) Math.ceil((double) Math.max(1, cat.items.size()) / CONTENT_SLOTS.length));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        String catName = ChatColor.stripColor(color(currentLang.equals("en") ? cat.nameEn : cat.nameVi));
        String title = msg("gui.editor-title")
                .replace("%category%", catName)
                .replace("%page%", String.valueOf(safePage + 1))
                .replace("%total%", String.valueOf(totalPages));

        Inventory inv = Bukkit.createInventory(new EditorHolder(catId, safePage, selectedIdx), 54, title);
        fillBorder(inv, 54);

        int start = safePage * CONTENT_SLOTS.length;
        int usedOnPage = 0;
        for (int i = 0; i < CONTENT_SLOTS.length; i++) {
            int idx = start + i;
            if (idx >= cat.items.size()) break;
            usedOnPage++;
            ShopItem item = cat.items.get(idx);
            Material mat = item.material != null ? item.material : Material.BARRIER;
            ItemStack stack = new ItemStack(mat);
            ItemMeta meta = stack.getItemMeta();
            if (meta != null) {
                String dName = currentLang.equals("en") ? item.nameEn : item.nameVi;
                boolean isSelected = (idx == selectedIdx);
                meta.setDisplayName(color((isSelected ? "&a&l[✔] " : "&e") + dName));
                List<String> lore = new ArrayList<>();
                lore.add(color("&7ID: &f" + item.id));
                lore.add(color("&7Slot: &e#" + (idx + 1)));
                lore.add("");
                lore.add(msg("gui.editor-guide-1"));
                lore.add(msg("gui.editor-guide-2"));
                meta.setLore(lore);
                if (isSelected) addGlow(meta);
                meta.getPersistentDataContainer().set(itemKey, PersistentDataType.STRING, item.id);
                stack.setItemMeta(meta);
            }
            inv.setItem(CONTENT_SLOTS[i], stack);
        }

        ItemStack info = new ItemStack(usedOnPage >= 28 ? Material.REDSTONE_TORCH : Material.BOOK);
        ItemMeta im = info.getItemMeta();
        if (im != null) {
            im.setDisplayName(color(msg("gui.editor-capacity").replace("%used%", String.valueOf(usedOnPage))));
            List<String> lore = new ArrayList<>();
            if (usedOnPage >= 28) lore.add(msg("gui.editor-full-warning"));
            lore.add(msg("gui.editor-guide-1"));
            lore.add(msg("gui.editor-guide-2"));
            im.setLore(lore);
            info.setItemMeta(im);
        }
        inv.setItem(4, info);

        if (safePage > 0) inv.setItem(45, createNavButton(Material.ARROW, msg("gui.prev-page"), "EDITOR_PREV"));
        inv.setItem(49, createNavButton(Material.BARRIER, msg("gui.back-main"), "BACK_MAIN"));
        if (safePage + 1 < totalPages) inv.setItem(53, createNavButton(Material.ARROW, msg("gui.next-page"), "EDITOR_NEXT"));
        player.openInventory(inv);
    }

    public void saveCategoryItemsOrder(ShopCategory cat) {
        String basePath = "categories." + cat.id + ".items";
        plugin.getConfig().set(basePath, null);
        for (ShopItem item : cat.items) {
            String p = basePath + "." + item.id;
            plugin.getConfig().set(p + ".material", item.materialName);
            plugin.getConfig().set(p + ".buy", item.buyPrice);
            plugin.getConfig().set(p + ".sell", item.sellPrice);
            plugin.getConfig().set(p + ".name-vi", item.nameVi);
            plugin.getConfig().set(p + ".name-en", item.nameEn);
            if (item.minProtocol > 763) {
                plugin.getConfig().set(p + ".min-protocol", item.minProtocol);
            }
        }
        plugin.saveConfig();
    }

    public void rotateFlashSales(boolean announce) {
        activeFlashSales.clear();
        List<ShopItem> buyable = new ArrayList<>();
        for (ShopItem item : allItems.values()) {
            if (item.buyPrice > 0 && item.material != null) buyable.add(item);
        }
        Collections.shuffle(buyable);
        boolean preventArbitrage = plugin.getConfig().getBoolean("flash-sale.prevent-arbitrage", true);
        int targetCount = Math.max(1, Math.min(5, plugin.getConfig().getInt("flash-sale.items-count", 5)));

        for (ShopItem item : buyable) {
            if (activeFlashSales.size() >= targetCount) break;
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

        long intervalMinutes = Math.max(1, plugin.getConfig().getInt("flash-sale.interval-minutes", 60));
        flashSaleEndTime = System.currentTimeMillis() + (intervalMinutes * 60_000L);

        ItemStack mainClock = buildFlashSaleClockItem(true);
        ItemStack flashClock = buildFlashSaleClockItem(false);
        for (Player player : Bukkit.getOnlinePlayers()) {
            Inventory top = player.getOpenInventory().getTopInventory();
            if (top.getHolder() instanceof ShopHolder) {
                ShopHolder holder = (ShopHolder) top.getHolder();
                if (holder.type.equals("MAIN")) {
                    top.setItem(31, mainClock);
                } else if (holder.type.equals("FLASHSALE")) {
                    top.setItem(4, flashClock);
                    populateFlashSaleSlots(player, top);
                }
            }
        }

        if (announce && plugin.getConfig().getBoolean("flash-sale.broadcast", true)) {
            Bukkit.broadcastMessage(msg("messages.prefix") + msg("messages.flash-sale-reset"));
        }
    }

    public String getRemainingFlashSaleTime() {
        long diff = Math.max(0, flashSaleEndTime - System.currentTimeMillis());
        long totalSecs = diff / 1000;
        long hours = totalSecs / 3600;
        long mins = (totalSecs % 3600) / 60;
        long secs = totalSecs % 60;
        if (hours > 0) {
            return String.format("%02dh %02dm %02ds", hours, mins, secs);
        }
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

    public String formatMaterialName(String mat) {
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

    public static class EditorHolder implements InventoryHolder {
        public final String categoryId;
        public final int page;
        public final int selectedIndex;

        public EditorHolder(String categoryId, int page, int selectedIndex) {
            this.categoryId = categoryId;
            this.page = page;
            this.selectedIndex = selectedIndex;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }
}
