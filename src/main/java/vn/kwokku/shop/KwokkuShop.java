package vn.kwokku.shop;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

public class KwokkuShop extends JavaPlugin {

    private Economy economy;
    private ShopManager shopManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        if (!setupEconomy()) {
            getLogger().severe("Vault or an Economy plugin was not found! Disabling KwokkuShop.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        this.shopManager = new ShopManager(this);
        this.shopManager.loadAll();

        getServer().getPluginManager().registerEvents(new ShopListener(this, shopManager), this);
        SellCommand sellCommand = new SellCommand(this, shopManager);
        getServer().getPluginManager().registerEvents(sellCommand, this);

        ShopCommand shopCommand = new ShopCommand(this, shopManager);
        if (getCommand("shop") != null) {
            getCommand("shop").setExecutor(shopCommand);
            getCommand("shop").setTabCompleter(shopCommand);
        }
        if (getCommand("sell") != null) {
            getCommand("sell").setExecutor(sellCommand);
            getCommand("sell").setTabCompleter(sellCommand);
        }

        // Lịch tự xoay vòng Flash Sale mỗi 60 phút
        long intervalTicks = Math.max(1, getConfig().getInt("flash-sale.interval-minutes", 60)) * 60L * 20L;
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            if (getConfig().getBoolean("flash-sale.enabled", true)) {
                shopManager.rotateFlashSales();
                if (getConfig().getBoolean("flash-sale.broadcast", true)) {
                    Bukkit.broadcastMessage(shopManager.msg("messages.prefix") + shopManager.msg("messages.flash-sale-reset"));
                }
            }
        }, intervalTicks, intervalTicks);

        getLogger().info("KwokkuShop v1.3.0 enabled! Loaded " + shopManager.getAllItems().size() + " items across "
                + shopManager.getCategories().size() + " categories.");
    }

    private boolean setupEconomy() {
        if (getServer().getPluginManager().getPlugin("Vault") == null) return false;
        RegisteredServiceProvider<Economy> rsp = getServer().getServicesManager().getRegistration(Economy.class);
        if (rsp == null) return false;
        economy = rsp.getProvider();
        return economy != null;
    }

    public Economy getEconomy() {
        return economy;
    }

    public ShopManager getShopManager() {
        return shopManager;
    }
}
