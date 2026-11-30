package vn.kwokku.shop;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

public class KwokkuShop extends JavaPlugin {

    private static final int LATEST_CONFIG_VERSION = 7;

    private Economy economy;
    private ShopManager shopManager;
    private SellCommand sellCommand;
    private UpdateChecker updateChecker;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        backupConfigIfNeeded();

        if (!setupEconomy()) {
            getLogger().severe("Vault or an Economy plugin was not found! Disabling KwokkuShop.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        this.shopManager = new ShopManager(this);
        this.shopManager.loadAll();

        this.sellCommand = new SellCommand(this, shopManager);
        getServer().getPluginManager().registerEvents(new ShopListener(this, shopManager, sellCommand), this);
        getServer().getPluginManager().registerEvents(sellCommand, this);

        ShopCommand shopCommand = new ShopCommand(this, shopManager, sellCommand);
        if (getCommand("shop") != null) {
            getCommand("shop").setExecutor(shopCommand);
            getCommand("shop").setTabCompleter(shopCommand);
        }
        if (getCommand("sell") != null) {
            getCommand("sell").setExecutor(sellCommand);
            getCommand("sell").setTabCompleter(sellCommand);
        }

        Bukkit.getScheduler().runTaskTimer(this, () -> shopManager.tickFlashSale(), 20L, 20L);
        Bukkit.getScheduler().runTaskTimer(this, () -> shopManager.recoverMarketSupply(), 1200L, 1200L);

        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            try {
                new ShopPlaceholderExpansion(this, shopManager).register();
                getLogger().info("Hooked into PlaceholderAPI successfully!");
            } catch (Throwable t) {
                getLogger().warning("Could not register PlaceholderAPI expansion: " + t.getMessage());
            }
        }

        this.updateChecker = new UpdateChecker(this, shopManager);
        getServer().getPluginManager().registerEvents(updateChecker, this);
        if (getConfig().getBoolean("update-checker.enabled", true)) {
            updateChecker.checkForUpdates();
        }

        getLogger().info("KwokkuShop v" + getDescription().getVersion() + " enabled! Loaded "
                + shopManager.getAllItems().size() + " items across "
                + shopManager.getCategories().size() + " categories.");
    }

    private void backupConfigIfNeeded() {
        int currentVer = getConfig().getInt("config-version", 1);
        if (currentVer < LATEST_CONFIG_VERSION) {
            File cfgFile = new File(getDataFolder(), "config.yml");
            File backupFile = new File(getDataFolder(), "config-backup-v" + currentVer + ".yml");
            try {
                if (cfgFile.exists()) {
                    Files.copy(cfgFile.toPath(), backupFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    getLogger().info("Backed up old config.yml to " + backupFile.getName());
                }
            } catch (IOException e) {
                getLogger().warning("Could not backup old config.yml: " + e.getMessage());
            }

            migrateCategorySlot("ores", 11, 12);
            migrateCategorySlot("farming", 13, 13);
            migrateCategorySlot("building_blocks", 15, 14);
            migrateCategorySlot("mob_drops", 29, 21);
            migrateCategorySlot("redstone_tech", 30, 22);
            migrateCategorySlot("utilities_rares", 33, 23);

            String oldScuteMat = getConfig().getString("categories.mob_drops.items.scute.material");
            if ("SCUTE".equalsIgnoreCase(oldScuteMat)) {
                getConfig().set("categories.mob_drops.items.scute.material", "TURTLE_SCUTE");
            }

            if (!getConfig().contains("dynamic-economy.enabled")) {
                getConfig().set("dynamic-economy.enabled", true);
                getConfig().set("dynamic-economy.threshold-items", 192);
                getConfig().set("dynamic-economy.sell-step-items", 64);
                getConfig().set("dynamic-economy.sell-drop-per-step", 0.03);
                getConfig().set("dynamic-economy.max-sell-drop", 0.45);
                getConfig().set("dynamic-economy.buy-step-items", 64);
                getConfig().set("dynamic-economy.buy-surge-per-step", 0.025);
                getConfig().set("dynamic-economy.max-buy-surge", 0.50);
                getConfig().set("dynamic-economy.recovery-items-per-minute", 32);
                getConfig().set("dynamic-economy.max-buy-per-transaction", 2304);
            }

            if (!getConfig().contains("update-checker.enabled")) {
                getConfig().set("update-checker.enabled", true);
                getConfig().set("update-checker.modrinth-slug", "kwokkushop");
            }

            // Bổ sung các vật phẩm mới từ config.yml mặc định vào config.yml hiện có mà không ghi đè giá/mục người dùng đã sửa
            mergeNewDefaultItems();

            getConfig().set("config-version", LATEST_CONFIG_VERSION);
            saveConfig();
        }
    }

    private void mergeNewDefaultItems() {
        try (InputStream defStream = getResource("config.yml")) {
            if (defStream == null) return;
            YamlConfiguration defCfg = YamlConfiguration.loadConfiguration(new InputStreamReader(defStream, StandardCharsets.UTF_8));
            ConfigurationSection defCats = defCfg.getConfigurationSection("categories");
            if (defCats == null) return;

            for (String catId : defCats.getKeys(false)) {
                ConfigurationSection defItems = defCats.getConfigurationSection(catId + ".items");
                if (defItems == null) continue;
                for (String itemId : defItems.getKeys(false)) {
                    String itemPath = "categories." + catId + ".items." + itemId;
                    if (!getConfig().contains(itemPath)) {
                        getConfig().set(itemPath, defItems.getConfigurationSection(itemId));
                    }
                }
            }
        } catch (IOException ignored) {}
    }

    private void migrateCategorySlot(String catId, int oldSlot, int newSlot) {
        String path = "categories." + catId + ".slot";
        if (getConfig().contains(path) && getConfig().getInt(path) == oldSlot) {
            getConfig().set(path, newSlot);
        }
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
