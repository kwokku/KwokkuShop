package vn.kwokku.shop;

import org.bukkit.Bukkit;
import org.bukkit.Material;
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
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;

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

        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("hand")) {
            ItemStack hand = player.getInventory().getItemInMainHand();
            if (!isSellable(hand)) {
                player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.no-item-to-sell"));
                return true;
            }
            ShopManager.ShopItem si = manager.findSellableByMaterial(hand.getType());
            if (si == null || manager.getEffectiveSellPrice(si) <= 0) {
                player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.no-item-to-sell"));
                return true;
            }
            int amt = hand.getAmount();
            double total = manager.getEffectiveSellPrice(si) * amt;
            player.getInventory().setItemInMainHand(null);
            plugin.getEconomy().depositPlayer(player, total);
            manager.playSound(player, "entity.experience_orb.pickup", 1.0f, 1.3f);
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
            manager.playSound(player, "entity.experience_orb.pickup", 1.0f, 1.4f);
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

    public void openSellGui(Player player) {
        Inventory inv = Bukkit.createInventory(new SellHolder(), 54, manager.msg("gui.sell-gui-title"));
        ItemStack pane = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta pm = pane.getItemMeta();
        if (pm != null) {
            pm.setDisplayName(" ");
            pane.setItemMeta(pm);
        }

        // Bố cục hàng đáy chuẩn 5 nút xen kẽ kính xám:
        // 45: Mũi tên (Quay lại Shop) | 47: Bê tông đỏ (Trả đồ) | 49: Đầu người chơi (Ví & Dự kiến) | 51: Bê tông xám/xanh (Xác nhận bán) | 53: Barrier (Đóng)
        inv.setItem(45, manager.createNavButton(Material.ARROW, manager.msg("gui.sell-back-shop"), "SELL_BACK_SHOP"));
        inv.setItem(46, pane);
        inv.setItem(47, buildCancelButton());
        inv.setItem(48, pane);
        inv.setItem(49, buildWalletHead(player, 0.0));
        inv.setItem(50, pane);
        inv.setItem(51, buildConfirmButton(0.0));
        inv.setItem(52, pane);
        inv.setItem(53, manager.createNavButton(Material.BARRIER, manager.msg("gui.sell-close-btn"), "SELL_CLOSE"));

        player.openInventory(inv);
    }

    private ItemStack buildCancelButton() {
        ItemStack btn = manager.createNavButton(Material.RED_CONCRETE, manager.msg("gui.sell-cancel-btn"), "SELL_CANCEL");
        ItemMeta meta = btn.getItemMeta();
        if (meta != null) {
            meta.setLore(Collections.singletonList(manager.msg("gui.sell-cancel-lore")));
            btn.setItemMeta(meta);
        }
        return btn;
    }

    private ItemStack buildWalletHead(Player player, double previewTotal) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        if (meta != null) {
            meta.setOwningPlayer(player);
            double bal = plugin.getEconomy() != null ? plugin.getEconomy().getBalance(player) : 0;
            meta.setDisplayName(manager.color(manager.msg("gui.wallet-title").replace("%player%", player.getName())));
            List<String> lore = new ArrayList<>();
            lore.add(manager.color(manager.msg("gui.wallet-balance").replace("%balance%", manager.formatMoney(bal))));
            lore.add(manager.color(manager.msg("gui.sell-confirm-preview").replace("%total%", manager.formatMoney(previewTotal))));
            meta.setLore(lore);
            head.setItemMeta(meta);
        }
        return head;
    }

    private ItemStack buildConfirmButton(double previewTotal) {
        if (previewTotal <= 0.0) {
            ItemStack btn = manager.createNavButton(Material.GRAY_CONCRETE, manager.msg("gui.sell-confirm-empty-btn"), "SELL_CONFIRM");
            ItemMeta meta = btn.getItemMeta();
            if (meta != null) {
                List<String> lore = new ArrayList<>();
                lore.add(manager.msg("gui.sell-confirm-empty-lore"));
                lore.add(manager.color(manager.msg("gui.sell-confirm-preview").replace("%total%", manager.formatMoney(0.0))));
                meta.setLore(lore);
                btn.setItemMeta(meta);
            }
            return btn;
        }
        ItemStack btn = manager.createNavButton(Material.LIME_CONCRETE, manager.msg("gui.sell-confirm-btn"), "SELL_CONFIRM");
        ItemMeta meta = btn.getItemMeta();
        if (meta != null) {
            meta.setLore(Collections.singletonList(
                    manager.color(manager.msg("gui.sell-confirm-preview").replace("%total%", manager.formatMoney(previewTotal)))
            ));
            btn.setItemMeta(meta);
        }
        return btn;
    }

    private void updatePreviewTotal(Inventory inv, Player player) {
        double total = 0;
        for (int i = 0; i < 45; i++) {
            ItemStack is = inv.getItem(i);
            if (!isSellable(is)) continue;
            ShopManager.ShopItem si = manager.findSellableByMaterial(is.getType());
            if (si != null && manager.getEffectiveSellPrice(si) > 0) {
                total += manager.getEffectiveSellPrice(si) * is.getAmount();
            }
        }
        inv.setItem(49, buildWalletHead(player, total));
        inv.setItem(51, buildConfirmButton(total));
    }

    public void safeCloseAllSellGuis() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            Inventory top = p.getOpenInventory().getTopInventory();
            if (top.getHolder() instanceof SellHolder) {
                returnItems(p, top);
                p.closeInventory();
                p.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.lang-reopen-notice"));
            }
        }
    }

    @EventHandler
    public void onSellClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof SellHolder)) return;
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();

        if (event.getRawSlot() >= 45 && event.getRawSlot() < 54) {
            event.setCancelled(true);
            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || !clicked.hasItemMeta()) return;
            String action = clicked.getItemMeta().getPersistentDataContainer().get(manager.getActionKey(), PersistentDataType.STRING);
            if (action == null) return;

            if (action.equals("SELL_CONFIRM")) {
                processSellInventory(player, event.getInventory(), false);
                updatePreviewTotal(event.getInventory(), player);
            } else if (action.equals("SELL_CANCEL")) {
                manager.playSound(player, "ui.button.click", 0.8f, 1.0f);
                returnItems(player, event.getInventory());
                updatePreviewTotal(event.getInventory(), player);
            } else if (action.equals("SELL_BACK_SHOP")) {
                manager.playSound(player, "ui.button.click", 0.8f, 1.1f);
                returnItems(player, event.getInventory());
                manager.openMainMenu(player);
            } else if (action.equals("SELL_CLOSE")) {
                manager.playSound(player, "ui.button.click", 0.8f, 1.0f);
                returnItems(player, event.getInventory());
                player.closeInventory();
            }
        } else {
            Bukkit.getScheduler().runTask(plugin, () -> updatePreviewTotal(event.getInventory(), player));
        }
    }

    @EventHandler
    public void onSellDrag(InventoryDragEvent event) {
        if (!(event.getInventory().getHolder() instanceof SellHolder)) return;
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();
        for (int slot : event.getRawSlots()) {
            if (slot >= 45 && slot < 54) {
                event.setCancelled(true);
                return;
            }
        }
        Bukkit.getScheduler().runTask(plugin, () -> updatePreviewTotal(event.getInventory(), player));
    }

    @EventHandler
    public void onSellClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof SellHolder)) return;
        Player player = (Player) event.getPlayer();
        if (plugin.getConfig().getBoolean("sell-gui.sell-on-close", false)) {
            processSellInventory(player, event.getInventory(), true);
        } else {
            returnItems(player, event.getInventory());
        }
    }

    private void processSellInventory(Player player, Inventory inv, boolean silentIfEmpty) {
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
            manager.playSound(player, "entity.experience_orb.pickup", 1.0f, 1.4f);
            player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.sell-gui-total")
                    .replace("%price%", manager.formatMoney(total)));
        } else if (!silentIfEmpty) {
            manager.playSound(player, "entity.villager.no", 1.0f, 1.0f);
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
