package vn.kwokku.shop;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

public class ShopPlaceholderExpansion extends PlaceholderExpansion {

    private final KwokkuShop plugin;
    private final ShopManager manager;

    public ShopPlaceholderExpansion(KwokkuShop plugin, ShopManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    @Override
    public String getIdentifier() {
        return "kwokkushop";
    }

    @Override
    public String getAuthor() {
        return "kwokku";
    }

    @Override
    public String getVersion() {
        return plugin.getDescription().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        String key = params.toLowerCase();
        if (key.equals("flashsale_time")) {
            return manager.getRemainingFlashSaleTime();
        }
        if (key.equals("flashsale_items")) {
            return manager.getFlashSaleItemsSummary();
        }
        if (key.equals("items_count")) {
            return String.valueOf(manager.getAllItems().size());
        }
        if (key.equals("categories_count")) {
            return String.valueOf(manager.getCategories().size());
        }
        if (key.equals("market_rate")) {
            return manager.getAverageMarketRateText();
        }
        if (key.equals("last_tx") && player != null) {
            return manager.getLastTransactionSummary(player.getUniqueId());
        }
        return null;
    }
}
