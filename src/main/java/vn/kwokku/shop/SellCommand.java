package vn.kwokku.shop;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.ShulkerBox;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class SellCommand implements CommandExecutor, TabCompleter, Listener {

    private final KwokkuShop plugin;
    private final ShopManager manager;

    public SellCommand(KwokkuShop plugin, ShopManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(manager.msg("messages.only-player"));
            return true;
        }
        Player player = (Player) sender;
        if (args.length == 0 || args[0].equalsIgnoreCase("gui")) {
            openSellGui(player);
            return true;
        }

        String sub = args[0].toLowerCase();
        if (sub.equals("hand")) {
            ItemStack hand = player.getInventory().getItemInMainHand();
            if (!isSellable(hand)) {
                player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.no-item-to-sell"));
                return true;
            }
            ShopManager.ShopItem si = manager.findSellableByMaterial(hand.getType());
            if (si == null) {
                player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.no-item-to-sell"));
                return true;
            }
            int amt = hand.getAmount();
            double total = manager.getEffectiveSellPrice(si) * amt;
            player.getInventory().setItemInMainHand(null);
            plugin.getEconomy().depositPlayer(player, total);
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.3f);
            String name = manager.color(manager.getCurrentLang().equals("en") ? si.nameEn : si.nameVi);
            player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.sold-success")
                    .replace("%amount%", String.valueOf(amt))
                    .replace("%item%", name)
                    .replace("%price%", manager.formatMoney(total)));
            return true;
        }

        if (sub.equals("all")) {
            double total = 0;
            int count = 0;
            ItemStack[] contents = player.getInventory().getStorageContents();
            for (int i = 0; i < contents.length; i++) {
                ItemStack is = contents[i];
                if (!isSellable(is)) continue;
                ShopManager.ShopItem si = manager.findSellableByMaterial(is.getType());
                if (si == null) continue;
                double price = manager.getEffectiveSellPrice(si);
                if (price <= 0) continue;
                total += price * is.getAmount();
                count += is.getAmount();
                contents[i] = null;
            }
            if (count <= 0) {
                player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.no-item-to-sell"));
                return true;
            }
            player.getInventory().setStorageContents(contents);
            plugin.getEconomy().depositPlayer(player, total);
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.4f);
            player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.sell-gui-total")
                    .replace("%price%", manager.formatMoney(total)));
            return true;
        }

        if (sub.equals("price")) {
            ItemStack hand = player.getInventory().getItemInMainHand();
            ShopManager.ShopItem si = hand.getType() != Material.AIR ? manager.findSellableByMaterial(hand.getType()) : null;
            if (si == null || manager.getEffectiveSellPrice(si) <= 0) {
                player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.sell-price-none"));
                return true;
            }
            String name = manager.color(manager.getCurrentLang().equals("en") ? si.nameEn : si.nameVi);
            player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.sell-price-info")
                    .replace("%item%", name)
                    .replace("%price%", manager.formatMoney(manager.getEffectiveSellPrice(si))));
            return true;
        }

        openSellGui(player);
        return true;
    }

    private void openSellGui(Player player) {
        Inventory inv = Bukkit.createInventory(new SellHolder(), 54, manager.msg("gui.sell-gui-title"));
        ItemStack pane = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta pm = pane.getItemMeta();
        if (pm != null) {
            pm.setDisplayName(" ");
            pane.setItemMeta(pm);
        }
        for (int i = 45; i < 54; i++) inv.setItem(i, pane);
        inv.setItem(48, manager.createNavButton(Material.LIME_CONCRETE, manager.msg("gui.sell-confirm-btn"), "SELL_CONFIRM"));
        inv.setItem(50, manager.createNavButton(Material.RED_CONCRETE, manager.msg("gui.sell-cancel-btn"), "SELL_CANCEL"));
        player.openInventory(inv);
    }

    @EventHandler
    public void onSellClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof SellHolder)) return;
        if (event.getRawSlot() >= 45 && event.getRawSlot() < 54) {
            event.setCancelled(true);
            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || !clicked.hasItemMeta()) return;
            String action = clicked.getItemMeta().getPersistentDataContainer().get(manager.getActionKey(), PersistentDataType.STRING);
            if (action == null) return;
            Player player = (Player) event.getWhoClicked();
            if (action.equals("SELL_CONFIRM")) {
                processSellInventory(player, event.getInventory());
                player.closeInventory();
            } else if (action.equals("SELL_CANCEL")) {
                returnItems(player, event.getInventory());
                player.closeInventory();
            }
        }
    }

    @EventHandler
    public void onSellClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof SellHolder)) return;
        Player player = (Player) event.getPlayer();
        if (plugin.getConfig().getBoolean("sell-gui.sell-on-close", false)) {
            processSellInventory(player, event.getInventory());
        } else {
            returnItems(player, event.getInventory());
        }
    }

    private void processSellInventory(Player player, Inventory inv) {
        double total = 0;
        for (int i = 0; i < 45; i++) {
            ItemStack is = inv.getItem(i);
            if (is == null || is.getType() == Material.AIR) continue;
            ShopManager.ShopItem si = isSellable(is) ? manager.findSellableByMaterial(is.getType()) : null;
            if (si != null && manager.getEffectiveSellPrice(si) > 0) {
                total += manager.getEffectiveSellPrice(si) * is.getAmount();
                inv.setItem(i, null);
            } else {
                inv.setItem(i, null);
                player.getInventory().addItem(is).values()
                        .forEach(left -> player.getWorld().dropItemNaturally(player.getLocation(), left));
            }
        }
        if (total > 0) {
            plugin.getEconomy().depositPlayer(player, total);
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.4f);
            player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.sell-gui-total")
                    .replace("%price%", manager.formatMoney(total)));
        } else {
            player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.sell-gui-empty"));
        }
    }

    private void returnItems(Player player, Inventory inv) {
        for (int i = 0; i < 45; i++) {
            ItemStack is = inv.getItem(i);
            if (is == null || is.getType() == Material.AIR) continue;
            inv.setItem(i, null);
            player.getInventory().addItem(is).values()
                    .forEach(left -> player.getWorld().dropItemNaturally(player.getLocation(), left));
        }
    }

    private boolean isSellable(ItemStack is) {
        if (is == null || is.getType() == Material.AIR) return false;
        if (is.hasItemMeta()) {
            ItemMeta meta = is.getItemMeta();
            if (plugin.getConfig().getBoolean("sell-gui.ignore-renamed-or-enchanted", true)) {
                if (meta.hasDisplayName() || meta.hasEnchants()) return false;
            }
            if (plugin.getConfig().getBoolean("sell-gui.ignore-custom-lore", true) && meta.hasLore()) {
                return false;
            }
            if (plugin.getConfig().getBoolean("sell-gui.ignore-non-empty-shulker", true) && meta instanceof BlockStateMeta) {
                BlockStateMeta bsm = (BlockStateMeta) meta;
                if (bsm.getBlockState() instanceof ShulkerBox) {
                    ShulkerBox box = (ShulkerBox) bsm.getBlockState();
                    for (ItemStack content : box.getInventory().getContents()) {
                        if (content != null && content.getType() != Material.AIR) return false;
                    }
                }
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) return Arrays.asList("gui", "hand", "all", "price");
        return Collections.emptyList();
    }

    private static class SellHolder implements InventoryHolder {
        @Override
        public Inventory getInventory() { return null; }
    }
}
