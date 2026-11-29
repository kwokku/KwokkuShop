package vn.kwokku.shop;

import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class ShopCommand implements CommandExecutor, TabCompleter {

    private final KwokkuShop plugin;

    public ShopCommand(KwokkuShop plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);
        if (cmd.equals("shop")) {
            return handleShopCommand(sender, args);
        }
        if (cmd.equals("sell")) {
            return handleSellCommand(sender, args);
        }
        return false;
    }

    private boolean handleShopCommand(CommandSender sender, String[] args) {
        if (args.length >= 1) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            switch (sub) {
                case "reload" -> {
                    if (!checkAdmin(sender)) return true;
                    plugin.reloadPlugin();
                    sender.sendMessage(plugin.getMessage("reloaded", "&aĐã tải lại cấu hình và ngôn ngữ KwokkuShop thành công!"));
                    return true;
                }
                case "lang", "language" -> {
                    if (!checkAdmin(sender)) return true;
                    if (args.length < 2) {
                        sender.sendMessage(plugin.getMessage("lang-usage",
                                        "&eNgôn ngữ hiện tại: &b%lang% &8| &eDùng: &f/shop lang <vi|en>")
                                .replace("%lang%", plugin.getCurrentLang()));
                        return true;
                    }
                    if (!plugin.setLanguage(args[1])) {
                        sender.sendMessage(plugin.getMessage("lang-invalid",
                                "&cNgôn ngữ không hợp lệ! Chỉ hỗ trợ: &evi &f(Tiếng Việt) &choặc &een &f(English)."));
                        return true;
                    }
                    sender.sendMessage(plugin.getMessage("lang-changed",
                                    "&aĐã chuyển ngôn ngữ cửa hàng sang: &e%lang%")
                            .replace("%lang%", plugin.getCurrentLang().equals("vi") ? "Tiếng Việt (vi)" : "English (en)"));
                    if (sender instanceof Player p) {
                        plugin.playSound(p, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.3f);
                    }
                    return true;
                }
                case "flashsale", "sale", "deals" -> {
                    if (args.length >= 2 && args[1].equalsIgnoreCase("reset")) {
                        if (!checkAdmin(sender)) return true;
                        plugin.getShopManager().refreshFlashSales(plugin.getConfig().getBoolean("flash-sale.broadcast", true));
                        sender.sendMessage(plugin.getMessage("flash-sale-reset",
                                "&aĐã làm mới ngay danh sách &e5 vật phẩm giảm giá &acho giờ hiện tại!"));
                        return true;
                    }
                    if (!(sender instanceof Player player)) {
                        sender.sendMessage(plugin.getMessage("player-only", "&cLệnh này chỉ dùng được trong game!"));
                        return true;
                    }
                    if (!player.hasPermission("kwokkushop.use")) {
                        player.sendMessage(plugin.getMessage("no-permission", "&cBạn không có quyền thực hiện lệnh này!"));
                        return true;
                    }
                    if (!plugin.getShopManager().isFlashSaleEnabled()) {
                        player.sendMessage(plugin.getMessage("flash-sale-disabled", "&cTính năng Giờ Vàng Giảm Giá hiện đang tắt."));
                        return true;
                    }
                    plugin.getShopManager().openFlashSaleMenu(player);
                    return true;
                }
                case "additem" -> {
                    if (!checkAdmin(sender)) return true;
                    if (!(sender instanceof Player player)) {
                        sender.sendMessage(plugin.getMessage("player-only", "&cLệnh này chỉ dùng được trong game!"));
                        return true;
                    }
                    handleAddItem(player, args);
                    return true;
                }
                case "edititem" -> {
                    if (!checkAdmin(sender)) return true;
                    handleEditItem(sender, args);
                    return true;
                }
                case "editcat" -> {
                    if (!checkAdmin(sender)) return true;
                    handleEditCategory(sender, args);
                    return true;
                }
                case "delitem", "removeitem" -> {
                    if (!checkAdmin(sender)) return true;
                    handleDeleteItem(sender, args);
                    return true;
                }
                case "editor" -> {
                    if (!checkAdmin(sender)) return true;
                    if (!(sender instanceof Player player)) {
                        sender.sendMessage(plugin.getMessage("player-only", "&cLệnh này chỉ dùng được trong game!"));
                        return true;
                    }
                    if (args.length < 2) {
                        player.sendMessage(plugin.getMessage("editor-usage", "&eCách dùng: &f/shop editor <danh_mục>"));
                        return true;
                    }
                    ShopManager.ShopCategory cat = plugin.getShopManager().getCategoryById(args[1]);
                    if (cat == null) {
                        player.sendMessage(plugin.getMessage("category-not-found", "&cKhông tìm thấy danh mục &e%cat%&c!")
                                .replace("%cat%", args[1]));
                        return true;
                    }
                    plugin.getShopManager().openEditorMenu(player, cat, 0, null);
                    return true;
                }
                default -> { }
            }
        }

        if (!(sender instanceof Player player)) {
            sender.sendMessage(plugin.getMessage("player-only", "&cLệnh này chỉ dùng được trong game!"));
            return true;
        }

        if (!player.hasPermission("kwokkushop.use")) {
            player.sendMessage(plugin.getMessage("no-permission", "&cBạn không có quyền thực hiện lệnh này!"));
            return true;
        }

        ShopManager manager = plugin.getShopManager();

        if (args.length == 0) {
            manager.openMainMenu(player);
            return true;
        }

        if (args[0].equalsIgnoreCase("search")) {
            if (args.length < 2) {
                player.sendMessage(plugin.getMessage("search-usage", "&eCách dùng: &f/shop search <từ khóa>"));
                return true;
            }
            String query = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
            List<ShopManager.ShopItem> matches = manager.searchItems(query);
            if (matches.isEmpty()) {
                player.sendMessage(plugin.getMessage("search-empty", "&cKhông tìm thấy vật phẩm nào khớp với &e%query%&c.")
                        .replace("%query%", query));
                plugin.playSound(player, Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
                return true;
            }
            manager.openSearchMenu(player, query, matches, 0);
            return true;
        }

        ShopManager.ShopCategory cat = manager.getCategoryById(args[0]);
        if (cat != null) {
            manager.openCategoryMenu(player, cat, 0);
            return true;
        }

        player.sendMessage(plugin.getMessage("shop-usage",
                "&eLệnh: &f/shop [danh_mục|flashsale|search|lang|additem|edititem|editcat|delitem|editor|reload]"));
        return true;
    }

    private void handleAddItem(Player player, String[] args) {
        if (args.length < 4) {
            player.sendMessage(plugin.getMessage("additem-usage",
                    "&eCách dùng: &f/shop additem <danh_mục> <giá_mua> <giá_bán> [trang] [ô_slot]"));
            return;
        }
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) {
            player.sendMessage(plugin.getMessage("hold-item", "&cHãy cầm vật phẩm muốn thêm trên tay chính!"));
            plugin.playSound(player, Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            return;
        }

        ShopManager manager = plugin.getShopManager();
        ShopManager.ShopCategory cat = manager.getCategoryById(args[1]);
        if (cat == null) {
            player.sendMessage(plugin.getMessage("category-not-found", "&cKhông tìm thấy danh mục &e%cat%&c!")
                    .replace("%cat%", args[1]));
            return;
        }

        double buy;
        double sell;
        try {
            buy = Double.parseDouble(args[2]);
            sell = Double.parseDouble(args[3]);
        } catch (NumberFormatException e) {
            player.sendMessage(plugin.getMessage("invalid-number", "&cGiá hoặc số ô không hợp lệ!"));
            return;
        }

        int page = -1;
        int slot = -1;
        if (args.length >= 6) {
            try {
                page = Integer.parseInt(args[4]);
                slot = Integer.parseInt(args[5]);
                if (page < 1 || !ShopManager.isValidContentSlot(slot)) {
                    player.sendMessage(plugin.getMessage("invalid-slot",
                            "&cÔ slot hợp lệ phải nằm trong khung giữa: &e10-16, 19-25, 28-34, 37-43&c!"));
                    return;
                }
            } catch (NumberFormatException e) {
                player.sendMessage(plugin.getMessage("invalid-number", "&cGiá hoặc số ô không hợp lệ!"));
                return;
            }
        }

        String createdId = manager.addItemToCategory(cat.id, hand.getType(), buy, sell, page, slot);
        player.sendMessage(plugin.getMessage("item-added",
                        "&aĐã thêm &e%mat% &8(ID: &f%id%&8) &avào danh mục &e%cat%&a!")
                .replace("%mat%", hand.getType().name())
                .replace("%id%", createdId)
                .replace("%cat%", cat.id));
        plugin.playSound(player, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.3f);
    }

    private void handleEditItem(CommandSender sender, String[] args) {
        if (args.length < 5) {
            sender.sendMessage(plugin.getMessage("edititem-usage",
                    "&eCách dùng: &f/shop edititem <danh_mục> <id_item> <buy|sell|slot|page|name-vi|name-en> <giá_trị>"));
            return;
        }
        String catId = args[1];
        String itemId = args[2];
        String field = args[3];
        String value = String.join(" ", Arrays.copyOfRange(args, 4, args.length));

        try {
            boolean ok = plugin.getShopManager().editItemInCategory(catId, itemId, field, value);
            if (!ok) {
                sender.sendMessage(plugin.getMessage("edititem-failed",
                        "&cKhông thể cập nhật! Kiểm tra lại tên danh mục, ID vật phẩm hoặc giá trị nhập vào."));
                return;
            }
            sender.sendMessage(plugin.getMessage("item-edited",
                            "&aĐã cập nhật &e%field% &acho vật phẩm &e%id% &atrong &e%cat%&a!")
                    .replace("%field%", field)
                    .replace("%id%", itemId)
                    .replace("%cat%", catId));
        } catch (NumberFormatException e) {
            sender.sendMessage(plugin.getMessage("invalid-number", "&cGiá hoặc số ô không hợp lệ!"));
        }
    }

    private void handleEditCategory(CommandSender sender, String[] args) {
        if (args.length < 4) {
            sender.sendMessage(plugin.getMessage("editcat-usage",
                    "&eCách dùng: &f/shop editcat <danh_mục> <name-vi|name-en|title-vi|title-en|slot> <giá_trị>"));
            return;
        }
        String catId = args[1];
        String field = args[2];
        String value = String.join(" ", Arrays.copyOfRange(args, 3, args.length));

        try {
            boolean ok = plugin.getShopManager().editCategory(catId, field, value);
            if (!ok) {
                sender.sendMessage(plugin.getMessage("editcat-failed",
                        "&cKhông thể sửa danh mục! Kiểm tra lại tên danh mục hoặc ô slot hợp lệ (10-16, 19-25, 28-34; trừ ô 31 nếu bật Flash Sale)."));
                return;
            }
            sender.sendMessage(plugin.getMessage("cat-edited",
                            "&aĐã cập nhật &e%field% &acho danh mục &e%cat%&a!")
                    .replace("%field%", field)
                    .replace("%cat%", catId));
        } catch (NumberFormatException e) {
            sender.sendMessage(plugin.getMessage("invalid-number", "&cGiá hoặc số ô không hợp lệ!"));
        }
    }

    private void handleDeleteItem(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(plugin.getMessage("delitem-usage", "&eCách dùng: &f/shop delitem <danh_mục> <id_item>"));
            return;
        }
        boolean ok = plugin.getShopManager().deleteItemFromCategory(args[1], args[2]);
        if (!ok) {
            sender.sendMessage(plugin.getMessage("edititem-failed",
                    "&cKhông thể cập nhật! Kiểm tra lại tên danh mục, ID vật phẩm hoặc giá trị nhập vào."));
            return;
        }
        sender.sendMessage(plugin.getMessage("item-deleted", "&aĐã xóa vật phẩm &e%id% &akhỏi danh mục &e%cat%&a.")
                .replace("%id%", args[2])
                .replace("%cat%", args[1]));
    }

    private boolean checkAdmin(CommandSender sender) {
        if (!sender.hasPermission("kwokkushop.admin")) {
            sender.sendMessage(plugin.getMessage("no-permission", "&cBạn không có quyền thực hiện lệnh này!"));
            return false;
        }
        return true;
    }

    private boolean handleSellCommand(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(plugin.getMessage("player-only", "&cLệnh này chỉ dùng được trong game!"));
            return true;
        }
        if (!player.hasPermission("kwokkushop.sell")) {
            player.sendMessage(plugin.getMessage("no-permission", "&cBạn không có quyền thực hiện lệnh này!"));
            return true;
        }

        if (args.length == 0 || args[0].equalsIgnoreCase("gui")) {
            plugin.getShopManager().openSellGui(player);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "hand" -> sellHand(player);
            case "all" -> sellAll(player);
            case "price", "worth" -> checkWorth(player);
            default -> player.sendMessage(plugin.getMessage("sell-usage", "&eSử dụng: &f/sell <gui|hand|all|price>"));
        }
        return true;
    }

    private void sellHand(Player player) {
        ShopManager manager = plugin.getShopManager();
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) {
            player.sendMessage(plugin.getMessage("nothing-to-sell", "&eKhông có vật phẩm nào có thể bán được."));
            plugin.playSound(player, Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            return;
        }

        if (manager.isBlockedSpecialItem(hand)) {
            player.sendMessage(plugin.getMessage("protected-item", "&cVật phẩm đặc biệt (đổi tên, phù phép, có lore hoặc Shulker còn đồ) được bảo vệ!"));
            plugin.playSound(player, Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            return;
        }

        if (!manager.isSellableItem(hand)) {
            player.sendMessage(plugin.getMessage("nothing-to-sell", "&eKhông có vật phẩm nào có thể bán được."));
            plugin.playSound(player, Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            return;
        }

        int amount = hand.getAmount();
        double price = manager.getSellPrice(hand.getType()) * amount;
        String itemName = manager.getReadableMaterialName(hand.getType());

        player.getInventory().setItemInMainHand(null);
        plugin.getEconomy().depositPlayer(player, price);

        String msg = plugin.getMessage("sold-item", "&aĐã bán &e%amount%x %item% &anhận được &e%price%&a.")
                .replace("%amount%", String.valueOf(amount))
                .replace("%item%", itemName)
                .replace("%price%", plugin.formatMoney(price));
        player.sendMessage(msg);
        plugin.playSound(player, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.3f);
    }

    private void sellAll(Player player) {
        ShopManager manager = plugin.getShopManager();
        ItemStack[] contents = player.getInventory().getStorageContents();
        int totalAmount = 0;
        double totalMoney = 0.0;

        for (int i = 0; i < contents.length; i++) {
            ItemStack stack = contents[i];
            if (stack == null || stack.getType().isAir()) continue;
            if (!manager.isSellableItem(stack)) continue;

            totalAmount += stack.getAmount();
            totalMoney += manager.getSellPrice(stack.getType()) * stack.getAmount();
            contents[i] = null;
        }

        if (totalAmount <= 0) {
            player.sendMessage(plugin.getMessage("nothing-to-sell", "&eKhông có vật phẩm nào có thể bán được."));
            plugin.playSound(player, Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            return;
        }

        player.getInventory().setStorageContents(contents);
        plugin.getEconomy().depositPlayer(player, totalMoney);

        String msg = plugin.getMessage("sold-summary", "&aĐã bán tổng cộng &e%amount% vật phẩm &anhận được &e%price%&a!")
                .replace("%amount%", String.valueOf(totalAmount))
                .replace("%price%", plugin.formatMoney(totalMoney));
        player.sendMessage(msg);
        plugin.playSound(player, Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f);
    }

    private void checkWorth(Player player) {
        ShopManager manager = plugin.getShopManager();
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) {
            player.sendMessage(plugin.getMessage("hold-item-price", "&eHãy cầm một vật phẩm trên tay để kiểm tra giá."));
            return;
        }

        double sellUnit = manager.getSellPrice(hand.getType());
        ShopManager.ShopItem shopItem = manager.getShopItem(hand.getType());
        double buyUnit = shopItem != null ? manager.getEffectiveBuyPrice(shopItem) : -1.0;
        String name = manager.getReadableMaterialName(hand.getType());

        if (sellUnit <= 0 && buyUnit <= 0) {
            player.sendMessage(plugin.getMessage("price-not-listed", "&cVật phẩm &f%item% &ckhông có trong bảng giá cửa hàng.")
                    .replace("%item%", name));
            return;
        }

        player.sendMessage(plugin.getMessage("price-header", "&fBảng giá của &b%item%&f:")
                .replace("%item%", name));
        if (buyUnit > 0) {
            player.sendMessage(plugin.color(plugin.tr("messages.price-buy-line", "  &7• Giá mua: &a%price% &8/ 1 cái")
                    .replace("%price%", plugin.formatMoney(buyUnit))));
        }
        if (sellUnit > 0) {
            player.sendMessage(plugin.color(plugin.tr("messages.price-sell-line",
                            "  &7• Giá bán: &e%price% &8/ 1 cái &7(Trên tay %amount%x: &e%total%&7)")
                    .replace("%price%", plugin.formatMoney(sellUnit))
                    .replace("%amount%", String.valueOf(hand.getAmount()))
                    .replace("%total%", plugin.formatMoney(sellUnit * hand.getAmount()))));
        }
        plugin.playSound(player, Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);
        ShopManager manager = plugin.getShopManager();

        if (cmd.equals("shop")) {
            if (args.length == 1) {
                List<String> options = new ArrayList<>();
                options.add("search");
                options.add("flashsale");
                for (ShopManager.ShopCategory cat : manager.getCategories()) {
                    options.add(cat.id);
                }
                if (sender.hasPermission("kwokkushop.admin")) {
                    options.addAll(Arrays.asList("lang", "additem", "edititem", "editcat", "delitem", "editor", "reload"));
                }
                return filterPrefix(options, args[0]);
            }

            if (args.length == 2 && sender.hasPermission("kwokkushop.admin")) {
                String sub = args[0].toLowerCase(Locale.ROOT);
                if (sub.equals("flashsale") || sub.equals("sale") || sub.equals("deals")) {
                    return filterPrefix(Collections.singletonList("reset"), args[1]);
                }
                if (sub.equals("lang") || sub.equals("language")) {
                    return filterPrefix(Arrays.asList("vi", "en"), args[1]);
                }
                if (sub.equals("additem") || sub.equals("edititem") || sub.equals("editcat")
                        || sub.equals("delitem") || sub.equals("editor")) {
                    List<String> cats = new ArrayList<>();
                    for (ShopManager.ShopCategory cat : manager.getCategories()) {
                        cats.add(cat.id);
                    }
                    return filterPrefix(cats, args[1]);
                }
            }

            if (args.length == 3 && sender.hasPermission("kwokkushop.admin")) {
                String sub = args[0].toLowerCase(Locale.ROOT);
                if (sub.equals("editcat")) {
                    return filterPrefix(Arrays.asList("name-vi", "name-en", "title-vi", "title-en", "slot"), args[2]);
                }
                if (sub.equals("edititem") || sub.equals("delitem")) {
                    ShopManager.ShopCategory cat = manager.getCategoryById(args[1]);
                    if (cat != null) {
                        List<String> ids = new ArrayList<>();
                        for (ShopManager.ShopItem it : cat.items) {
                            ids.add(it.id);
                        }
                        return filterPrefix(ids, args[2]);
                    }
                }
                if (sub.equals("additem")) {
                    return filterPrefix(Arrays.asList("100", "50", "10", "-1"), args[2]);
                }
            }

            if (args.length == 4 && sender.hasPermission("kwokkushop.admin")) {
                String sub = args[0].toLowerCase(Locale.ROOT);
                if (sub.equals("editcat") && args[2].equalsIgnoreCase("slot")) {
                    List<String> slots = new ArrayList<>();
                    for (int s : ShopManager.MAIN_CATEGORY_SLOTS) {
                        if (manager.isValidMainCategorySlot(s)) {
                            slots.add(String.valueOf(s));
                        }
                    }
                    return filterPrefix(slots, args[3]);
                }
                if (sub.equals("edititem")) {
                    return filterPrefix(Arrays.asList("buy", "sell", "slot", "page", "name-vi", "name-en"), args[3]);
                }
                if (sub.equals("additem")) {
                    return filterPrefix(Arrays.asList("30", "15", "5", "-1"), args[3]);
                }
            }

            if (args.length == 5 && sender.hasPermission("kwokkushop.admin") && args[0].equalsIgnoreCase("edititem")) {
                if (args[3].equalsIgnoreCase("slot")) {
                    List<String> slots = new ArrayList<>();
                    slots.add("-1");
                    for (int s : ShopManager.CONTENT_SLOTS_6ROWS) {
                        slots.add(String.valueOf(s));
                    }
                    return filterPrefix(slots, args[4]);
                }
                if (args[3].equalsIgnoreCase("page")) {
                    return filterPrefix(Arrays.asList("1", "2", "3"), args[4]);
                }
            }
        }

        if (cmd.equals("sell") && args.length == 1) {
            return filterPrefix(Arrays.asList("gui", "hand", "all", "price"), args[0]);
        }

        return Collections.emptyList();
    }

    private List<String> filterPrefix(List<String> candidates, String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        List<String> result = new ArrayList<>();
        for (String c : candidates) {
            if (c.toLowerCase(Locale.ROOT).startsWith(lower)) {
                result.add(c);
            }
        }
        return result;
    }
}
