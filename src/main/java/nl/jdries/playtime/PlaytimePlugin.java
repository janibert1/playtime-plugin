package nl.jdries.playtime;

import com.google.gson.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.entity.Wolf;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityTameEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.*;
import java.util.*;
import java.util.stream.*;

public class PlaytimePlugin extends JavaPlugin implements Listener {

    private File tamesFile;
    private JsonObject tamesData = new JsonObject();

    @Override
    public void onEnable() {
        getDataFolder().mkdirs();
        tamesFile = new File(getDataFolder(), "wolf_tames.json");
        loadTames();
        getServer().getPluginManager().registerEvents(this, this);
        getCommand("playtime").setExecutor(new PlaytimeCmd());
        getCommand("playtop").setExecutor(new PlaytopCmd());
    }

    @Override
    public void onDisable() {
        saveTames();
    }

    // ── Wolf tame tracking ────────────────────────────────────────────────────

    @EventHandler
    public void onTame(EntityTameEvent event) {
        if (!(event.getEntity() instanceof Wolf)) return;
        if (!(event.getOwner() instanceof Player p)) return;
        String uuid = p.getUniqueId().toString();
        int count = tamesData.has(uuid) ? tamesData.get(uuid).getAsInt() : 0;
        tamesData.addProperty(uuid, count + 1);
        saveTames();
    }

    private void loadTames() {
        if (!tamesFile.exists()) return;
        try (FileReader r = new FileReader(tamesFile)) {
            tamesData = JsonParser.parseReader(r).getAsJsonObject();
        } catch (Exception e) {
            getLogger().warning("Could not load wolf_tames.json: " + e.getMessage());
        }
    }

    private void saveTames() {
        try (FileWriter w = new FileWriter(tamesFile)) {
            new GsonBuilder().setPrettyPrinting().create().toJson(tamesData, w);
        } catch (Exception e) {
            getLogger().warning("Could not save wolf_tames.json: " + e.getMessage());
        }
    }

    // ── Stats helpers ─────────────────────────────────────────────────────────

    private File statsDir() {
        // Paper 26.x stores the overworld at <level>/dimensions/minecraft/overworld/
        // but stats remain at <level>/players/stats/ — go up 3 levels from getWorldFolder()
        org.bukkit.World ow = getServer().getWorlds().stream()
            .filter(w -> w.getEnvironment() == org.bukkit.World.Environment.NORMAL)
            .findFirst().orElse(null);
        if (ow != null) {
            File wf = ow.getWorldFolder().getAbsoluteFile();
            // If path ends with .../dimensions/minecraft/overworld, go up 3
            if (wf.getName().equals("overworld")) {
                File levelDir = wf.getParentFile().getParentFile().getParentFile();
                return new File(levelDir, "players/stats");
            }
            // Old layout: world folder IS the level dir
            return new File(wf, "players/stats");
        }
        // Fallback: plugins/PlaytimeStats/ → plugins/ → server_root/ → world/players/stats
        return new File(getDataFolder().getParentFile().getParentFile(), "world/players/stats");
    }

    /** Returns UUID → name from usercache.json + whitelist.json */
    Map<String, String> uuidNames() {
        Map<String, String> result = new LinkedHashMap<>();
        for (String fname : new String[]{"usercache.json", "whitelist.json"}) {
            File f = new File(fname);
            if (!f.exists()) continue;
            try (FileReader r = new FileReader(f)) {
                for (JsonElement el : JsonParser.parseReader(r).getAsJsonArray()) {
                    JsonObject obj = el.getAsJsonObject();
                    result.putIfAbsent(obj.get("uuid").getAsString(),
                                       obj.get("name").getAsString());
                }
            } catch (Exception ignored) {}
        }
        return result;
    }

    /** Playtime in ticks (minecraft:play_time) for a given UUID string */
    long ticksForUuid(String uuid) {
        File f = new File(statsDir(), uuid + ".json");
        if (!f.exists()) return 0;
        try (FileReader r = new FileReader(f)) {
            JsonObject custom = JsonParser.parseReader(r)
                .getAsJsonObject().getAsJsonObject("stats")
                .getAsJsonObject("minecraft:custom");
            if (custom != null && custom.has("minecraft:play_time"))
                return custom.get("minecraft:play_time").getAsLong();
        } catch (Exception ignored) {}
        return 0;
    }

    /** Find UUID for a player name by searching usercache + whitelist */
    String uuidForName(String name) {
        for (Map.Entry<String, String> e : uuidNames().entrySet())
            if (e.getValue().equalsIgnoreCase(name)) return e.getKey();
        return null;
    }

    /** Sorted leaderboard of (name, ticks), largest first */
    List<Map.Entry<String, Long>> leaderboard() {
        Map<String, String> names = uuidNames();
        List<Map.Entry<String, Long>> rows = new ArrayList<>();
        File dir = statsDir();
        if (!dir.exists()) return rows;
        for (File f : Objects.requireNonNull(dir.listFiles((d, n) -> n.endsWith(".json")))) {
            String uuid = f.getName().replace(".json", "");
            String name = names.get(uuid);
            if (name == null) continue;
            long t = ticksForUuid(uuid);
            if (t > 0) rows.add(Map.entry(name, t));
        }
        rows.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
        return rows;
    }

    static String fmt(long ticks) {
        long s = ticks / 20;
        long d = s / 86400, h = (s % 86400) / 3600, m = (s % 3600) / 60;
        if (d > 0) return d + "d " + h + "h " + m + "m";
        if (h > 0) return h + "h " + m + "m";
        return m + "m";
    }

    // ── Commands ──────────────────────────────────────────────────────────────

    private class PlaytimeCmd implements CommandExecutor {
        @Override
        public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
            String targetName;
            if (args.length == 0) {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage("Specify a player name.");
                    return true;
                }
                targetName = p.getName();
            } else {
                targetName = args[0];
            }

            String uuid = uuidForName(targetName);
            if (uuid == null) {
                sender.sendMessage(Component.text("Player not found: " + targetName, NamedTextColor.RED));
                return true;
            }
            long ticks = ticksForUuid(uuid);
            boolean self = sender instanceof Player p && p.getName().equalsIgnoreCase(targetName);
            String who = self ? "Your" : targetName + "'s";
            sender.sendMessage(Component.text()
                .append(Component.text("⏱ ", NamedTextColor.GOLD))
                .append(Component.text(who + " playtime: ", NamedTextColor.YELLOW))
                .append(Component.text(fmt(ticks), NamedTextColor.WHITE).decorate(TextDecoration.BOLD))
                .build());
            return true;
        }
    }

    private class PlaytopCmd implements CommandExecutor {
        @Override
        public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
            int count = 10;
            if (args.length > 0) {
                try { count = Math.min(Math.max(Integer.parseInt(args[0]), 1), 20); }
                catch (NumberFormatException ignored) {}
            }
            List<Map.Entry<String, Long>> board = leaderboard();
            if (board.isEmpty()) {
                sender.sendMessage(Component.text("No playtime data yet.", NamedTextColor.GRAY));
                return true;
            }
            String[] medals = {"🥇", "🥈", "🥉"};
            sender.sendMessage(Component.text("─── ⏱ Playtime Top " + Math.min(count, board.size()) + " ───",
                NamedTextColor.GOLD).decorate(TextDecoration.BOLD));
            for (int i = 0; i < Math.min(count, board.size()); i++) {
                String rank = i < 3 ? medals[i] : "#" + (i + 1);
                Map.Entry<String, Long> row = board.get(i);
                sender.sendMessage(Component.text()
                    .append(Component.text(rank + " ", NamedTextColor.YELLOW))
                    .append(Component.text(row.getKey(), NamedTextColor.WHITE))
                    .append(Component.text(" — " + fmt(row.getValue()), NamedTextColor.GRAY))
                    .build());
            }
            return true;
        }
    }
}
