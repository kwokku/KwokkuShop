package vn.kwokku.shop;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class ShopCommand implements CommandExecutor, TabCompleter {

    private final KwokkuShop plugin;
    private final ShopManager manager;

    public ShopCommand(KwokkuShop plugin, ShopManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(manager.msg("messages.only-player"));
                return true;
            }
            manager.openMainMenu((Player) sender);
            return true;
        }

        String sub = args[0].toLowerCase();
        if (sub.equals("reload")) {
            if (!sender.hasPermission("kwokkushop.admin")) {
                sender.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.no-permission"));
                return true;
            }
            plugin.reloadConfig();
            manager.loadAll();
            sender.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.reloaded"));
            return true;
        }

        if (sub.equals("lang") && args.length >= 2) {
            if (!sender.hasPermission("kwokkushop.admin")) {
                sender.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.no-permission"));
                return true;
            }
            String lang = args[1].equalsIgnoreCase("en") ? "en" : "vi";
            plugin.getConfig().set("language", lang);
            plugin.saveConfig();
            manager.loadLanguageFile(lang);
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getOpenInventory().getTopInventory().getHolder() instanceof ShopManager.ShopHolder) {
                    p.closeInventory();
                }
            }
            sender.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.lang-changed"));
            return true;
        }

        if (sub.equals("flashsale")) {
            if (args.length >= 2 && args[1].equalsIgnoreCase("reset")) {
                if (!sender.hasPermission("kwokkushop.admin")) {
                    sender.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.no-permission"));
                    return true;
                }
                manager.rotateFlashSales();
                Bukkit.broadcastMessage(manager.msg("messages.prefix") + manager.msg("messages.flash-sale-reset"));
                return true;
            }
            if (sender instanceof Player) {
                manager.openFlashSaleMenu((Player) sender);
            }
            return true;
        }

        if (sub.equals("search") && args.length >= 2 && sender instanceof Player) {
            String keyword = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
            manager.openSearchMenu((Player) sender, keyword, 0);
            return true;
        }

        if (sender instanceof Player) {
            manager.openMainMenu((Player) sender);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return Arrays.asList("search", "flashsale", "lang", "reload");
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("lang")) {
            return Arrays.asList("vi", "en");
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("flashsale")) {
            return Collections.singletonList("reset");
        }
        return Collections.emptyList();
    }
}
