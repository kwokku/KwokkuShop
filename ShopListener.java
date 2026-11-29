package vn.kwokku.shop;

import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;

public class ShopListener implements Listener {

    private final KwokkuShop plugin;
    private final ShopManager shopManager;

    public ShopListener(KwokkuShop plugin, ShopManager shopManager) {
        this.plugin = plugin;
        this.shopManager = shopManager;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        Inventory topInv = event.getView().getTopInventory();
        if (!(topInv.getHolder() instanceof ShopManager.ShopHolder holder)) return;

        // SELL GUI cho phép kéo thả tự do
        if (holder.type == ShopManager.MenuType.SELL) {
            return;
        }

        // MAIN và CATEGORY khóa toàn bộ thao tác lấy/đặt đồ để chống dupe
        event.setCancelled(true);

        if (event.getClickedInventory() == null || event.getClickedInventory() != topInv) {
            return;
        }

        int slot = event.getSlot();

        if (holder.type == ShopManager.MenuType.MAIN) {
            ShopManager.ShopCategory cat = shopManager.getCategoryByMainSlot(slot);
            if (cat != null) {
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.1f);
                shopManager.openCategoryMenu(player, cat);
            }
            return;
        }

        if (holder.type == ShopManager.MenuType.CATEGORY) {
            // Nút quay lại ở giữa hàng cuối
            if (slot == topInv.getSize() - 5) {
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 0.9f);
                shopManager.openMainMenu(player);
                return;
            }

            ShopManager.ShopCategory cat = shopManager.getCategory(holder.categoryId);
            if (cat == null) return;
            ShopManager.ShopItem shopItem = cat.slotItems.get(slot);
            if (shopItem == null || shopItem.buyPrice <= 0.0) return;

            int amount = (event.getClick() == ClickType.RIGHT || event.getClick() == ClickType.SHIFT_RIGHT)
                    ? shopItem.material.getMaxStackSize()
                    : 1;

            double totalCost = shopItem.buyPrice * amount;
            if (!plugin.getEconomy().has(player, totalCost)) {
                player.sendMessage(plugin.msg("not-enough-money")
                        .replace("%price%", plugin.formatMoney(totalCost)));
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                return;
            }

            ItemStack toGive = new ItemStack(shopItem.material, amount);
            if (!hasSpaceFor(player, toGive)) {
                player.sendMessage(plugin.msg("inventory-full"));
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                return;
            }

            plugin.getEconomy().withdrawPlayer(player, totalCost);
            player.getInventory().addItem(toGive);
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);

            player.sendMessage(plugin.msg("bought")
                    .replace("%amount%", String.valueOf(amount))
                    .replace("%item%", ShopCommand.formatMaterialName(shopItem.material))
                    .replace("%price%", plugin.formatMoney(totalCost)));
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof ShopManager.ShopHolder holder)) return;
        if (holder.type != ShopManager.MenuType.SELL) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        Inventory topInv = event.getInventory();
        if (!(topInv.getHolder() instanceof ShopManager.ShopHolder holder)) return;
        if (holder.type != ShopManager.MenuType.SELL) return;

        int soldCount = 0;
        double totalEarned = 0.0;
        boolean returnedAny = false;

        for (int i = 0; i < topInv.getSize(); i++) {
            ItemStack item = topInv.getItem(i);
            if (item == null || item.getType().isAir()) continue;

            double unitPrice = shopManager.getSellPrice(item);
            if (unitPrice > 0.0) {
                soldCount += item.getAmount();
                totalEarned += unitPrice * item.getAmount();
            } else {
                returnedAny = true;
                HashMap<Integer, ItemStack> leftover = player.getInventory().addItem(item);
                for (ItemStack drop : leftover.values()) {
                    player.getWorld().dropItemNaturally(player.getLocation(), drop);
                }
            }
            topInv.setItem(i, null);
        }

        if (soldCount > 0) {
            plugin.getEconomy().depositPlayer(player, totalEarned);
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.4f);
            player.sendMessage(plugin.msg("sold-summary")
                    .replace("%amount%", String.valueOf(soldCount))
                    .replace("%price%", plugin.formatMoney(totalEarned)));
        }
        if (returnedAny) {
            player.sendMessage(plugin.msg("sell-gui-returned"));
        }
    }

    private boolean hasSpaceFor(Player player, ItemStack stack) {
        int needed = stack.getAmount();
        for (ItemStack slotItem : player.getInventory().getStorageContents()) {
            if (slotItem == null || slotItem.getType().isAir()) {
                return true;
            }
            if (slotItem.isSimilar(stack)) {
                int free = slotItem.getMaxStackSize() - slotItem.getAmount();
                if (free > 0) {
                    needed -= free;
                    if (needed <= 0) return true;
                }
            }
        }
        return false;
    }
}
