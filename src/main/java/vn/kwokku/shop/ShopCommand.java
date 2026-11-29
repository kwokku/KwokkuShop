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
        if (args.length >= 1 && args[0].equalsIgnoreCase("reload")) {
            if (!sender.hasPermission("kwokkushop.admin")) {
                sender.sendMessage(plugin.getMessage("no-permission", "&cBạn không có quyền thực hiện lệnh này!"));
                return true;
            }
            plugin.reloadPlugin();
            sender.sendMessage(plugin.getMessage("reloaded", "&aĐã tải lại cấu hình KwokkuShop thành công!"));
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

        ShopManager manager = plugin.getShopManager();

        if (args.length == 0) {
            manager.openMainMenu(player);
            return true;
        }

        if (args[0].equalsIgnoreCase("search")) {
            if (args.length < 2) {
                player.sendMessage(plugin.getPrefix() + plugin.color("&eCách dùng: &f/shop search <tên vật phẩm>"));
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

        player.sendMessage(plugin.getPrefix() + plugin.color("&eCách dùng: &f/shop [danh_mục|search <từ khóa>|reload]"));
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
            default -> player.sendMessage(plugin.getPrefix() + plugin.color("&eSử dụng: &f/sell <gui|hand|all|price>"));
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
            player.sendMessage(plugin.getMessage("protected-item", "&cVật phẩm đã đổi tên hoặc phù phép được bảo vệ khỏi bán nhanh!"));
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
            player.sendMessage(plugin.getPrefix() + plugin.color("&eHãy cầm một vật phẩm trên tay để kiểm tra giá."));
            return;
        }

        double sellUnit = manager.getSellPrice(hand.getType());
        ShopManager.ShopItem shopItem = manager.getShopItem(hand.getType());
        double buyUnit = shopItem != null ? shopItem.buyPrice : -1.0;
        String name = manager.getReadableMaterialName(hand.getType());

        if (sellUnit <= 0 && buyUnit <= 0) {
            player.sendMessage(plugin.getPrefix() + plugin.color("&cVật phẩm &f" + name + " &ckhông có trong bảng giá cửa hàng."));
            return;
        }

        player.sendMessage(plugin.getPrefix() + plugin.color("&fBảng giá của &b" + name + "&f:"));
        if (buyUnit > 0) {
            player.sendMessage(plugin.color("  &7• Giá mua: &a" + plugin.formatMoney(buyUnit) + " &8/ 1 cái"));
        }
        if (sellUnit > 0) {
            player.sendMessage(plugin.color("  &7• Giá bán: &e" + plugin.formatMoney(sellUnit)
                    + " &8/ 1 cái &7(Cả stack trên tay " + hand.getAmount() + "x: &e"
                    + plugin.formatMoney(sellUnit * hand.getAmount()) + "&7)"));
        }
        plugin.playSound(player, Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);
        if (cmd.equals("shop") && args.length == 1) {
            List<String> options = new ArrayList<>();
            options.add("search");
            if (sender.hasPermission("kwokkushop.admin")) {
                options.add("reload");
            }
            for (ShopManager.ShopCategory cat : plugin.getShopManager().getCategories()) {
                options.add(cat.id);
            }
            return filterPrefix(options, args[0]);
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
