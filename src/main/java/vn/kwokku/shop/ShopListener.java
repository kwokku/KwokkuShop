package vn.kwokku.shop;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.Collections;

public class ShopListener implements Listener {

    private final KwokkuShop plugin;
    private final ShopManager manager;
    private final SellCommand sellCommand;

    public ShopListener(KwokkuShop plugin, ShopManager manager, SellCommand sellCommand) {
        this.plugin = plugin;
        this.manager = manager;
        this.sellCommand = sellCommand;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        InventoryHolder rawHolder = event.getInventory().getHolder();

        if (rawHolder instanceof ShopManager.EditorHolder) {
            handleEditorClick(event, (Player) event.getWhoClicked(), (ShopManager.EditorHolder) rawHolder);
            return;
        }

        if (!(rawHolder instanceof ShopManager.ShopHolder)) return;

        event.setCancelled(true);
        Player player = (Player) event.getWhoClicked();
        ShopManager.ShopHolder holder = (ShopManager.ShopHolder) rawHolder;
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) return;

        ItemMeta meta = clicked.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();

        if (pdc.has(manager.getLockedKey(), PersistentDataType.BYTE)) {
            String itemId = pdc.get(manager.getItemKey(), PersistentDataType.STRING);
            ShopManager.ShopItem item = itemId != null ? manager.getAllItems().get(itemId) : null;
            String reqVer = item != null ? item.minVersionLabel : "1.21.4+";
            manager.playSound(player, "entity.villager.no", 1.0f, 1.0f);
            player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.version-too-high").replace("%version%", reqVer));
            return;
        }

        if (pdc.has(manager.getCategoryKey(), PersistentDataType.STRING)) {
            String catId = pdc.get(manager.getCategoryKey(), PersistentDataType.STRING);
            manager.playSound(player, "ui.button.click", 0.8f, 1.2f);
            manager.openCategoryMenu(player, catId, 0);
            return;
        }

        if (pdc.has(manager.getActionKey(), PersistentDataType.STRING)) {
            String action = pdc.get(manager.getActionKey(), PersistentDataType.STRING);
            manager.playSound(player, "ui.button.click", 0.8f, 1.1f);

            if (action.equals("OPEN_FLASHSALE")) {
                manager.openFlashSaleMenu(player);
            } else if (action.equals("OPEN_SELL_GUI")) {
                sellCommand.openSellGui(player);
            } else if (action.equals("OPEN_HELP")) {
                player.closeInventory();
                manager.sendHelpMessage(player);
            } else if (action.equals("CLOSE_MENU")) {
                player.closeInventory();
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
                handleTradeAction(player, item, action, holder);
            }
            return;
        }

        if (pdc.has(manager.getItemKey(), PersistentDataType.STRING) && !holder.type.equals("TRADE")) {
            String itemId = pdc.get(manager.getItemKey(), PersistentDataType.STRING);
            ShopManager.ShopItem item = manager.getAllItems().get(itemId);
            if (item == null || !manager.isItemSupportedForPlayer(player, item)) return;

            if (event.getClick() == ClickType.SHIFT_LEFT) {
                handleTradeAction(player, item, "BUY_64", holder);
            } else if (event.getClick() == ClickType.SHIFT_RIGHT) {
                handleTradeAction(player, item, "SELL_ALL", holder);
            } else {
                manager.playSound(player, "ui.button.click", 0.8f, 1.2f);
                manager.openTradeConfirmMenu(player, item);
            }
        }
    }

    private void handleEditorClick(InventoryClickEvent event, Player player, ShopManager.EditorHolder holder) {
        event.setCancelled(true);
        if (event.getRawSlot() >= 54) return;
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) return;

        PersistentDataContainer pdc = clicked.getItemMeta().getPersistentDataContainer();
        if (pdc.has(manager.getActionKey(), PersistentDataType.STRING)) {
            String action = pdc.get(manager.getActionKey(), PersistentDataType.STRING);
            manager.playSound(player, "ui.button.click", 0.8f, 1.1f);
            if (action.equals("BACK_MAIN")) {
                manager.openMainMenu(player);
            } else if (action.equals("EDITOR_PREV")) {
                manager.openEditorMenu(player, holder.categoryId, holder.page - 1, -1);
            } else if (action.equals("EDITOR_NEXT")) {
                manager.openEditorMenu(player, holder.categoryId, holder.page + 1, -1);
            }
            return;
        }

        ShopManager.ShopCategory cat = manager.getCategories().get(holder.categoryId);
        if (cat == null) return;

        int slotIndexInPage = -1;
        for (int i = 0; i < ShopManager.CONTENT_SLOTS.length; i++) {
            if (ShopManager.CONTENT_SLOTS[i] == event.getRawSlot()) {
                slotIndexInPage = i;
                break;
            }
        }
        if (slotIndexInPage < 0) return;

        int itemIndex = holder.page * ShopManager.CONTENT_SLOTS.length + slotIndexInPage;
        if (itemIndex >= cat.items.size()) return;

        if (event.getClick() == ClickType.SHIFT_RIGHT) {
            ShopManager.ShopItem removed = cat.items.remove(itemIndex);
            manager.getAllItems().remove(removed.id);
            manager.saveCategoryItemsOrder(cat);
            manager.playSound(player, "entity.experience_orb.pickup", 1.0f, 0.8f);
            player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.editor-deleted").replace("%item%", removed.id));
            manager.openEditorMenu(player, holder.categoryId, holder.page, -1);
            return;
        }

        if (event.isLeftClick()) {
            if (holder.selectedIndex < 0) {
                manager.playSound(player, "ui.button.click", 0.8f, 1.3f);
                manager.openEditorMenu(player, holder.categoryId, holder.page, itemIndex);
            } else if (holder.selectedIndex == itemIndex) {
                manager.playSound(player, "ui.button.click", 0.8f, 0.9f);
                manager.openEditorMenu(player, holder.categoryId, holder.page, -1);
            } else if (holder.selectedIndex < cat.items.size()) {
                Collections.swap(cat.items, holder.selectedIndex, itemIndex);
                manager.saveCategoryItemsOrder(cat);
                manager.playSound(player, "entity.experience_orb.pickup", 1.0f, 1.3f);
                player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.editor-swapped"));
                manager.openEditorMenu(player, holder.categoryId, holder.page, -1);
            }
        }
    }

    private void handleTradeAction(Player player, ShopManager.ShopItem item, String action, ShopManager.ShopHolder holder) {
        if (plugin.getEconomy() == null) return;
        String itemName = manager.color(manager.getCurrentLang().equals("en") ? item.nameEn : item.nameVi);

        if (action.startsWith("BUY_")) {
            double unitPrice = manager.getEffectiveBuyPrice(item);
            if (unitPrice <= 0) return;
            int amount = Integer.parseInt(action.substring(4));
            int maxBuy = plugin.getConfig().getInt("dynamic-economy.max-buy-per-transaction", 2304);
            if (maxBuy > 0 && amount > maxBuy) {
                manager.playSound(player, "entity.villager.no", 1.0f, 1.0f);
                player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.max-purchase-limit").replace("%max%", String.valueOf(maxBuy)));
                return;
            }
            double total = unitPrice * amount;

            if (!plugin.getEconomy().has(player, total)) {
                manager.playSound(player, "entity.villager.no", 1.0f, 1.0f);
                player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.not-enough-money").replace("%price%", manager.formatMoney(total)));
                return;
            }
            plugin.getEconomy().withdrawPlayer(player, total);
            player.getInventory().addItem(new ItemStack(item.material, amount))
                    .values().forEach(leftover -> player.getWorld().dropItemNaturally(player.getLocation(), leftover));

            manager.recordBuyVolume(item.id, amount);
            manager.logTransaction(player, true, amount, item, total);

            manager.playSound(player, "entity.experience_orb.pickup", 1.0f, 1.2f);
            player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.bought-success")
                    .replace("%amount%", String.valueOf(amount))
                    .replace("%item%", itemName)
                    .replace("%price%", manager.formatMoney(total)));

            refreshCurrentMenu(player, holder, item);
        } else if (action.startsWith("SELL_")) {
            double unitPrice = manager.getEffectiveSellPrice(item);
            if (unitPrice <= 0) return;
            int owned = manager.countCleanMaterial(player, item.material);
            if (owned <= 0) {
                manager.playSound(player, "entity.villager.no", 1.0f, 1.0f);
                player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.no-item-to-sell"));
                return;
            }
            int toSell = action.equals("SELL_ALL") ? owned : Math.min(owned, Integer.parseInt(action.substring(5)));
            removeMaterial(player, item.material, toSell);
            double total = unitPrice * toSell;
            plugin.getEconomy().depositPlayer(player, total);

            manager.recordSellVolume(item.id, toSell);
            manager.logTransaction(player, false, toSell, item, total);

            manager.playSound(player, "entity.experience_orb.pickup", 1.0f, 1.4f);
            player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.sold-success")
                    .replace("%amount%", String.valueOf(toSell))
                    .replace("%item%", itemName)
                    .replace("%price%", manager.formatMoney(total)));

            refreshCurrentMenu(player, holder, item);
        }
    }

    private void refreshCurrentMenu(Player player, ShopManager.ShopHolder holder, ShopManager.ShopItem item) {
        if (holder.type.equals("TRADE")) {
            manager.openTradeConfirmMenu(player, item);
        } else if (holder.type.equals("CATEGORY") && holder.data != null) {
            manager.openCategoryMenu(player, holder.data, holder.page);
        } else if (holder.type.equals("FLASHSALE")) {
            manager.openFlashSaleMenu(player);
        } else if (holder.type.startsWith("SEARCH:")) {
            manager.openSearchMenu(player, holder.type.substring(7), holder.page);
        }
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
