package vn.kwokku.shop;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class KwokkuShop extends JavaPlugin {

    private static final int CURRENT_CONFIG_VERSION = 5;
    private static final Pattern HEX_PATTERN = Pattern.compile("&#([A-Fa-f0-9]{6})");
    private static final Pattern VERSION_PATTERN = Pattern.compile("\"version_number\"\\s*:\\s*\"([^\"]+)\"");

    private Economy economy;
    private ShopManager shopManager;
    private DecimalFormat moneyFormat;
    private String latestModrinthVersion;
    private BukkitTask flashSaleTask;

    private String currentLang = "vi";
    private FileConfiguration langConfig;

    @Override
    public void onEnable() {
        prepareConfig();
        loadLanguageFiles();
        initMoneyFormat();

        if (!setupEconomy()) {
            getLogger().severe("Vault or an economy plugin (e.g. EssentialsX) was not found! Disabling KwokkuShop.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        this.shopManager = new ShopManager(this);
        this.shopManager.loadConfigData();
        this.shopManager.refreshFlashSales(false);
        startFlashSaleScheduler();

        ShopCommand commandHandler = new ShopCommand(this);
        registerCommand("shop", commandHandler);
        registerCommand("sell", commandHandler);

        getServer().getPluginManager().registerEvents(new ShopListener(this), this);

        checkModrinthUpdate();
        getLogger().info("KwokkuShop v" + getDescription().getVersion() + " enabled! (Language: " + currentLang + ")");
    }

    @Override
    public void onDisable() {
        if (this.flashSaleTask != null) {
            this.flashSaleTask.cancel();
            this.flashSaleTask = null;
        }
        if (this.shopManager != null) {
            this.shopManager.closeAllShopMenusSafely(null);
        } else {
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (player.getOpenInventory() != null
                        && player.getOpenInventory().getTopInventory().getHolder() instanceof ShopManager.ShopHolder) {
                    player.closeInventory();
                }
            }
        }
        getLogger().info("KwokkuShop disabled safely.");
    }

    private void startFlashSaleScheduler() {
        if (this.flashSaleTask != null) {
            this.flashSaleTask.cancel();
        }
        this.flashSaleTask = Bukkit.getScheduler().runTaskTimer(this, () -> {
            if (shopManager == null) return;
            if (!getConfig().getBoolean("flash-sale.enabled", true)) return;

            if (System.currentTimeMillis() >= shopManager.getNextFlashSaleResetMillis()) {
                shopManager.refreshFlashSales(getConfig().getBoolean("flash-sale.broadcast", true));
            }
        }, 20L, 20L);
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
                getLogger().warning("Upgraded config.yml to v" + CURRENT_CONFIG_VERSION
                        + ". Old config backed up to: " + backupFile.getName());
            } catch (IOException e) {
                getLogger().warning("Could not backup old config.yml: " + e.getMessage());
            }
        } else {
            getConfig().options().copyDefaults(true);
            saveConfig();
        }
    }

    public void loadLanguageFiles() {
        saveDefaultLangResource("lang/messages_vi.yml");
        saveDefaultLangResource("lang/messages_en.yml");

        String configured = getConfig().getString("language", "vi");
        if (configured == null) configured = "vi";
        configured = configured.toLowerCase(Locale.ROOT).trim();
        if (!configured.equals("vi") && !configured.equals("en")) {
            configured = "vi";
        }
        this.currentLang = configured;

        File langFile = new File(getDataFolder(), "lang/messages_" + currentLang + ".yml");
        YamlConfiguration loaded = YamlConfiguration.loadConfiguration(langFile);
        try (InputStream defStream = getResource("lang/messages_" + currentLang + ".yml")) {
            if (defStream != null) {
                YamlConfiguration defConfig = YamlConfiguration.loadConfiguration(
                        new InputStreamReader(defStream, StandardCharsets.UTF_8));
                loaded.setDefaults(defConfig);
                loaded.options().copyDefaults(true);
                try {
                    loaded.save(langFile);
                } catch (IOException ignored) {
                }
            }
        } catch (IOException ignored) {
        }
        this.langConfig = loaded;
    }

    private void saveDefaultLangResource(String resourcePath) {
        File outFile = new File(getDataFolder(), resourcePath);
        if (!outFile.exists()) {
            outFile.getParentFile().mkdirs();
            saveResource(resourcePath, false);
        }
    }

    public boolean setLanguage(String lang) {
        if (lang == null) return false;
        String norm = lang.toLowerCase(Locale.ROOT).trim();
        if (norm.equals("vietnamese") || norm.equals("vn")) norm = "vi";
        if (norm.equals("english") || norm.equals("eng")) norm = "en";
        if (!norm.equals("vi") && !norm.equals("en")) {
            return false;
        }
        getConfig().set("language", norm);
        saveConfig();
        loadLanguageFiles();

        if (this.shopManager != null) {
            this.shopManager.loadConfigData();
            this.shopManager.recalculateFlashSalePrices();
            String langLabel = norm.equals("vi") ? "Tiếng Việt (vi)" : "English (en)";
            String notice = getMessage("lang-gui-closed",
                    "&eNgôn ngữ cửa hàng vừa được đổi sang &b%lang%&e. Vui lòng mở lại &f/shop&e!")
                    .replace("%lang%", langLabel);
            this.shopManager.closeAllShopMenusSafely(notice);
        }
        return true;
    }

    public String getCurrentLang() {
        return currentLang;
    }

    public String tr(String path, String fallback) {
        if (langConfig != null && langConfig.contains(path)) {
            return langConfig.getString(path, fallback);
        }
        return fallback;
    }

    public List<String> trList(String path) {
        if (langConfig != null && langConfig.contains(path)) {
            return langConfig.getStringList(path);
        }
        return Collections.emptyList();
    }

    public String getPrefix() {
        return color(tr("prefix", "&#F59E0B&lKwokkuShop &8» &r"));
    }

    public String getMessage(String key, String fallback) {
        return getPrefix() + color(tr("messages." + key, fallback));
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
        loadLanguageFiles();
        this.shopManager.loadConfigData();
        this.shopManager.recalculateFlashSalePrices();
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
                            getLogger().info("New version available: KwokkuShop v" + remote
                                    + " on Modrinth: https://modrinth.com/plugin/" + slug);
                        }
                    }
                }
            } catch (Exception ignored) {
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
