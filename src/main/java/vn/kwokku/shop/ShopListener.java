package vn.kwokku.shop;

import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

public class ShopListener implements Listener {

    private final KwokkuShop plugin;
    private final ShopManager manager;

    public ShopListener(KwokkuShop plugin, ShopManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        if (!(event.getInventory().getHolder() instanceof ShopManager.ShopHolder)) return;

        event.setCancelled(true);
        Player player = (Player) event.getWhoClicked();
        ShopManager.ShopHolder holder = (ShopManager.ShopHolder) event.getInventory().getHolder();
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) return;

        ItemMeta meta = clicked.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();

        if (pdc.has(manager.getLockedKey(), PersistentDataType.BYTE)) {
            String itemId = pdc.get(manager.getItemKey(), PersistentDataType.STRING);
            ShopManager.ShopItem item = itemId != null ? manager.getAllItems().get(itemId) : null;
            String reqVer = item != null ? item.minVersionLabel : "1.21.4+";
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.version-too-high").replace("%version%", reqVer));
            return;
        }

        if (pdc.has(manager.getCategoryKey(), PersistentDataType.STRING)) {
            String catId = pdc.get(manager.getCategoryKey(), PersistentDataType.STRING);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
            manager.openCategoryMenu(player, catId, 0);
            return;
        }

        if (pdc.has(manager.getActionKey(), PersistentDataType.STRING)) {
            String action = pdc.get(manager.getActionKey(), PersistentDataType.STRING);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.1f);

            if (action.equals("OPEN_FLASHSALE")) {
                manager.openFlashSaleMenu(player);
            } else if (action.equals("BACK_MAIN")) {
                manager.openMainMenu(player);
            } else if (action.startsWith("BACK_CAT:")) {
                manager.openCategoryMenu(player, action.substring(9), 0);
            } else if (action.equals("PREV_PAGE")) {
                if (holder.type.equals("CATEGORY")) manager.openCategoryMenu(player, holder.data, holder.page - 1);
                else if (holder.type.startsWith("SEARCH:")) manager.openSearchMenu(player, holder.type.substring(7), holder.page - 1);
            } else if (action.equals("NEXT_PAGE")) {
                if (holder.type.equals("CATEGORY")) manager.openCategoryMenu(player, holder.data, holder.page + 1);
                else if (holder.type.startsWith("SEARCH:")) manager.openSearchMenu(player, holder.type.substring(7), holder.page + 1);
            } else if (holder.type.equals("TRADE") && holder.data != null) {
                ShopManager.ShopItem item = manager.getAllItems().get(holder.data);
                if (item == null) return;
                handleTradeAction(player, item, action);
            }
            return;
        }

        if (pdc.has(manager.getItemKey(), PersistentDataType.STRING) && !holder.type.equals("TRADE")) {
            String itemId = pdc.get(manager.getItemKey(), PersistentDataType.STRING);
            ShopManager.ShopItem item = manager.getAllItems().get(itemId);
            if (item == null || !manager.isItemSupportedForPlayer(player, item)) return;

            if (event.getClick() == ClickType.SHIFT_LEFT) {
                handleTradeAction(player, item, "BUY_64");
            } else if (event.getClick() == ClickType.SHIFT_RIGHT) {
                handleTradeAction(player, item, "SELL_ALL");
            } else {
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
                manager.openTradeConfirmMenu(player, item);
            }
        }
    }

    private void handleTradeAction(Player player, ShopManager.ShopItem item, String action) {
        if (plugin.getEconomy() == null) return;
        String itemName = manager.color(manager.getCurrentLang().equals("en") ? item.nameEn : item.nameVi);

        if (action.startsWith("BUY_")) {
            double unitPrice = manager.getEffectiveBuyPrice(item);
            if (unitPrice <= 0) return;
            int amount = Integer.parseInt(action.substring(4));
            double total = unitPrice * amount;

            if (!plugin.getEconomy().has(player, total)) {
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.not-enough-money").replace("%price%", manager.formatMoney(total)));
                return;
            }
            plugin.getEconomy().withdrawPlayer(player, total);
            player.getInventory().addItem(new ItemStack(item.material, amount))
                    .values().forEach(leftover -> player.getWorld().dropItemNaturally(player.getLocation(), leftover));
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.2f);
            player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.bought-success")
                    .replace("%amount%", String.valueOf(amount))
                    .replace("%item%", itemName)
                    .replace("%price%", manager.formatMoney(total)));
        } else if (action.startsWith("SELL_")) {
            double unitPrice = manager.getEffectiveSellPrice(item);
            if (unitPrice <= 0) return;
            int owned = countMaterial(player, item.material);
            if (owned <= 0) {
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.no-item-to-sell"));
                return;
            }
            int toSell = action.equals("SELL_ALL") ? owned : Math.min(owned, Integer.parseInt(action.substring(5)));
            removeMaterial(player, item.material, toSell);
            double total = unitPrice * toSell;
            plugin.getEconomy().depositPlayer(player, total);
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.4f);
            player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.sold-success")
                    .replace("%amount%", String.valueOf(toSell))
                    .replace("%item%", itemName)
                    .replace("%price%", manager.formatMoney(total)));
        }
    }

    private int countMaterial(Player player, Material mat) {
        int count = 0;
        for (ItemStack is : player.getInventory().getStorageContents()) {
            if (is != null && is.getType() == mat && !is.hasItemMeta()) count += is.getAmount();
        }
        return count;
    }

    private void removeMaterial(Player player, Material mat, int amount) {
        int remaining = amount;
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (int i = 0; i < contents.length && remaining > 0; i++) {
            ItemStack is = contents[i];
            if (is != null && is.getType() == mat && !is.hasItemMeta()) {
                int take = Math.min(remaining, is.getAmount());
                is.setAmount(is.getAmount() - take);
                remaining -= take;
            }
        }
        player.getInventory().setStorageContents(contents);
    }
}
