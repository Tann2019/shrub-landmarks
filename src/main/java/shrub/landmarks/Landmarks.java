package shrub.landmarks;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import org.bukkit.Material;
import org.bukkit.World;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;

/** All landmarks, kept in memory and saved to landmarks.json after every change. */
final class Landmarks {

    enum Kind {
        BASE("Base", 0x3B82F6, Material.RED_BED),
        SHOP("Shop", 0xF59E0B, Material.EMERALD),
        FARM("Farm", 0x22C55E, Material.WHEAT),
        PORTAL("Portal", 0x8B5CF6, Material.OBSIDIAN),
        VILLAGE("Village", 0x14B8A6, Material.BELL),
        BUILD("Build", 0xEF4444, Material.BRICKS),
        SPOT("Spot", 0x6B7280, Material.COMPASS);

        final String label;
        final int rgb;
        final Material icon;

        Kind(String label, int rgb, Material icon) { this.label = label; this.rgb = rgb; this.icon = icon; }

        String id() { return name().toLowerCase(Locale.ROOT); }

        static Kind parse(String s) {
            for (Kind k : values()) if (k.id().equalsIgnoreCase(s)) return k;
            return null;
        }
    }

    static final class Landmark {
        int id;
        String name;
        Kind kind = Kind.SPOT;
        String world;
        int x, y, z;
        String owner;           // UUID
        String ownerName;
        long created;
        boolean hidden;         // private: only the owner sees it, and it's not on the map

        double distSq(World w, double px, double pz) {
            if (!world.equals(w.getName())) return Double.MAX_VALUE;
            double dx = x + 0.5 - px, dz = z + 0.5 - pz;
            return dx * dx + dz * dz;
        }
    }

    private static final class Saved {
        int nextId = 1;
        List<Landmark> landmarks = new ArrayList<>();
    }

    private final File file;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private Saved data = new Saved();

    Landmarks(File file) { this.file = file; }

    void load() throws IOException {
        if (!file.exists()) return;
        try (Reader r = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
            Saved s = gson.fromJson(r, Saved.class);
            if (s != null) data = s;
        }
        if (data.landmarks == null) data.landmarks = new ArrayList<>();
        data.landmarks.removeIf(l -> l.kind == null || l.name == null || l.world == null);
    }

    void save() throws IOException {
        file.getParentFile().mkdirs();
        File tmp = new File(file.getPath() + ".tmp");
        try (Writer w = new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8)) {
            gson.toJson(data, w);
        }
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    List<Landmark> all() { return Collections.unmodifiableList(data.landmarks); }

    Landmark get(int id) {
        for (Landmark l : data.landmarks) if (l.id == id) return l;
        return null;
    }

    Landmark add(Landmark l) {
        l.id = data.nextId++;
        data.landmarks.add(l);
        return l;
    }

    void remove(Landmark l) { data.landmarks.remove(l); }

    Landmark byName(String name) {
        for (Landmark l : data.landmarks) if (l.name.equalsIgnoreCase(name)) return l;
        return null;
    }

    long countOwned(UUID owner) {
        return data.landmarks.stream().filter(l -> owner.toString().equals(l.owner)).count();
    }
}
