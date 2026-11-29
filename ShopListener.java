package vn.kwokku.shop;

import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

public class ShopListener implements Listener {

    private final KwokkuShop plugin;

    public ShopListener(KwokkuShop plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        String latest = plugin.getLatestModrinthVersion();
        if (latest != null && player.hasPermission("kwokkushop.admin")) {
            String slug = plugin.getConfig().getString("update-checker.modrinth-slug", "kwokkushop");
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    player.sendMessage(plugin.getPrefix() + plugin.color(
                            plugin.tr("messages.update-available",
                                            "&aĐã có phiên bản mới &eKwokkuShop v%version% &atrên Modrinth: &bhttps://modrinth.com/plugin/%slug%")
                                    .replace("%version%", latest)
                                    .replace("%slug%", slug)));
                }
            }, 40L);
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof ShopManager.ShopHolder holder)) {
            return;
        }

        if (holder.getMenuType() == ShopManager.MenuType.SELL_GUI) {
            handleSellGuiClick(event, player, top, holder);
            return;
        }

        event.setCancelled(true);

        if (event.getClickedInventory() == null || !event.getClickedInventory().equals(top)) {
            return;
        }

        int slot = event.getRawSlot();
        switch (holder.getMenuType()) {
            case MAIN -> handleMainClick(player, top, slot);
            case FLASH_SALE -> handleFlashSaleClick(event, player, top, holder, slot);
            case CATEGORY -> handleCategoryClick(event, player, top, holder, slot);
            case SEARCH -> handleSearchClick(event, player, top, holder, slot);
            case TRANSACTION -> handleTransactionClick(player, top, holder, slot);
            case EDITOR -> handleEditorClick(event, player, holder, slot);
            default -> { }
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof ShopManager.ShopHolder holder)) {
            return;
        }

        if (holder.getMenuType() == ShopManager.MenuType.SELL_GUI) {
            for (int rawSlot : event.getRawSlots()) {
                if (rawSlot >= ShopManager.SELL_DROP_LIMIT && rawSlot < 54) {
                    event.setCancelled(true);
                    return;
                }
            }
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.getOpenInventory().getTopInventory().equals(top)) {
                    plugin.getShopManager().updateSellGuiFooter(player, top);
                }
            });
            return;
        }

        event.setCancelled(true);
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) {
            return;
        }
        Inventory top = event.getInventory();
        if (!(top.getHolder() instanceof ShopManager.ShopHolder holder)) {
            return;
        }
        if (holder.getMenuType() != ShopManager.MenuType.SELL_GUI || holder.isHandled()) {
            return;
        }

        holder.setHandled(true);
        boolean sellOnClose = plugin.getConfig().getBoolean("sell-gui.sell-on-close", true);
        if (sellOnClose) {
            processSellGuiItems(player, top, false);
        } else {
            returnAllSellGuiItems(player, top, false);
        }
    }

    // ==================== MAIN MENU ====================

    private void handleMainClick(Player player, Inventory top, int slot) {
        ShopManager manager = plugin.getShopManager();
        if (slot == ShopManager.MAIN_FLASH_SALE_SLOT && manager.isFlashSaleEnabled()) {
            manager.openFlashSaleMenu(player);
            return;
        }
        if (slot == ShopManager.MAIN_BALANCE_SLOT) {
            top.setItem(ShopManager.MAIN_BALANCE_SLOT, manager.createBalanceItem(player, false, 0, 0));
            plugin.playSound(player, Sound.UI_BUTTON_CLICK, 0.7f, 1.3f);
            return;
        }
        if (slot == ShopManager.MAIN_SELL_GUI_SLOT) {
            if (!player.hasPermission("kwokkushop.sell")) {
                player.sendMessage(plugin.getMessage("no-permission", "&cBạn không có quyền thực hiện lệnh này!"));
                plugin.playSound(player, Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                return;
            }
            manager.openSellGui(player);
            return;
        }
        if (slot == ShopManager.MAIN_GUIDE_SLOT) {
            plugin.playSound(player, Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
            return;
        }
        if (slot == ShopManager.MAIN_CLOSE_SLOT) {
            player.closeInventory();
            plugin.playSound(player, Sound.BLOCK_CHEST_CLOSE, 0.5f, 1.2f);
            return;
        }

        ShopManager.ShopCategory cat = manager.getCategoryBySlot(slot);
        if (cat != null) {
            manager.openCategoryMenu(player, cat, 0);
        }
    }

    // ==================== FLASH SALE MENU ====================

    private void handleFlashSaleClick(InventoryClickEvent event, Player player, Inventory top,
                                      ShopManager.ShopHolder holder, int slot) {
        ShopManager manager = plugin.getShopManager();
        if (slot == ShopManager.TX_BACK_SLOT) {
            manager.openMainMenu(player);
            return;
        }
        if (slot == ShopManager.TX_BALANCE_SLOT || slot == 4) {
            manager.openFlashSaleMenu(player);
            return;
        }
        if (slot == ShopManager.TX_CLOSE_SLOT) {
            player.closeInventory();
            plugin.playSound(player, Sound.BLOCK_CHEST_CLOSE, 0.5f, 1.2f);
            return;
        }

        ShopManager.ShopItem item = holder.slotItems.get(slot);
        if (item != null) {
            handleShopItemClick(event.getClick(), player, top, item, "flashsale", 0, ShopManager.TX_BALANCE_SLOT);
        }
    }

    // ==================== CATEGORY MENU ====================

    private void handleCategoryClick(InventoryClickEvent event, Player player, Inventory top,
                                     ShopManager.ShopHolder holder, int slot) {
        ShopManager manager = plugin.getShopManager();
        ShopManager.ShopCategory category = manager.getCategoryById(holder.getCategoryId());

        if (slot == ShopManager.CAT_BACK_SLOT) {
            manager.openMainMenu(player);
            return;
        }
        if (slot == ShopManager.CAT_SELL_GUI_SLOT) {
            manager.openSellGui(player);
            return;
        }
        if (slot == ShopManager.CAT_BALANCE_SLOT) {
            top.setItem(ShopManager.CAT_BALANCE_SLOT, manager.createBalanceItem(player, false, 0, 0));
            plugin.playSound(player, Sound.UI_BUTTON_CLICK, 0.7f, 1.3f);
            return;
        }
        if (slot == ShopManager.CAT_CLOSE_SLOT) {
            player.closeInventory();
            plugin.playSound(player, Sound.BLOCK_CHEST_CLOSE, 0.5f, 1.2f);
            return;
        }
        if (slot == ShopManager.CAT_PREV_SLOT && category != null && holder.getPage() > 0) {
            manager.openCategoryMenu(player, category, holder.getPage() - 1);
            return;
        }
        if (slot == ShopManager.CAT_NEXT_SLOT && category != null) {
            ShopManager.CategoryLayout layout = manager.buildCategoryLayout(category);
            if (holder.getPage() < layout.totalPages - 1) {
                manager.openCategoryMenu(player, category, holder.getPage() + 1);
            }
            return;
        }

        ShopManager.ShopItem item = holder.slotItems.get(slot);
        if (item != null) {
            handleShopItemClick(event.getClick(), player, top, item, holder.getCategoryId(), holder.getPage(), ShopManager.CAT_BALANCE_SLOT);
        }
    }

    // ==================== EDITOR MENU ====================

    private void handleEditorClick(InventoryClickEvent event, Player player, ShopManager.ShopHolder holder, int slot) {
        ShopManager manager = plugin.getShopManager();
        ShopManager.ShopCategory category = manager.getCategoryById(holder.getCategoryId());
        if (category == null) {
            manager.openMainMenu(player);
            return;
        }

        if (slot == ShopManager.CAT_BACK_SLOT) {
            manager.openMainMenu(player);
            return;
        }
        if (slot == ShopManager.CAT_CLOSE_SLOT) {
            player.closeInventory();
            plugin.playSound(player, Sound.BLOCK_CHEST_CLOSE, 0.5f, 1.2f);
            return;
        }
        if (slot == ShopManager.CAT_PREV_SLOT && holder.getPage() > 0) {
            manager.openEditorMenu(player, category, holder.getPage() - 1, holder.getContextString());
            return;
        }
        if (slot == ShopManager.CAT_NEXT_SLOT) {
            ShopManager.CategoryLayout layout = manager.buildCategoryLayout(category);
            if (holder.getPage() < layout.totalPages) {
                manager.openEditorMenu(player, category, holder.getPage() + 1, holder.getContextString());
            }
            return;
        }

        if (!ShopManager.isValidContentSlot(slot)) {
            return;
        }

        ShopManager.ShopItem clickedItem = holder.slotItems.get(slot);
        String selectedId = holder.getContextString();

        if (clickedItem != null && event.getClick() == ClickType.SHIFT_RIGHT) {
            if (manager.deleteItemFromCategory(category.id, clickedItem.id)) {
                player.sendMessage(plugin.getMessage("item-deleted", "&aĐã xóa vật phẩm &e%id% &akhỏi danh mục &e%cat%&a.")
                        .replace("%id%", clickedItem.id)
                        .replace("%cat%", category.id));
                plugin.playSound(player, Sound.ENTITY_ITEM_BREAK, 0.7f, 1.0f);
                manager.openEditorMenu(player, category, holder.getPage(), null);
            }
            return;
        }

        if (clickedItem != null) {
            if (clickedItem.id.equals(selectedId)) {
                manager.openEditorMenu(player, category, holder.getPage(), null);
            } else {
                manager.openEditorMenu(player, category, holder.getPage(), clickedItem.id);
            }
            return;
        }

        if (selectedId != null) {
            if (manager.moveItemPosition(category.id, selectedId, holder.getPage(), slot)) {
                player.sendMessage(plugin.getMessage("item-moved", "&aĐã chuyển &e%id% &asang &bTrang %page% &8(Ô #%slot%)&a.")
                        .replace("%id%", selectedId)
                        .replace("%page%", String.valueOf(holder.getPage() + 1))
                        .replace("%slot%", String.valueOf(slot)));
                plugin.playSound(player, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.3f);
                manager.openEditorMenu(player, category, holder.getPage(), null);
            }
        }
    }

    // ==================== SEARCH MENU ====================

    private void handleSearchClick(InventoryClickEvent event, Player player, Inventory top,
                                   ShopManager.ShopHolder holder, int slot) {
        ShopManager manager = plugin.getShopManager();
        if (slot == ShopManager.CAT_BACK_SLOT) {
            manager.openMainMenu(player);
            return;
        }
        if (slot == ShopManager.CAT_SELL_GUI_SLOT) {
            manager.openSellGui(player);
            return;
        }
        if (slot == ShopManager.CAT_BALANCE_SLOT) {
            top.setItem(ShopManager.CAT_BALANCE_SLOT, manager.createBalanceItem(player, false, 0, 0));
            plugin.playSound(player, Sound.UI_BUTTON_CLICK, 0.7f, 1.3f);
            return;
        }
        if (slot == ShopManager.CAT_CLOSE_SLOT) {
            player.closeInventory();
            plugin.playSound(player, Sound.BLOCK_CHEST_CLOSE, 0.5f, 1.2f);
            return;
        }
        if (slot == ShopManager.CAT_PREV_SLOT && holder.getPage() > 0) {
            manager.openSearchMenu(player, holder.getContextString(), holder.searchResults, holder.getPage() - 1);
            return;
        }
        if (slot == ShopManager.CAT_NEXT_SLOT) {
            int maxPages = Math.max(1, (int) Math.ceil((double) holder.searchResults.size() / ShopManager.CONTENT_SLOTS_6ROWS.length));
            if (holder.getPage() < maxPages - 1) {
                manager.openSearchMenu(player, holder.getContextString(), holder.searchResults, holder.getPage() + 1);
            }
            return;
        }

        ShopManager.ShopItem item = holder.slotItems.get(slot);
        if (item != null) {
            handleShopItemClick(event.getClick(), player, top, item, item.categoryId, 0, ShopManager.CAT_BALANCE_SLOT);
        }
    }

    private void handleShopItemClick(ClickType click, Player player, Inventory top,
                                     ShopManager.ShopItem item, String returnCategoryId, int page, int balanceSlot) {
        ShopManager manager = plugin.getShopManager();
        boolean useConfirmMenu = plugin.getConfig().getBoolean("gui.confirm-menu", true);

        if (click == ClickType.SHIFT_LEFT) {
            executeBuy(player, item, item.material.getMaxStackSize());
            top.setItem(balanceSlot, manager.createBalanceItem(player, false, 0, 0));
            return;
        }
        if (click == ClickType.SHIFT_RIGHT) {
            int count = manager.countSellableInInventory(player, item.material);
            executeSell(player, item, Math.max(1, count));
            top.setItem(balanceSlot, manager.createBalanceItem(player, false, 0, 0));
            return;
        }

        if (useConfirmMenu) {
            manager.openTransactionMenu(player, item, returnCategoryId, page);
            return;
        }

        if (click == ClickType.LEFT) {
            executeBuy(player, item, 1);
            top.setItem(balanceSlot, manager.createBalanceItem(player, false, 0, 0));
        } else if (click == ClickType.RIGHT) {
            executeSell(player, item, 1);
            top.setItem(balanceSlot, manager.createBalanceItem(player, false, 0, 0));
        }
    }

    // ==================== TRANSACTION MENU ====================

    private void handleTransactionClick(Player player, Inventory top, ShopManager.ShopHolder holder, int slot) {
        ShopManager manager = plugin.getShopManager();
        ShopManager.ShopItem item = holder.getActiveItem();
        if (item == null) {
            manager.openMainMenu(player);
            return;
        }

        if (slot == ShopManager.TX_BACK_SLOT) {
            if ("flashsale".equalsIgnoreCase(holder.getCategoryId())) {
                manager.openFlashSaleMenu(player);
                return;
            }
            ShopManager.ShopCategory cat = manager.getCategoryById(holder.getCategoryId());
            if (cat != null) {
                manager.openCategoryMenu(player, cat, holder.getPage());
            } else {
                manager.openMainMenu(player);
            }
            return;
        }
        if (slot == ShopManager.TX_CLOSE_SLOT) {
            player.closeInventory();
            plugin.playSound(player, Sound.BLOCK_CHEST_CLOSE, 0.5f, 1.2f);
            return;
        }
        if (slot == ShopManager.TX_BALANCE_SLOT) {
            manager.refreshTransactionMenu(player, top, item);
            plugin.playSound(player, Sound.UI_BUTTON_CLICK, 0.7f, 1.3f);
            return;
        }

        int maxStack = Math.max(1, item.material.getMaxStackSize());
        int midAmount = maxStack >= 16 ? 16 : Math.max(1, maxStack / 2);

        if (slot == ShopManager.TX_BUY_1_SLOT) {
            executeBuy(player, item, 1);
            manager.refreshTransactionMenu(player, top, item);
        } else if (slot == ShopManager.TX_BUY_MID_SLOT && maxStack > 1) {
            executeBuy(player, item, midAmount);
            manager.refreshTransactionMenu(player, top, item);
        } else if (slot == ShopManager.TX_BUY_STACK_SLOT && maxStack > 1) {
            executeBuy(player, item, maxStack);
            manager.refreshTransactionMenu(player, top, item);
        } else if (slot == ShopManager.TX_SELL_1_SLOT) {
            executeSell(player, item, 1);
            manager.refreshTransactionMenu(player, top, item);
        } else if (slot == ShopManager.TX_SELL_MID_SLOT && maxStack > 1) {
            executeSell(player, item, midAmount);
            manager.refreshTransactionMenu(player, top, item);
        } else if (slot == ShopManager.TX_SELL_ALL_SLOT) {
            int owned = manager.countSellableInInventory(player, item.material);
            executeSell(player, item, Math.max(1, owned));
            manager.refreshTransactionMenu(player, top, item);
        }
    }

    // ==================== SELL GUI ====================

    private void handleSellGuiClick(InventoryClickEvent event, Player player, Inventory top,
                                    ShopManager.ShopHolder holder) {
        int rawSlot = event.getRawSlot();
        ShopManager manager = plugin.getShopManager();

        if (event.getClick() == ClickType.DOUBLE_CLICK) {
            event.setCancelled(true);
            return;
        }

        if (rawSlot >= ShopManager.SELL_DROP_LIMIT && rawSlot < 54) {
            event.setCancelled(true);

            if (rawSlot == ShopManager.SELL_BACK_SLOT) {
                holder.setHandled(true);
                returnAllSellGuiItems(player, top, false);
                manager.openMainMenu(player);
            } else if (rawSlot == ShopManager.SELL_CANCEL_SLOT) {
                returnAllSellGuiItems(player, top, true);
                manager.updateSellGuiFooter(player, top);
            } else if (rawSlot == ShopManager.SELL_BALANCE_SLOT) {
                manager.updateSellGuiFooter(player, top);
                plugin.playSound(player, Sound.UI_BUTTON_CLICK, 0.7f, 1.3f);
            } else if (rawSlot == ShopManager.SELL_CONFIRM_SLOT) {
                processSellGuiItems(player, top, true);
                manager.updateSellGuiFooter(player, top);
            } else if (rawSlot == ShopManager.SELL_CLOSE_SLOT) {
                player.closeInventory();
            }
            return;
        }

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.getOpenInventory().getTopInventory().equals(top)) {
                manager.updateSellGuiFooter(player, top);
            }
        });
    }

    private void processSellGuiItems(Player player, Inventory top, boolean notifyWhenEmpty) {
        ShopManager manager = plugin.getShopManager();
        int totalAmount = 0;
        double totalMoney = 0.0;
        List<ItemStack> unsellable = new ArrayList<>();

        for (int slot = 0; slot < ShopManager.SELL_DROP_LIMIT; slot++) {
            ItemStack stack = top.getItem(slot);
            if (stack == null || stack.getType().isAir()) continue;

            if (manager.isSellableItem(stack)) {
                totalAmount += stack.getAmount();
                totalMoney += manager.getSellPrice(stack.getType()) * stack.getAmount();
                top.setItem(slot, null);
            } else {
                unsellable.add(stack.clone());
                top.setItem(slot, null);
            }
        }

        for (ItemStack item : unsellable) {
            manager.returnItemSafely(player, item);
        }

        if (totalAmount > 0 && totalMoney > 0) {
            plugin.getEconomy().depositPlayer(player, totalMoney);
            String msg = plugin.getMessage("sold-summary", "&aĐã bán tổng cộng &e%amount% vật phẩm &anhận được &e%price%&a!")
                    .replace("%amount%", String.valueOf(totalAmount))
                    .replace("%price%", plugin.formatMoney(totalMoney));
            player.sendMessage(msg);
            plugin.playSound(player, Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f);
        } else if (notifyWhenEmpty) {
            player.sendMessage(plugin.getMessage("nothing-to-sell", "&eKhông có vật phẩm nào có thể bán được."));
            plugin.playSound(player, Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
        }

        if (!unsellable.isEmpty()) {
            player.sendMessage(plugin.getMessage("sell-gui-returned", "&eCác vật phẩm không bán được đã được trả lại túi đồ."));
        }
    }

    private void returnAllSellGuiItems(Player player, Inventory top, boolean notify) {
        ShopManager manager = plugin.getShopManager();
        int returnedStacks = 0;
        for (int slot = 0; slot < ShopManager.SELL_DROP_LIMIT; slot++) {
            ItemStack stack = top.getItem(slot);
            if (stack == null || stack.getType().isAir()) continue;
            manager.returnItemSafely(player, stack.clone());
            top.setItem(slot, null);
            returnedStacks++;
        }
        if (notify) {
            if (returnedStacks > 0) {
                player.sendMessage(plugin.getMessage("sell-gui-cancelled", "&eĐã hủy bán và trả toàn bộ vật phẩm về túi đồ."));
                plugin.playSound(player, Sound.UI_BUTTON_CLICK, 0.8f, 0.9f);
            } else {
                plugin.playSound(player, Sound.ENTITY_VILLAGER_NO, 0.6f, 1.0f);
            }
        }
    }

    // ==================== BUY & SELL EXECUTION ====================

    private void executeBuy(Player player, ShopManager.ShopItem item, int amount) {
        ShopManager manager = plugin.getShopManager();
        double unitBuyPrice = manager.getEffectiveBuyPrice(item);
        if (unitBuyPrice <= 0) {
            player.sendMessage(plugin.getMessage("cannot-buy", "&cVật phẩm này hiện không mở bán!"));
            plugin.playSound(player, Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            return;
        }

        int space = manager.getAvailableSpace(player, item.material);
        if (space < amount) {
            player.sendMessage(plugin.getMessage("inventory-full", "&cTúi đồ của bạn không đủ chỗ trống!"));
            plugin.playSound(player, Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            return;
        }

        double totalPrice = unitBuyPrice * amount;
        if (!plugin.getEconomy().has(player, totalPrice)) {
            String msg = plugin.getMessage("not-enough-money", "&cBạn không đủ tiền! Cần &e%price%&c.")
                    .replace("%price%", plugin.formatMoney(totalPrice));
            player.sendMessage(msg);
            plugin.playSound(player, Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            return;
        }

        EconomyResponse resp = plugin.getEconomy().withdrawPlayer(player, totalPrice);
        if (!resp.transactionSuccess()) {
            player.sendMessage(plugin.getPrefix() + plugin.color("&cTransaction failed: " + resp.errorMessage));
            plugin.playSound(player, Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            return;
        }

        manager.giveItems(player, item.material, amount);
        String msg = plugin.getMessage("bought", "&aĐã mua &e%amount%x %item% &avới giá &e%price%&a.")
                .replace("%amount%", String.valueOf(amount))
                .replace("%item%", manager.getReadableMaterialName(item.material))
                .replace("%price%", plugin.formatMoney(totalPrice));
        player.sendMessage(msg);
        plugin.playSound(player, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
    }

    private void executeSell(Player player, ShopManager.ShopItem item, int requestedAmount) {
        ShopManager manager = plugin.getShopManager();
        double unitSellPrice = manager.getEffectiveSellPrice(item);
        if (unitSellPrice <= 0) {
            player.sendMessage(plugin.getMessage("cannot-sell", "&cCửa hàng không thu mua vật phẩm này!"));
            plugin.playSound(player, Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            return;
        }

        int owned = manager.countSellableInInventory(player, item.material);
        if (owned <= 0) {
            player.sendMessage(plugin.getMessage("nothing-to-sell", "&eKhông có vật phẩm nào có thể bán được."));
            plugin.playSound(player, Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            return;
        }

        int sellCount = Math.min(requestedAmount, owned);
        int removed = manager.removeSellableItems(player, item.material, sellCount);
        if (removed <= 0) {
            player.sendMessage(plugin.getMessage("nothing-to-sell", "&eKhông có vật phẩm nào có thể bán được."));
            plugin.playSound(player, Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            return;
        }

        double earned = unitSellPrice * removed;
        plugin.getEconomy().depositPlayer(player, earned);

        String msg = plugin.getMessage("sold-item", "&aĐã bán &e%amount%x %item% &anhận được &e%price%&a.")
                .replace("%amount%", String.valueOf(removed))
                .replace("%item%", manager.getReadableMaterialName(item.material))
                .replace("%price%", plugin.formatMoney(earned));
        player.sendMessage(msg);
        plugin.playSound(player, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.4f);
    }
}
