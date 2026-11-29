package vn.kwokku.shop;

import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class ShopCommand implements CommandExecutor, TabCompleter {

    private final KwokkuShop plugin;
    private final ShopManager shopManager;

    public ShopCommand(KwokkuShop plugin, ShopManager shopManager) {
        this.plugin = plugin;
        this.shopManager = shopManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmdName = command.getName().toLowerCase();

        if (cmdName.equals("shop")) {
            if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
                if (!sender.hasPermission("kwokkushop.admin")) {
                    sender.sendMessage(plugin.msg("no-permission"));
                    return true;
                }
                plugin.reloadConfig();
                shopManager.loadConfigData();
                sender.sendMessage(plugin.msg("reloaded"));
                return true;
            }

            if (!(sender instanceof Player player)) {
                sender.sendMessage(plugin.msg("player-only"));
                return true;
            }
            if (!player.hasPermission("kwokkushop.use")) {
                player.sendMessage(plugin.msg("no-permission"));
                return true;
            }
            shopManager.openMainMenu(player);
            return true;
        }

        if (cmdName.equals("sell")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(plugin.msg("player-only"));
                return true;
            }
            if (!player.hasPermission("kwokkushop.sell")) {
                player.sendMessage(plugin.msg("no-permission"));
                return true;
            }

            String sub = (args.length == 0) ? "gui" : args[0].toLowerCase();
            switch (sub) {
                case "hand" -> sellHand(player);
                case "all" -> sellAll(player);
                case "gui" -> shopManager.openSellMenu(player);
                default -> player.sendMessage(plugin.color("&eSử dụng: &f/sell <hand|all|gui>"));
            }
            return true;
        }

        return false;
    }

    private void sellHand(Player player) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        double unitPrice = shopManager.getSellPrice(hand);
        if (unitPrice <= 0.0) {
            player.sendMessage(plugin.msg("nothing-to-sell"));
            return;
        }

        int amount = hand.getAmount();
        double total = unitPrice * amount;
        String itemName = formatMaterialName(hand.getType());

        player.getInventory().setItemInMainHand(null);
        plugin.getEconomy().depositPlayer(player, total);

        String message = plugin.msg("sold-item")
                .replace("%amount%", String.valueOf(amount))
                .replace("%item%", itemName)
                .replace("%price%", plugin.formatMoney(total));
        player.sendMessage(message);
    }

    private void sellAll(Player player) {
        PlayerInventory inv = player.getInventory();
        int totalAmount = 0;
        double totalMoney = 0.0;

        for (int slot = 0; slot < 36; slot++) {
            ItemStack item = inv.getItem(slot);
            double unitPrice = shopManager.getSellPrice(item);
            if (unitPrice > 0.0) {
                int amt = item.getAmount();
                totalAmount += amt;
                totalMoney += unitPrice * amt;
                inv.setItem(slot, null);
            }
        }

        if (totalAmount == 0) {
            player.sendMessage(plugin.msg("nothing-to-sell"));
            return;
        }

        plugin.getEconomy().depositPlayer(player, totalMoney);
        String message = plugin.msg("sold-summary")
                .replace("%amount%", String.valueOf(totalAmount))
                .replace("%price%", plugin.formatMoney(totalMoney));
        player.sendMessage(message);
    }

    public static String formatMaterialName(Material mat) {
        String[] parts = mat.name().toLowerCase().split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (!p.isEmpty()) {
                sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1)).append(' ');
            }
        }
        return sb.toString().trim();
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            if (command.getName().equalsIgnoreCase("shop") && sender.hasPermission("kwokkushop.admin")) {
                return Collections.singletonList("reload");
            }
            if (command.getName().equalsIgnoreCase("sell")) {
                List<String> opts = Arrays.asList("hand", "all", "gui");
                List<String> res = new ArrayList<>();
                for (String o : opts) {
                    if (o.startsWith(args[0].toLowerCase())) res.add(o);
                }
                return res;
            }
        }
        return Collections.emptyList();
    }
}
