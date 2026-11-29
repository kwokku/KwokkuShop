package vn.kwokku.shop;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.ChatColor;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.text.DecimalFormat;

public final class KwokkuShop extends JavaPlugin {

    private Economy economy;
    private ShopManager shopManager;
    private final DecimalFormat moneyFormat = new DecimalFormat("#,##0.##");

    @Override
    public void onEnable() {
        saveDefaultConfig();

        if (!setupEconomy()) {
            getLogger().severe("Không tìm thấy plugin Vault hoặc plugin tiền tệ (như EssentialsX)! Đang tắt KwokkuShop...");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        this.shopManager = new ShopManager(this);
        this.shopManager.loadConfigData();

        ShopCommand commandHandler = new ShopCommand(this, shopManager);
        PluginCommand shopCmd = getCommand("shop");
        if (shopCmd != null) {
            shopCmd.setExecutor(commandHandler);
            shopCmd.setTabCompleter(commandHandler);
        }
        PluginCommand sellCmd = getCommand("sell");
        if (sellCmd != null) {
            sellCmd.setExecutor(commandHandler);
            sellCmd.setTabCompleter(commandHandler);
        }

        getServer().getPluginManager().registerEvents(new ShopListener(this, shopManager), this);
        getLogger().info("KwokkuShop v1.0.0 đã khởi động thành công!");
    }

    private boolean setupEconomy() {
        if (getServer().getPluginManager().getPlugin("Vault") == null) {
            return false;
        }
        RegisteredServiceProvider<Economy> rsp = getServer().getServicesManager().getRegistration(Economy.class);
        if (rsp == null) {
            return false;
        }
        economy = rsp.getProvider();
        return economy != null;
    }

    public Economy getEconomy() {
        return economy;
    }

    public ShopManager getShopManager() {
        return shopManager;
    }

    public String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text == null ? "" : text);
    }

    public String msg(String path) {
        String prefix = getConfig().getString("prefix", "&8[&6KwokkuShop&8] &r");
        String body = getConfig().getString("messages." + path, "");
        return color(prefix + body);
    }

    public String formatMoney(double amount) {
        String symbol = getConfig().getString("currency-symbol", "$");
        return symbol + moneyFormat.format(amount);
    }
}
