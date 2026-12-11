package shrub.landmarks;

import org.bukkit.Bukkit;
import org.bukkit.World;
import xyz.jpenilla.squaremap.api.BukkitAdapter;
import xyz.jpenilla.squaremap.api.Key;
import xyz.jpenilla.squaremap.api.Point;
import xyz.jpenilla.squaremap.api.SimpleLayerProvider;
import xyz.jpenilla.squaremap.api.Squaremap;
import xyz.jpenilla.squaremap.api.SquaremapProvider;
import xyz.jpenilla.squaremap.api.marker.Marker;
import xyz.jpenilla.squaremap.api.marker.MarkerOptions;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

/**
 * The "Landmarks" layer on the squaremap web map: one pin per public landmark, coloured by
 * type. Only this class touches squaremap, so the plugin still works without it.
 * The web map is public, so everything players typed is HTML-escaped.
 */
final class MapLayer {
    private static final Key LAYER = Key.of("shrub_landmarks");

    private final Squaremap api = SquaremapProvider.get();
    private final Map<String, SimpleLayerProvider> layers = new HashMap<>();   // world name -> layer
    private final int size;

    MapLayer(String label, int size) {
        this.size = size;
        for (Landmarks.Kind k : Landmarks.Kind.values()) {
            Key key = icon(k);
            if (api.iconRegistry().hasEntry(key)) api.iconRegistry().unregister(key);
            api.iconRegistry().register(key, pin(k));
        }
        for (World w : Bukkit.getWorlds()) {
            api.getWorldIfEnabled(BukkitAdapter.worldIdentifier(w)).ifPresent(mw -> {
                if (mw.layerRegistry().hasEntry(LAYER)) mw.layerRegistry().unregister(LAYER);
                SimpleLayerProvider p = SimpleLayerProvider.builder(label).showControls(true).defaultHidden(false)
                        .layerPriority(5).zIndex(250).build();
                mw.layerRegistry().register(LAYER, p);
                layers.put(w.getName(), p);
            });
        }
    }

    private static Key icon(Landmarks.Kind k) { return Key.of("shrub_landmark_" + k.id()); }

    /** Redraws every pin. Cheap: a few dozen markers, and squaremap writes the file on its own schedule. */
    void refresh(Collection<Landmarks.Landmark> all) {
        for (SimpleLayerProvider p : layers.values()) p.clearMarkers();
        for (Landmarks.Landmark l : all) {
            if (l.hidden) continue;
            SimpleLayerProvider p = layers.get(l.world);
            if (p == null) continue;
            String html = "<b>" + esc(l.name) + "</b><br>" + l.kind.label + " · " + esc(l.ownerName)
                    + "<br><span style=\"opacity:.7\">x " + l.x + ", z " + l.z + "</span>";
            Marker m = Marker.icon(Point.of(l.x + 0.5, l.z + 0.5), Point.of(0, -size), Point.of(size / 2.0, size), icon(l.kind), size, size)
                    .markerOptions(MarkerOptions.builder().hoverTooltip(html).clickTooltip(html));
            p.addMarker(Key.of("lm_" + l.id), m);
        }
    }

    void disable() {
        for (World w : Bukkit.getWorlds()) {
            api.getWorldIfEnabled(BukkitAdapter.worldIdentifier(w)).ifPresent(mw -> {
                if (mw.layerRegistry().hasEntry(LAYER)) mw.layerRegistry().unregister(LAYER);
            });
        }
        for (Landmarks.Kind k : Landmarks.Kind.values()) {
            if (api.iconRegistry().hasEntry(icon(k))) api.iconRegistry().unregister(icon(k));
        }
        layers.clear();
    }

    static String esc(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) {
            switch (c) {
                case '<' -> b.append("&lt;");
                case '>' -> b.append("&gt;");
                case '&' -> b.append("&amp;");
                case '"' -> b.append("&quot;");
                case '\'' -> b.append("&#39;");
                default -> b.append(c);
            }
        }
        return b.toString();
    }

    // ------------------------------------------------------------------ the pins

    /** A map pin in the type's colour with a simple white symbol, drawn at 64 px (the map scales it down). */
    static BufferedImage pin(Landmarks.Kind kind) {
        BufferedImage img = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        Color fill = new Color(kind.rgb);
        Area shape = new Area(new Ellipse2D.Double(10, 3, 44, 44));
        Path2D tip = new Path2D.Double();
        tip.moveTo(14, 34);
        tip.lineTo(50, 34);
        tip.lineTo(32, 62);
        tip.closePath();
        shape.add(new Area(tip));
        g.setColor(fill);
        g.fill(shape);
        g.setStroke(new BasicStroke(3f));
        g.setColor(fill.darker().darker());
        g.draw(shape);

        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(3.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        switch (kind) {
            case BASE -> {                          // a house
                g.fillPolygon(new int[]{19, 32, 45}, new int[]{26, 13, 26}, 3);
                g.fillRect(23, 25, 18, 13);
                g.setColor(fill);
                g.fillRect(29, 30, 6, 8);
            }
            case SHOP -> {                          // a shopping bag
                g.draw(new Arc2D.Double(26, 12, 12, 14, 0, 180, Arc2D.OPEN));
                g.fill(new RoundRectangle2D.Double(21, 19, 22, 18, 5, 5));
            }
            case FARM -> {                          // a sprout
                g.drawLine(32, 38, 32, 20);
                g.fill(rotated(new Ellipse2D.Double(32, 17, 13, 7), -35, 32, 21));
                g.fill(rotated(new Ellipse2D.Double(19, 23, 13, 7), 35, 32, 27));
            }
            case PORTAL -> {                        // a portal frame
                g.draw(new RoundRectangle2D.Double(24, 12, 16, 26, 3, 3));
                g.setColor(new Color(255, 255, 255, 120));
                g.fillRect(27, 15, 10, 20);
            }
            case VILLAGE -> {                       // a bell
                Path2D bell = new Path2D.Double();
                bell.moveTo(21, 34);
                bell.curveTo(25, 31, 23, 15, 32, 14);
                bell.curveTo(41, 15, 39, 31, 43, 34);
                bell.closePath();
                g.fill(bell);
                g.fill(new Ellipse2D.Double(29, 34, 6, 5));
            }
            case BUILD -> g.fill(star(32, 25, 13, 5.5));
            case SPOT -> g.fill(new Ellipse2D.Double(25, 18, 14, 14));
        }
        g.dispose();
        return img;
    }

    private static Shape rotated(Shape s, double degrees, double cx, double cy) {
        return AffineTransform.getRotateInstance(Math.toRadians(degrees), cx, cy).createTransformedShape(s);
    }

    private static Shape star(double cx, double cy, double outer, double inner) {
        Path2D p = new Path2D.Double();
        for (int i = 0; i < 10; i++) {
            double r = i % 2 == 0 ? outer : inner, a = Math.PI / 5 * i - Math.PI / 2;
            if (i == 0) p.moveTo(cx + r * Math.cos(a), cy + r * Math.sin(a));
            else p.lineTo(cx + r * Math.cos(a), cy + r * Math.sin(a));
        }
        p.closePath();
        return p;
    }
}
