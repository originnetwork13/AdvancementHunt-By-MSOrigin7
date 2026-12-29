package dev.advancementhunt.discord;

import dev.advancementhunt.config.HuntConfig;
import org.bukkit.plugin.java.JavaPlugin;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Lightweight asynchronous Discord webhook notifier using JDK HttpClient.
 * Zero extra dependencies and never blocks the server main thread.
 */
public final class DiscordNotifier {

    private final JavaPlugin plugin;
    private final HuntConfig config;
    private final HttpClient httpClient;

    public DiscordNotifier(JavaPlugin plugin, HuntConfig config) {
        this.plugin = plugin;
        this.config = config;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    public void sendEmbed(String title, String description, int rgbColor) {
        if (!config.discordEnabled()) {
            return;
        }
        String url = config.discordWebhookUrl();
        String payload = """
                {
                  "username": "AdvancementHunt",
                  "embeds": [
                    {
                      "title": "%s",
                      "description": "%s",
                      "color": %d
                    }
                  ]
                }
                """.formatted(escapeJson(title), escapeJson(description), rgbColor);

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(8))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload))
                    .build();

            httpClient.sendAsync(request, HttpResponse.BodyHandlers.discarding())
                    .whenComplete((response, error) -> {
                        if (error != null) {
                            plugin.getLogger().warning("Discord webhook error: " + error.getMessage());
                        } else if (response != null && response.statusCode() >= 400) {
                            plugin.getLogger().warning("Discord webhook returned HTTP " + response.statusCode());
                        }
                    });
        } catch (IllegalArgumentException ex) {
            plugin.getLogger().warning("Invalid Discord webhook URL: " + ex.getMessage());
        }
    }

    private static String escapeJson(String input) {
        if (input == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(input.length() + 16);
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }
}
