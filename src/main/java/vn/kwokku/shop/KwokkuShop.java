package vn.kwokku.shop;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Duration;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class KwokkuShop extends JavaPlugin {

    private static final int CURRENT_CONFIG_VERSION = 2;
    private static final Pattern HEX_PATTERN = Pattern.compile("&#([A-Fa-f0-9]{6})");
    private static final Pattern VERSION_PATTERN = Pattern.compile("\"version_number\"\\s*:\\s*\"([^\"]+)\"");

    private Economy economy;
    private ShopManager shopManager;
    private DecimalFormat moneyFormat;
    private String latestModrinthVersion;

    @Override
    public void onEnable() {
        prepareConfig();
        initMoneyFormat();

        if (!setupEconomy()) {
            getLogger().severe("Khong tim thay Vault hoac plugin kinh te (nhu EssentialsX)! Plugin se tam tat.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        this.shopManager = new ShopManager(this);
        this.shopManager.loadConfigData();

        ShopCommand commandHandler = new ShopCommand(this);
        registerCommand("shop", commandHandler);
        registerCommand("sell", commandHandler);

        getServer().getPluginManager().registerEvents(new ShopListener(this), this);

        checkModrinthUpdate();
        getLogger().info("KwokkuShop v" + getDescription().getVersion() + " da khoi dong thanh cong!");
    }

    @Override
    public void onDisable() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory() != null
                    && player.getOpenInventory().getTopInventory().getHolder() instanceof ShopManager.ShopHolder) {
                player.closeInventory();
            }
        }
        getLogger().info("KwokkuShop da tat an toan.");
    }

    private void prepareConfig() {
        saveDefaultConfig();
        reloadConfig();

        int version = getConfig().getInt("config-version", 1);
        if (version < CURRENT_CONFIG_VERSION) {
            File configFile = new File(getDataFolder(), "config.yml");
            File backupFile = new File(getDataFolder(), "config-backup-v" + version + ".yml");
            try {
                Files.copy(configFile.toPath(), backupFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                saveResource("config.yml", true);
                reloadConfig();
                getLogger().warning("Da nang cap config.yml len phien ban v" + CURRENT_CONFIG_VERSION
                        + ". Ban cu duoc sao luu tai: " + backupFile.getName());
            } catch (IOException e) {
                getLogger().warning("Khong the sao luu config.yml cu: " + e.getMessage());
            }
        } else {
            getConfig().options().copyDefaults(true);
            saveConfig();
        }
    }

    private void initMoneyFormat() {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.US);
        this.moneyFormat = new DecimalFormat("#,##0.##", symbols);
    }

    private void registerCommand(String name, ShopCommand executor) {
        PluginCommand cmd = getCommand(name);
        if (cmd != null) {
            cmd.setExecutor(executor);
            cmd.setTabCompleter(executor);
        }
    }

    private boolean setupEconomy() {
        if (getServer().getPluginManager().getPlugin("Vault") == null) {
            return false;
        }
        RegisteredServiceProvider<Economy> rsp = getServer().getServicesManager().getRegistration(Economy.class);
        if (rsp == null) {
            return false;
        }
        this.economy = rsp.getProvider();
        return this.economy != null;
    }

    public void reloadPlugin() {
        reloadConfig();
        this.shopManager.loadConfigData();
    }

    public Economy getEconomy() {
        return economy;
    }

    public ShopManager getShopManager() {
        return shopManager;
    }

    public String getLatestModrinthVersion() {
        return latestModrinthVersion;
    }

    public String color(String text) {
        if (text == null) {
            return "";
        }
        Matcher matcher = HEX_PATTERN.matcher(text);
        StringBuffer buffer = new StringBuffer();
        while (matcher.find()) {
            String hex = matcher.group(1);
            StringBuilder replacement = new StringBuilder("\u00A7x");
            for (char c : hex.toCharArray()) {
                replacement.append('\u00A7').append(c);
            }
            matcher.appendReplacement(buffer, replacement.toString());
        }
        matcher.appendTail(buffer);
        return ChatColor.translateAlternateColorCodes('&', buffer.toString());
    }

    public String formatMoney(double amount) {
        String symbol = getConfig().getString("currency-symbol", "$");
        boolean suffix = getConfig().getBoolean("currency-suffix", false);
        String formatted = moneyFormat.format(amount);
        return suffix ? (formatted + symbol) : (symbol + formatted);
    }

    public String getPrefix() {
        return color(getConfig().getString("prefix", "&#F59E0B&lKwokkuShop &8» &r"));
    }

    public String getMessage(String key, String fallback) {
        return getPrefix() + color(getConfig().getString("messages." + key, fallback));
    }

    public void playSound(Player player, Sound sound, float volume, float pitch) {
        if (player == null || sound == null) {
            return;
        }
        if (getConfig().getBoolean("sounds.enabled", true)) {
            player.playSound(player.getLocation(), sound, volume, pitch);
        }
    }

    private void checkModrinthUpdate() {
        if (!getConfig().getBoolean("update-checker.enabled", true)) {
            return;
        }
        String slug = getConfig().getString("update-checker.modrinth-slug", "kwokkushop");
        if (slug == null || slug.isBlank()) {
            return;
        }
        String currentVersion = getDescription().getVersion();

        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            try {
                HttpClient client = HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(5))
                        .build();
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create("https://api.modrinth.com/v2/project/" + slug + "/version"))
                        .header("User-Agent", "KwokkuShop/" + currentVersion + " (github.com/kwokku/KwokkuShop)")
                        .timeout(Duration.ofSeconds(5))
                        .GET()
                        .build();

                HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() == 200) {
                    Matcher matcher = VERSION_PATTERN.matcher(response.body());
                    if (matcher.find()) {
                        String remote = matcher.group(1);
                        if (!remote.equalsIgnoreCase(currentVersion) && isNewerVersion(remote, currentVersion)) {
                            this.latestModrinthVersion = remote;
                            getLogger().info("Da co ban cap nhat moi KwokkuShop v" + remote
                                    + " tren Modrinth: https://modrinth.com/plugin/" + slug);
                        }
                    }
                }
            } catch (Exception ignored) {
                // Bo qua neu server khong co ket noi mang hoac Modrinth tam gian doan
            }
        });
    }

    private boolean isNewerVersion(String remote, String current) {
        String[] rParts = remote.replaceAll("[^0-9.]", "").split("\\.");
        String[] cParts = current.replaceAll("[^0-9.]", "").split("\\.");
        int max = Math.max(rParts.length, cParts.length);
        for (int i = 0; i < max; i++) {
            int r = (i < rParts.length && !rParts[i].isEmpty()) ? parseSafeInt(rParts[i]) : 0;
            int c = (i < cParts.length && !cParts[i].isEmpty()) ? parseSafeInt(cParts[i]) : 0;
            if (r > c) return true;
            if (r < c) return false;
        }
        return false;
    }

    private int parseSafeInt(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
