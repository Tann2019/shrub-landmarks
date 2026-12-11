package shrub.landmarks;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.*;

/**
 * Landmarks: named places players add where they stand, shown as pins on the squaremap web
 * map, listed in chat by distance, and found with an action-bar compass (/landmark go).
 */
public final class ShrubLandmarks extends JavaPlugin implements Listener {
    private static final TextColor LM = TextColor.color(0x6FCF97);
    private static final String[] ARROWS = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};
    private static final String[] COMPASS = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};

    private Landmarks store;
    private MapLayer map;
    private final Map<UUID, Integer> guiding = new HashMap<>();

    // ------------------------------------------------------------------ lifecycle

    @Override
    public void onEnable() {
        saveDefaultConfig();
        store = new Landmarks(new File(getDataFolder(), "landmarks.json"));
        try {
            store.load();
        } catch (Exception e) {
            // keep the unreadable file under a name no later run will overwrite, or don't start at all
            File aside = new File(getDataFolder(), "landmarks.json.broken-" + System.currentTimeMillis());
            if (!new File(getDataFolder(), "landmarks.json").renameTo(aside)) {
                getLogger().severe("Couldn't read landmarks.json or move it aside, so ShrubLandmarks is NOT running: " + e);
                getServer().getPluginManager().disablePlugin(this);
                return;
            }
            getLogger().severe("Couldn't read landmarks.json - starting empty. The old file is kept as " + aside.getName() + ": " + e);
        }
        getServer().getPluginManager().registerEvents(this, this);
        startMap();
        Bukkit.getScheduler().runTaskTimer(this, this::guide, 10L, 10L);
        getLogger().info("ShrubLandmarks ready: " + store.all().size() + " landmarks" + (map == null ? " (squaremap not found - no web map pins)" : ", pinned on squaremap") + ".");
    }

    @Override
    public void onDisable() {
        if (map != null) map.disable();
        map = null;
    }

    private void startMap() {
        if (map != null) { map.disable(); map = null; }
        if (!getServer().getPluginManager().isPluginEnabled("squaremap")) return;
        try {
            map = new MapLayer(getConfig().getString("layer-name", "Landmarks"), getConfig().getInt("icon-size", 22));
            map.refresh(store.all());
        } catch (Throwable t) {
            getLogger().warning("Couldn't add the landmark layer to squaremap: " + t);
            map = null;
        }
    }

    private void changed() {
        try {
            store.save();
        } catch (Exception e) {
            getLogger().warning("Couldn't save landmarks.json: " + e);
        }
        if (map != null) map.refresh(store.all());
    }

    private void say(CommandSender to, Component msg) { to.sendMessage(Component.text("⚑ ", LM).append(msg)); }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) { guiding.remove(e.getPlayer().getUniqueId()); }

    // ------------------------------------------------------------------ who sees what

    private static boolean admin(CommandSender s) { return s.hasPermission("shrublandmarks.admin"); }

    private static boolean owns(CommandSender s, Landmarks.Landmark l) {
        return s instanceof Player p && p.getUniqueId().toString().equals(l.owner);
    }

    private static boolean visible(CommandSender s, Landmarks.Landmark l) { return !l.hidden || owns(s, l) || admin(s); }

    /** Exact name, else a unique start of a name, else a unique part of one. Null after saying why. */
    private Landmarks.Landmark find(CommandSender s, String name) {
        List<Landmarks.Landmark> seen = new ArrayList<>();
        for (Landmarks.Landmark l : store.all()) if (visible(s, l)) seen.add(l);
        for (Landmarks.Landmark l : seen) if (l.name.equalsIgnoreCase(name)) return l;
        String n = name.toLowerCase(Locale.ROOT);
        for (boolean anywhere : new boolean[]{false, true}) {
            List<Landmarks.Landmark> hits = new ArrayList<>();
            for (Landmarks.Landmark l : seen) {
                String ln = l.name.toLowerCase(Locale.ROOT);
                if (anywhere ? ln.contains(n) : ln.startsWith(n)) hits.add(l);
            }
            if (hits.size() == 1) return hits.get(0);
            if (hits.size() > 1) {
                List<String> names = new ArrayList<>();
                for (Landmarks.Landmark l : hits) names.add(l.name);
                say(s, Component.text("Which one? " + String.join(", ", names), NamedTextColor.YELLOW));
                return null;
            }
        }
        say(s, Component.text("No landmark called \"" + name + "\". /landmark list shows them.", NamedTextColor.RED));
        return null;
    }

    // ------------------------------------------------------------------ /landmark

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] args) {
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        String rest = args.length > 1 ? String.join(" ", Arrays.copyOfRange(args, 1, args.length)).trim() : "";
        switch (sub) {
            case "add", "set", "create" -> add(s, args);
            case "remove", "delete", "del" -> {
                if (rest.isEmpty()) { say(s, Component.text("/landmark remove <name>", NamedTextColor.GRAY)); return true; }
                Landmarks.Landmark l = find(s, rest);
                if (l == null) return true;
                if (!owns(s, l) && !admin(s)) { say(s, Component.text("That's " + l.ownerName + "'s landmark.", NamedTextColor.RED)); return true; }
                store.remove(l);
                guiding.values().removeIf(id -> id == l.id);
                changed();
                say(s, Component.text("Removed \"" + l.name + "\".", NamedTextColor.YELLOW));
            }
            case "move" -> {
                if (!(s instanceof Player p)) { s.sendMessage("Players only."); return true; }
                Landmarks.Landmark l = rest.isEmpty() ? null : find(s, rest);
                if (l == null) { if (rest.isEmpty()) say(s, Component.text("/landmark move <name> - moves it to where you stand", NamedTextColor.GRAY)); return true; }
                if (!owns(s, l) && !admin(s)) { say(s, Component.text("That's " + l.ownerName + "'s landmark.", NamedTextColor.RED)); return true; }
                Location at = p.getLocation();
                l.world = at.getWorld().getName();
                l.x = at.getBlockX(); l.y = at.getBlockY(); l.z = at.getBlockZ();
                changed();
                say(s, Component.text("Moved \"" + l.name + "\" to where you are.", NamedTextColor.GREEN));
            }
            case "private", "public", "hide", "show" -> {
                Landmarks.Landmark l = rest.isEmpty() ? null : find(s, rest);
                if (l == null) { if (rest.isEmpty()) say(s, Component.text("/landmark private <name> hides it from the map and other players; /landmark public <name> shows it again", NamedTextColor.GRAY)); return true; }
                if (!owns(s, l) && !admin(s)) { say(s, Component.text("That's " + l.ownerName + "'s landmark.", NamedTextColor.RED)); return true; }
                l.hidden = sub.equals("private") || sub.equals("hide");
                changed();
                say(s, Component.text("\"" + l.name + "\" is now " + (l.hidden ? "private: only you see it, and it's not on the web map." : "public and on the web map."), NamedTextColor.GREEN));
            }
            case "list", "near", "ls" -> list(s, rest);
            case "go", "track", "find", "guide" -> {
                if (!(s instanceof Player p)) { s.sendMessage("Players only."); return true; }
                if (rest.isEmpty()) { stopGuiding(p, true); return true; }
                Landmarks.Landmark l = find(s, rest);
                if (l == null) return true;
                guiding.put(p.getUniqueId(), l.id);
                say(p, Component.text("Guiding you to \"" + l.name + "\" - follow the arrow above your hotbar. ", NamedTextColor.GREEN)
                        .append(Component.text("[stop]", NamedTextColor.GRAY).clickEvent(ClickEvent.runCommand("/landmark stop"))));
            }
            case "stop" -> { if (s instanceof Player p) stopGuiding(p, true); }
            case "reload" -> {
                if (!admin(s)) { say(s, Component.text("That's for admins.", NamedTextColor.RED)); return true; }
                reloadConfig();
                startMap();
                s.sendMessage("ShrubLandmarks reloaded" + (map == null ? " (no squaremap)" : "") + ".");
            }
            default -> help(s);
        }
        return true;
    }

    private void help(CommandSender s) {
        s.sendMessage(Component.text("Landmarks", LM).append(Component.text(" - named places, pinned on the web map", NamedTextColor.GRAY)));
        s.sendMessage(Component.text(" /landmark add <type> <name>", NamedTextColor.WHITE).append(Component.text("  where you stand", NamedTextColor.GRAY)));
        StringBuilder kinds = new StringBuilder();
        for (Landmarks.Kind k : Landmarks.Kind.values()) kinds.append(kinds.isEmpty() ? "" : ", ").append(k.id());
        s.sendMessage(Component.text("   types: " + kinds, NamedTextColor.DARK_GRAY));
        s.sendMessage(Component.text(" /landmark list [type|player]", NamedTextColor.WHITE).append(Component.text("  nearest first", NamedTextColor.GRAY)));
        s.sendMessage(Component.text(" /landmark go <name>", NamedTextColor.WHITE).append(Component.text("  an arrow guides you there", NamedTextColor.GRAY)));
        s.sendMessage(Component.text(" /landmark private <name>", NamedTextColor.WHITE).append(Component.text("  only you see it", NamedTextColor.GRAY)));
        s.sendMessage(Component.text(" /landmark move <name>  /landmark remove <name>", NamedTextColor.WHITE));
    }

    private void add(CommandSender s, String[] args) {
        if (!(s instanceof Player p)) { s.sendMessage("Players only."); return; }
        Landmarks.Kind kind = args.length > 1 ? Landmarks.Kind.parse(args[1]) : null;
        if (kind == null || args.length < 3) {
            say(s, Component.text("/landmark add <type> <name>, e.g. /landmark add shop Bob's Emporium", NamedTextColor.GRAY));
            if (args.length > 1 && kind == null) help(s);
            return;
        }
        String name = clean(String.join(" ", Arrays.copyOfRange(args, 2, args.length)));
        int maxLen = getConfig().getInt("max-name-length", 32);
        if (name.isEmpty() || name.length() > maxLen) { say(s, Component.text("Names are 1-" + maxLen + " characters.", NamedTextColor.RED)); return; }
        if (store.byName(name) != null) { say(s, Component.text("There's already a landmark called \"" + name + "\".", NamedTextColor.RED)); return; }
        int max = getConfig().getInt("max-per-player", 20);
        if (!admin(s) && store.countOwned(p.getUniqueId()) >= max) { say(s, Component.text("You have " + max + " landmarks already - remove one first.", NamedTextColor.RED)); return; }
        Location at = p.getLocation();
        Landmarks.Landmark l = new Landmarks.Landmark();
        l.name = name;
        l.kind = kind;
        l.world = at.getWorld().getName();
        l.x = at.getBlockX(); l.y = at.getBlockY(); l.z = at.getBlockZ();
        l.owner = p.getUniqueId().toString();
        l.ownerName = p.getName();
        l.created = System.currentTimeMillis();
        store.add(l);
        changed();
        say(s, Component.text("Added " + kind.label.toLowerCase(Locale.ROOT) + " \"" + name + "\" here" + (map != null ? " - it's on the web map now." : "."), NamedTextColor.GREEN)
                .append(Component.text(" [make private]", NamedTextColor.GRAY).clickEvent(ClickEvent.runCommand("/landmark private " + name))));
    }

    /** Typed text made safe: no formatting codes or control characters, single spaces. */
    static String clean(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) if (c != '§' && c >= 0x20) b.append(c);
        return b.toString().trim().replaceAll("\\s+", " ");
    }

    private void list(CommandSender s, String filter) {
        Landmarks.Kind kind = Landmarks.Kind.parse(filter);
        boolean mine = filter.equalsIgnoreCase("mine");
        List<Landmarks.Landmark> shown = new ArrayList<>();
        for (Landmarks.Landmark l : store.all()) {
            if (!visible(s, l)) continue;
            if (kind != null && l.kind != kind) continue;
            if (mine && !owns(s, l)) continue;
            if (!filter.isEmpty() && kind == null && !mine && !l.ownerName.equalsIgnoreCase(filter)) continue;
            shown.add(l);
        }
        Player p = s instanceof Player pl ? pl : null;
        if (p != null) {
            Location at = p.getLocation();
            shown.sort(Comparator.comparingDouble(l -> l.distSq(at.getWorld(), at.getX(), at.getZ())));
        } else {
            shown.sort(Comparator.comparing(l -> l.name.toLowerCase(Locale.ROOT)));
        }
        if (shown.isEmpty()) {
            say(s, Component.text(filter.isEmpty() ? "No landmarks yet. /landmark add <type> <name> where you stand." : "No landmarks match \"" + filter + "\".", NamedTextColor.GRAY));
            return;
        }
        say(s, Component.text(shown.size() + (shown.size() == 1 ? " landmark" : " landmarks") + (p != null ? ", nearest first:" : ":"), NamedTextColor.WHITE));
        int limit = 12;
        for (int i = 0; i < shown.size() && i < limit; i++) s.sendMessage(line(shown.get(i), p));
        if (shown.size() > limit) s.sendMessage(Component.text(" …and " + (shown.size() - limit) + " more. Try /landmark list <type> or the web map.", NamedTextColor.GRAY));
    }

    private Component line(Landmarks.Landmark l, Player p) {
        Component where;
        if (p != null && p.getWorld().getName().equals(l.world)) {
            Location at = p.getLocation();
            double dist = Math.sqrt(l.distSq(at.getWorld(), at.getX(), at.getZ()));
            where = Component.text(distance(dist) + " " + COMPASS[sector(at.getX(), at.getZ(), l, 0)], NamedTextColor.GRAY);
        } else {
            where = Component.text(worldLabel(l.world), NamedTextColor.DARK_GRAY);
        }
        Component hover = Component.text(l.name, TextColor.color(l.kind.rgb))
                .append(Component.text("\n" + l.kind.label + " by " + l.ownerName + (l.hidden ? " (private)" : ""), NamedTextColor.GRAY))
                .append(Component.text("\nx " + l.x + ", y " + l.y + ", z " + l.z + " · " + worldLabel(l.world), NamedTextColor.WHITE))
                .append(Component.text("\nClick to be guided there", NamedTextColor.GREEN));
        return Component.text(" ■ ", TextColor.color(l.kind.rgb))
                .append(Component.text(l.name, NamedTextColor.WHITE))
                .append(Component.text("  " + l.kind.label + " · " + l.ownerName + (l.hidden ? " · private" : "") + " · ", NamedTextColor.DARK_GRAY))
                .append(where)
                .hoverEvent(HoverEvent.showText(hover))
                .clickEvent(ClickEvent.runCommand("/landmark go " + l.name));
    }

    private static String worldLabel(String world) {
        World w = Bukkit.getWorld(world);
        if (w == null) return world;
        return switch (w.getEnvironment()) {
            case NETHER -> "the Nether";
            case THE_END -> "the End";
            default -> "the Overworld";
        };
    }

    private static String distance(double blocks) {
        if (blocks >= 1000) return String.format(Locale.ROOT, "%.1f km", blocks / 1000.0);
        return Math.round(blocks) + " m";
    }

    /**
     * Which of 8 directions the landmark is in. With yaw = 0 it's a compass sector (index into
     * COMPASS, 0 = south); with the player's yaw it's relative to where they face (ARROWS, 0 = ahead).
     */
    private static int sector(double px, double pz, Landmarks.Landmark l, float yaw) {
        double dx = l.x + 0.5 - px, dz = l.z + 0.5 - pz;
        double bearing = Math.toDegrees(Math.atan2(-dx, dz));          // Minecraft yaw: 0 = south, 90 = west
        double rel = ((bearing - yaw) % 360 + 360) % 360;
        return (int) Math.round(rel / 45.0) % 8;
    }

    // ------------------------------------------------------------------ guiding

    private void stopGuiding(Player p, boolean tell) {
        if (guiding.remove(p.getUniqueId()) != null && tell) {
            p.sendActionBar(Component.empty());
            say(p, Component.text("Stopped guiding.", NamedTextColor.GRAY));
        }
    }

    private void guide() {
        double arrive = getConfig().getDouble("arrive-distance", 6);
        for (Iterator<Map.Entry<UUID, Integer>> it = guiding.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Integer> e = it.next();
            Player p = Bukkit.getPlayer(e.getKey());
            Landmarks.Landmark l = store.get(e.getValue());
            if (p == null || l == null) { it.remove(); continue; }
            if (!visible(p, l)) {                      // made private since
                it.remove();
                p.sendActionBar(Component.empty());
                say(p, Component.text("That landmark is private now, so guiding stopped.", NamedTextColor.GRAY));
                continue;
            }
            Location at = p.getLocation();
            if (!at.getWorld().getName().equals(l.world)) {
                p.sendActionBar(Component.text(l.name + " is in " + worldLabel(l.world) + " (x " + l.x + ", z " + l.z + ")", NamedTextColor.YELLOW));
                continue;
            }
            double dist = Math.sqrt(l.distSq(at.getWorld(), at.getX(), at.getZ()));
            if (dist <= arrive) {
                it.remove();
                p.sendActionBar(Component.text("You've arrived at " + l.name, NamedTextColor.GREEN));
                p.playSound(p, org.bukkit.Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 1.2f);
                continue;
            }
            int dy = l.y - at.getBlockY();
            String height = Math.abs(dy) < 8 ? "" : dy > 0 ? "  ▲ " + dy + " up" : "  ▼ " + (-dy) + " down";
            p.sendActionBar(Component.text(ARROWS[sector(at.getX(), at.getZ(), l, at.getYaw())] + " ", NamedTextColor.GOLD)
                    .append(Component.text(l.name, TextColor.color(l.kind.rgb)))
                    .append(Component.text("  " + distance(dist) + height, NamedTextColor.WHITE)));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String alias, String[] args) {
        String a = args[args.length - 1].toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            out.addAll(List.of("add", "list", "go", "stop", "private", "move", "remove"));
            if (admin(s)) out.add("reload");
        } else if (args.length == 2 && args[0].equalsIgnoreCase("add")) {
            for (Landmarks.Kind k : Landmarks.Kind.values()) out.add(k.id());
        } else if (args.length == 2 && args[0].equalsIgnoreCase("list")) {
            out.add("mine");
            for (Landmarks.Kind k : Landmarks.Kind.values()) out.add(k.id());
        } else if (args.length >= 2 && List.of("go", "track", "find", "guide", "remove", "delete", "move", "private", "public").contains(args[0].toLowerCase(Locale.ROOT))) {
            // complete whole names, even with spaces: offer what the typed words so far could become
            String typed = String.join(" ", Arrays.copyOfRange(args, 1, args.length)).toLowerCase(Locale.ROOT);
            int skip = typed.lastIndexOf(' ') + 1;
            boolean editing = !args[0].equalsIgnoreCase("go") && !args[0].equalsIgnoreCase("track") && !args[0].equalsIgnoreCase("find") && !args[0].equalsIgnoreCase("guide");
            for (Landmarks.Landmark l : store.all()) {
                if (!visible(s, l) || (editing && !owns(s, l) && !admin(s))) continue;
                if (l.name.toLowerCase(Locale.ROOT).startsWith(typed)) out.add(l.name.substring(Math.min(skip, l.name.length())));
            }
            return out;
        }
        out.removeIf(o -> !o.toLowerCase(Locale.ROOT).startsWith(a));
        return out;
    }
}
