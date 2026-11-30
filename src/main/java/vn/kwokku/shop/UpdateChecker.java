package vn.kwokku.shop;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class UpdateChecker implements Listener {

    private final KwokkuShop plugin;
    private final ShopManager manager;
    private volatile String latestVersion = null;

    private static final Pattern VERSION_PATTERN = Pattern.compile("\"version_number\"\\s*:\\s*\"([^\"]+)\"");

    public UpdateChecker(KwokkuShop plugin, ShopManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    public void checkForUpdates() {
        String slug = plugin.getConfig().getString("update-checker.modrinth-slug", "kwokkushop");
        String current = plugin.getDescription().getVersion();

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                URI uri = URI.create("https://api.modrinth.com/v2/project/" + slug + "/version");
                HttpURLConnection conn = (HttpURLConnection) uri.toURL().openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(5000);
                conn.setRequestProperty("User-Agent", "kwokku/KwokkuShop/" + current);

                if (conn.getResponseCode() != 200) return;

                StringBuilder sb = new StringBuilder();
                try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        sb.append(line);
                    }
                }

                Matcher m = VERSION_PATTERN.matcher(sb.toString());
                if (m.find()) {
                    String found = m.group(1).replaceFirst("^[vV]", "");
                    if (isNewerVersion(found, current)) {
                        this.latestVersion = found;
                        plugin.getLogger().info("New version available: KwokkuShop v" + found + " (Current: v" + current + ")");
                    }
                }
            } catch (Exception ignored) {
            }
        });
    }

    @EventHandler
    public void onAdminJoin(PlayerJoinEvent event) {
        if (latestVersion == null) return;
        Player player = event.getPlayer();
        if (!player.hasPermission("kwokkushop.admin") && !player.isOp()) return;

        String current = plugin.getDescription().getVersion();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;
            player.sendMessage(manager.msg("messages.prefix") + manager.msg("messages.update-available")
                    .replace("%latest%", latestVersion)
                    .replace("%current%", current));
        }, 40L);
    }

    private boolean isNewerVersion(String remote, String local) {
        String[] rParts = remote.replaceAll("[^0-9.]", "").split("\\.");
        String[] lParts = local.replaceAll("[^0-9.]", "").split("\\.");
        int len = Math.max(rParts.length, lParts.length);
        for (int i = 0; i < len; i++) {
            int r = i < rParts.length && !rParts[i].isEmpty() ? Integer.parseInt(rParts[i]) : 0;
            int l = i < lParts.length && !lParts[i].isEmpty() ? Integer.parseInt(lParts[i]) : 0;
            if (r > l) return true;
            if (r < l) return false;
        }
        return false;
    }
}
