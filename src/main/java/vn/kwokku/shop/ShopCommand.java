package vn.kwokku.shop;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.*;

public class ShopCommand implements CommandExecutor, TabCompleter {

    private final KwokkuShop plugin;
    private final ShopManager manager;
    private final SellCommand sellCommand;

    public ShopCommand(KwokkuShop plugin, ShopManager manager, SellCommand sellCommand) {
        this.plugin = plugin;
        this.manager = manager;
        this.sellCommand = sellCommand;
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

        String sub = args[0].toLowerCase(Locale.ROOT);

        if (sub.equals("help")) {
            manager.sendHelpMessage(sender);
            return true;
        }

        if (sub.equals("history")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(manager.msg("messages.only-player"));
                return true;
            }
            manager.sendHistoryMessage((Player) sender);
            return true;
        }

        if (sub.equals("search") && args.length >= 2) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(manager.msg("messages.only-player"));
                return true;
            }
            String keyword = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
            manager.openSearchMenu((Player) sender, keyword, 0);
            return true;
        }

        if (sub.equals("flashsale")) {
            if (args.length >= 2 && args[1].equalsIgnoreCase("reset")) {
                if (!sender.hasPermission("kwokkushop.admin")) {
                    sender.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.no-permission"));
                    return true;
                }
                manager.rotateFlashSales(true);
                return true;
            }
            if (!(sender instanceof Player)) {
                sender.sendMessage(manager.msg("messages.only-player"));
                return true;
            }
            manager.openFlashSaleMenu((Player) sender);
            return true;
        }

        if (sub.equals("reload")) {
            if (!checkAdmin(sender)) return true;
            plugin.reloadConfig();
            manager.loadAll();
            sender.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.reloaded"));

            List<String> warnings = manager.validateConfig();
            if (warnings.isEmpty()) {
                sender.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.config-check-ok"));
            } else {
                sender.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.config-check-warn").replace("%count%", String.valueOf(warnings.size())));
                for (String w : warnings) {
                    sender.sendMessage(manager.color("&c  ▪ " + w));
                }
            }
            return true;
        }

        if (sub.equals("lang") && args.length >= 2) {
            if (!checkAdmin(sender)) return true;
            String lang = args[1].equalsIgnoreCase("en") ? "en" : "vi";
            plugin.getConfig().set("language", lang);
            plugin.saveConfig();
            manager.loadLanguageFile(lang);

            sellCommand.safeCloseAllSellGuis();
            for (Player p : Bukkit.getOnlinePlayers()) {
                InventoryHolder holder = p.getOpenInventory().getTopInventory().getHolder();
                if (holder instanceof ShopManager.ShopHolder || holder instanceof ShopManager.EditorHolder) {
                    p.closeInventory();
                    p.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.lang-reopen-notice"));
                }
            }
            sender.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.lang-changed"));
            return true;
        }

        if (sub.equals("editor") && args.length >= 2) {
            if (!checkAdmin(sender)) return true;
            if (!(sender instanceof Player)) {
                sender.sendMessage(manager.msg("messages.only-player"));
                return true;
            }
            String catId = args[1];
            if (!manager.getCategories().containsKey(catId)) {
                sender.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.category-not-found").replace("%category%", catId));
                return true;
            }
            manager.openEditorMenu((Player) sender, catId, 0, -1);
            return true;
        }

        if (sub.equals("seticon") && args.length >= 2) {
            if (!checkAdmin(sender)) return true;
            if (!(sender instanceof Player)) {
                sender.sendMessage(manager.msg("messages.only-player"));
                return true;
            }
            Player player = (Player) sender;
            String catId = args[1];
            if (!manager.getCategories().containsKey(catId)) {
                player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.category-not-found").replace("%category%", catId));
                return true;
            }
            ItemStack hand = player.getInventory().getItemInMainHand();
            if (hand.getType() == Material.AIR) {
                player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.hold-item-first"));
                return true;
            }
            String iconName = hand.getType().name();
            plugin.getConfig().set("categories." + catId + ".icon", iconName);
            plugin.saveConfig();
            manager.loadAll();
            player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.cat-icon-updated")
                    .replace("%category%", catId)
                    .replace("%icon%", iconName));
            return true;
        }

        if (sub.equals("cloneitem") && args.length >= 3) {
            if (!checkAdmin(sender)) return true;
            String sourceId = args[1];
            String targetId = args[2].toLowerCase(Locale.ROOT);
            ShopManager.ShopItem src = manager.getAllItems().get(sourceId);
            if (src == null) {
                sender.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.item-not-found").replace("%item%", sourceId));
                return true;
            }
            if (manager.getAllItems().containsKey(targetId)) {
                sender.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.item-already-exists").replace("%item%", targetId));
                return true;
            }
            String p = "categories." + src.categoryId + ".items." + targetId;
            plugin.getConfig().set(p + ".material", src.materialName);
            plugin.getConfig().set(p + ".buy", src.buyPrice);
            plugin.getConfig().set(p + ".sell", src.sellPrice);
            plugin.getConfig().set(p + ".name-vi", src.nameVi);
            plugin.getConfig().set(p + ".name-en", src.nameEn);
            if (src.minProtocol > 763) {
                plugin.getConfig().set(p + ".min-protocol", src.minProtocol);
            }
            plugin.saveConfig();
            manager.loadAll();
            sender.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.item-cloned")
                    .replace("%source%", sourceId)
                    .replace("%target%", targetId));
            return true;
        }

        if (sub.equals("additem") && args.length >= 4) {
            if (!checkAdmin(sender)) return true;
            if (!(sender instanceof Player)) {
                sender.sendMessage(manager.msg("messages.only-player"));
                return true;
            }
            Player player = (Player) sender;
            ItemStack hand = player.getInventory().getItemInMainHand();
            if (hand.getType() == Material.AIR) {
                player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.hold-item-first"));
                return true;
            }
            String catId = args[1];
            if (!manager.getCategories().containsKey(catId)) {
                player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.category-not-found").replace("%category%", catId));
                return true;
            }
            double buy, sell;
            try {
                buy = Double.parseDouble(args[2]);
                sell = Double.parseDouble(args[3]);
            } catch (NumberFormatException e) {
                player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.invalid-number"));
                return true;
            }
            String matName = hand.getType().name();
            String itemId = matName.toLowerCase(Locale.ROOT);
            int suffix = 1;
            while (manager.getAllItems().containsKey(itemId)) {
                itemId = matName.toLowerCase(Locale.ROOT) + "_" + (suffix++);
            }
            String customName = args.length >= 5
                    ? String.join(" ", Arrays.copyOfRange(args, 4, args.length))
                    : manager.formatMaterialName(matName);

            String p = "categories." + catId + ".items." + itemId;
            plugin.getConfig().set(p + ".material", matName);
            plugin.getConfig().set(p + ".buy", buy);
            plugin.getConfig().set(p + ".sell", sell);
            plugin.getConfig().set(p + ".name-vi", customName);
            plugin.getConfig().set(p + ".name-en", customName);
            plugin.saveConfig();
            manager.loadAll();

            player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.item-added")
                    .replace("%item%", itemId)
                    .replace("%category%", catId));
            return true;
        }

        if (sub.equals("edititem") && args.length >= 4) {
            if (!checkAdmin(sender)) return true;
            String itemId = args[1];
            ShopManager.ShopItem item = manager.getAllItems().get(itemId);
            if (item == null) {
                sender.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.item-not-found").replace("%item%", itemId));
                return true;
            }
            String field = args[2].toLowerCase(Locale.ROOT);
            String val = String.join(" ", Arrays.copyOfRange(args, 3, args.length));
            String p = "categories." + item.categoryId + ".items." + item.id;

            if (field.equals("buy") || field.equals("sell")) {
                try {
                    plugin.getConfig().set(p + "." + field, Double.parseDouble(val));
                } catch (NumberFormatException e) {
                    sender.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.invalid-number"));
                    return true;
                }
            } else if (field.equals("name_vi")) {
                plugin.getConfig().set(p + ".name-vi", val);
            } else if (field.equals("name_en")) {
                plugin.getConfig().set(p + ".name-en", val);
            } else {
                manager.sendHelpMessage(sender);
                return true;
            }
            plugin.saveConfig();
            manager.loadAll();
            sender.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.item-edited").replace("%item%", itemId));
            return true;
        }

        if (sub.equals("delitem") && args.length >= 2) {
            if (!checkAdmin(sender)) return true;
            String itemId = args[1];
            ShopManager.ShopItem item = manager.getAllItems().get(itemId);
            if (item == null) {
                sender.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.item-not-found").replace("%item%", itemId));
                return true;
            }
            plugin.getConfig().set("categories." + item.categoryId + ".items." + item.id, null);
            plugin.saveConfig();
            manager.loadAll();
            sender.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.item-deleted").replace("%item%", itemId));
            return true;
        }

        if (sub.equals("editcat") && args.length >= 4) {
            if (!checkAdmin(sender)) return true;
            String catId = args[1];
            if (!manager.getCategories().containsKey(catId)) {
                sender.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.category-not-found").replace("%category%", catId));
                return true;
            }
            String field = args[2].toLowerCase(Locale.ROOT);
            String val = String.join(" ", Arrays.copyOfRange(args, 3, args.length));
            String p = "categories." + catId;

            if (field.equals("slot")) {
                try {
                    int slot = Integer.parseInt(val);
                    if (slot == 31 || slot >= 36) {
                        sender.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.slot-31-reserved"));
                        return true;
                    }
                    plugin.getConfig().set(p + ".slot", slot);
                } catch (NumberFormatException e) {
                    sender.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.invalid-number"));
                    return true;
                }
            } else if (field.equals("name_vi")) {
                plugin.getConfig().set(p + ".name-vi", val);
            } else if (field.equals("name_en")) {
                plugin.getConfig().set(p + ".name-en", val);
            } else {
                manager.sendHelpMessage(sender);
                return true;
            }
            plugin.saveConfig();
            manager.loadAll();
            sender.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.cat-edited").replace("%category%", catId));
            return true;
        }

        manager.sendHelpMessage(sender);
        return true;
    }

    private boolean checkAdmin(CommandSender sender) {
        if (!sender.hasPermission("kwokkushop.admin")) {
            sender.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.no-permission"));
            return false;
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        boolean isAdmin = sender.hasPermission("kwokkushop.admin");
        if (args.length == 1) {
            List<String> list = new ArrayList<>(Arrays.asList("help", "history", "search", "flashsale"));
            if (isAdmin) {
                list.addAll(Arrays.asList("lang", "reload", "additem", "cloneitem", "edititem", "delitem", "seticon", "editcat", "editor"));
            }
            return filterPrefix(list, args[0]);
        }
        if (!isAdmin) return Collections.emptyList();

        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2) {
            if (sub.equals("lang")) return filterPrefix(Arrays.asList("vi", "en"), args[1]);
            if (sub.equals("flashsale")) return filterPrefix(Collections.singletonList("reset"), args[1]);
            if (sub.equals("additem") || sub.equals("editcat") || sub.equals("editor") || sub.equals("seticon")) {
                return filterPrefix(new ArrayList<>(manager.getCategories().keySet()), args[1]);
            }
            if (sub.equals("edititem") || sub.equals("delitem") || sub.equals("cloneitem")) {
                return filterPrefix(new ArrayList<>(manager.getAllItems().keySet()), args[1]);
            }
        }
        if (args.length == 3) {
            if (sub.equals("edititem")) return filterPrefix(Arrays.asList("buy", "sell", "name_vi", "name_en"), args[2]);
            if (sub.equals("editcat")) return filterPrefix(Arrays.asList("slot", "name_vi", "name_en"), args[2]);
        }
        return Collections.emptyList();
    }

    private List<String> filterPrefix(List<String> options, String prefix) {
        String p = prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String opt : options) {
            if (opt.toLowerCase(Locale.ROOT).startsWith(p)) out.add(opt);
        }
        return out;
    }
}
