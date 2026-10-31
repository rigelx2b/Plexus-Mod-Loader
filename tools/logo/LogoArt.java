import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;

/**
 * Generates every raster of the Plexus Mod Loader logo from its two sources: {@code logo.svg} (the logo, no
 * background) and {@code tools/logo/logo-tile.svg} (the logo on its dark tile, for the launcher profile and the home
 * screen icon). The drawing below is those SVGs' shapes in their 512 x 512 coordinates.
 *
 * <p>Run from the repository root (Java 25, no dependencies): {@code java tools/logo/LogoArt.java}. It writes:
 *
 * <ul>
 *   <li>the website's icons, the logo without a background as the navbar's: {@code site/static/img/logo.svg} and {@code
 *       favicon.svg} (copies of {@code logo.svg}), {@code favicon.png} and {@code favicon-48x48.png} (48), {@code
 *       favicon-192x192.png} and {@code site/static/favicon.ico} (16, 32, 48); {@code apple-touch-icon.png} (180) is the
 *       tile, as iOS fills a home screen icon's transparent pixels with black; and {@code social-card.png} (1200 x
 *       630);
 *   <li>the loading marks: {@code plexus_cube.png} (120 frames of 32 x 32, in a 32 x 3840 sheet) for the game layers
 *       and the early window, where the chevrons turn once per loop around the still core, on a ring clear of it (the
 *       game layers and the early window show a frame every 60 ms, so one turn takes 7.2 seconds); Forge's
 *       and NeoForge's early
 *       screens: {@code forge_spinner.png} (32 frames of 128 x 128), {@code neoforge_spinner.png} (28 frames of 151 x
 *       128), {@code forge_logo.png} (589 x 94, the logo and PLEXUS);
 *   <li>the window icons {@code plexus_icon.png} (256 x 256) and {@code neoforge_icon.png} (100 x 100): the logo
 *       without a background, as large as fits the icon.
 * </ul>
 *
 * <p>Every raster draws the logo as large as fits its box ({@link #fitted}); the logo leaves a wide margin in its own
 * 512 x 512 square, which made it look small next to other apps' icons.
 *
 * <p>The file names of the loading marks are the ones the code reads (they held a spinning cube before).
 */
public final class LogoArt {

    private static final Path EARLY_SCREEN =
            Path.of("plexus-bridge-forge/src/main/resources/dev/plexusmodloader/compat/forge/earlyscreen");
    private static final Path EARLY_WINDOW =
            Path.of("plexus-early-window/src/main/resources/dev/plexusmodloader/earlywindow");
    private static final List<String> LAYER_VERSIONS = List.of("v26_1", "v26_2", "v26_3");
    private static final Path SITE_IMG = Path.of("site/static/img");

    public static void main(String[] args) throws IOException {
        Files.copy(Path.of("logo.svg"), SITE_IMG.resolve("logo.svg"), StandardCopyOption.REPLACE_EXISTING);
        Files.copy(Path.of("logo.svg"), SITE_IMG.resolve("favicon.svg"), StandardCopyOption.REPLACE_EXISTING);
        write(icon(48), SITE_IMG.resolve("favicon.png"));
        write(icon(48), SITE_IMG.resolve("favicon-48x48.png"));
        write(icon(192), SITE_IMG.resolve("favicon-192x192.png"));
        write(tile(180), SITE_IMG.resolve("apple-touch-icon.png"));
        Files.write(Path.of("site/static/favicon.ico"), ico(icon(16), icon(32), icon(48)));
        write(socialCard(), SITE_IMG.resolve("social-card.png"));

        BufferedImage overlay = sheet(120, 32, 32, 32);
        for (String version : LAYER_VERSIONS) {
            write(
                    overlay,
                    Path.of("plexus-game-" + version + "/src/main/resources/dev/plexusmodloader/game/layer/" + version
                            + "/client/plexus_cube.png"));
        }
        write(overlay, EARLY_WINDOW.resolve("plexus_cube.png"));
        write(icon(256), EARLY_WINDOW.resolve("plexus_icon.png"));
        write(icon(100), EARLY_SCREEN.resolve("neoforge_icon.png"));
        write(sheet(32, 128, 128, 96), EARLY_SCREEN.resolve("forge_spinner.png"));
        write(sheet(28, 151, 128, 96), EARLY_SCREEN.resolve("neoforge_spinner.png"));
        write(forgeLogo(), EARLY_SCREEN.resolve("forge_logo.png"));
    }

    /**
     * The logo on its tile, {@code size} pixels square: the logo fills the tile but for 4% each side, as {@code
     * logo-tile.svg}'s {@code translate(-93.48, -110.55) scale(1.3652)}.
     */
    static BufferedImage tile(int size) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = graphics(image);
        g.scale(size / 512.0, size / 512.0);
        g.setColor(new Color(0x0B0F19));
        g.fill(new RoundRectangle2D.Double(0, 0, 512, 512, 230, 230));
        g.translate(20, 20);
        fitted(g, 472, 0);
        g.dispose();
        return image;
    }

    /** The logo without a background, as large as fits {@code size} pixels square: the window and website icons. */
    static BufferedImage icon(int size) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = graphics(image);
        fitted(g, size, 0);
        g.dispose();
        return image;
    }

    // The logo's bounds with its strokes in its 512 x 512 coordinates; logo.svg's viewBox is this square plus a margin.
    private static final double LOGO_X = 101;
    private static final double LOGO_Y = 106;
    private static final double LOGO_WIDTH = 310;
    private static final double LOGO_HEIGHT = 325;

    /** Draws the logo centred in a square of {@code size} at the origin, as large as fits with 3% to spare each side. */
    static void fitted(Graphics2D g, double size, double wingTurn) {
        double scale = size * 0.94 / LOGO_HEIGHT;
        Graphics2D fit = (Graphics2D) g.create();
        fit.translate(
                (size - LOGO_WIDTH * scale) / 2 - LOGO_X * scale, (size - LOGO_HEIGHT * scale) / 2 - LOGO_Y * scale);
        fit.scale(scale, scale);
        logo(fit, wingTurn);
        fit.dispose();
    }

    // The chevrons' outer edge as they turn: their centreline is a hexagon of radius 150 around (256, 256), 50 wide.
    private static final double TURN_RADIUS = 175;

    /**
     * Draws the logo centred in a square of {@code size} at the origin, as large as the circle the turning chevrons
     * sweep fits with 1% to spare each side, so no frame cuts a chevron off.
     */
    static void turning(Graphics2D g, double size, double wingTurn) {
        double scale = size * 0.98 / (2 * TURN_RADIUS);
        Graphics2D fit = (Graphics2D) g.create();
        fit.translate(size / 2 - 256 * scale, size / 2 - 256 * scale);
        fit.scale(scale, scale);
        logo(fit, wingTurn);
        fit.dispose();
    }

    /**
     * A sheet of {@code count} frames of {@code width} x {@code height}, top to bottom, with the logo {@code logoSize}
     * pixels square in the middle of each; the chevrons turn a full circle around the still core over the sheet, so the
     * last frame leads into the first. They keep to the ring between radius 105 and 175 and the core within radius 84,
     * so they never cross it.
     */
    static BufferedImage sheet(int count, int width, int height, int logoSize) {
        BufferedImage image = new BufferedImage(width, height * count, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = graphics(image);
        for (int i = 0; i < count; i++) {
            Graphics2D frame = (Graphics2D) g.create();
            frame.translate((width - logoSize) / 2.0, height * i + (height - logoSize) / 2.0);
            turning(frame, logoSize, 2 * Math.PI * i / count);
            frame.dispose();
        }
        g.dispose();
        return image;
    }

    /** The logo and PLEXUS, in place of Forge's logo on its early screen. */
    static BufferedImage forgeLogo() {
        BufferedImage image = new BufferedImage(589, 94, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = graphics(image);
        BufferedImage word = word("PLEXUS", 11, Color.WHITE, new Color(0x1E1B4B));
        int logoSize = 94;
        int total = logoSize + 24 + word.getWidth();
        int x = (image.getWidth() - total) / 2;
        Graphics2D mark = (Graphics2D) g.create();
        mark.translate(x, 0);
        fitted(mark, logoSize, 0);
        mark.dispose();
        g.drawImage(word, x + logoSize + 24, (image.getHeight() - word.getHeight()) / 2, null);
        g.dispose();
        return image;
    }

    /** The website's card for links: the logo, the name and what it does, on the site's dark background. */
    static BufferedImage socialCard() {
        BufferedImage image = new BufferedImage(1200, 630, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = graphics(image);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 0, new Color(0x161A2E), 1200, 630, new Color(0x0B0F19)));
        g.fillRect(0, 0, 1200, 630);
        g.setPaint(new RadialGradientPaint(
                new Point2D.Double(980, 60),
                520,
                new float[] {0f, 1f},
                new Color[] {new Color(99, 102, 241, 90), new Color(99, 102, 241, 0)}));
        g.fillRect(0, 0, 1200, 630);
        g.setColor(new Color(255, 255, 255, 12));
        for (int x = 0; x <= 1200; x += 48) {
            g.drawLine(x, 0, x, 630);
        }
        for (int y = 0; y <= 630; y += 48) {
            g.drawLine(0, y, 1200, y);
        }
        Graphics2D mark = (Graphics2D) g.create();
        mark.translate(84, 130);
        fitted(mark, 150, 0);
        mark.dispose();
        g.setColor(Color.WHITE);
        g.setFont(font(Font.BOLD, 92));
        g.drawString("Plexus Mod Loader", 252, 236);
        g.setColor(new Color(0xC4B5FD));
        g.setFont(font(Font.BOLD, 40));
        g.drawString("One loader for Fabric, Quilt, NeoForge", 96, 360);
        g.drawString("and Forge mods", 96, 412);
        g.setColor(new Color(0x94A3B8));
        g.setFont(font(Font.BOLD, 30));
        g.drawString("Minecraft 26.1 – 26.3", 96, 494);
        g.dispose();
        return image;
    }

    private static Font font(int style, int size) {
        for (String name : List.of("Segoe UI", "Inter", "Helvetica Neue", "Arial")) {
            Font font = new Font(name, style, size);
            if (font.getFamily().equals(name)) {
                return font;
            }
        }
        return new Font(Font.SANS_SERIF, style, size);
    }

    /** The logo in 512 x 512 coordinates; the chevrons are turned by {@code wingTurn} radians around the core. */
    static void logo(Graphics2D g, double wingTurn) {
        Graphics2D wings = (Graphics2D) g.create();
        wings.rotate(wingTurn, 256, 256);
        wings.setStroke(new BasicStroke(50, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        wing(wings, new double[] {212.7, 131, 126.1, 181, 126.1, 281}, 212.7, 106, 126.1, 281, 0x22D3EE, 0x0284C7);
        wing(wings, new double[] {299.3, 131, 385.9, 181, 385.9, 281}, 299.3, 106, 385.9, 281, 0xC084FC, 0x6366F1);
        wing(wings, new double[] {169.4, 356, 256, 406, 342.6, 356}, 169.4, 356, 342.6, 406, 0x818CF8, 0x4F46E5);
        wings.dispose();
        Graphics2D core = (Graphics2D) g.create();
        Path2D hexagon = polygon(256, 176, 325, 216, 325, 296, 256, 336, 187, 296, 187, 216);
        core.setPaint(new LinearGradientPaint(
                new Point2D.Double(187, 176),
                new Point2D.Double(325, 336),
                new float[] {0f, 0.5f, 1f},
                new Color[] {new Color(0x22D3EE), new Color(0x818CF8), new Color(0x4F46E5)}));
        core.fill(hexagon);
        core.setStroke(new BasicStroke(8, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
        core.draw(hexagon);
        facet(core, polygon(256, 176, 325, 216, 256, 256), Color.WHITE, 0.28f);
        facet(core, polygon(256, 336, 187, 296, 256, 256), new Color(0x1E1B4B), 0.32f);
        core.dispose();
    }

    private static void wing(
            Graphics2D g, double[] points, double x1, double y1, double x2, double y2, int from, int to) {
        Path2D line = new Path2D.Double();
        line.moveTo(points[0], points[1]);
        for (int i = 2; i < points.length; i += 2) {
            line.lineTo(points[i], points[i + 1]);
        }
        g.setPaint(new LinearGradientPaint(
                new Point2D.Double(x1, y1),
                new Point2D.Double(x2, y2),
                new float[] {0f, 1f},
                new Color[] {new Color(from), new Color(to)}));
        g.draw(line);
    }

    private static void facet(Graphics2D g, Path2D shape, Color color, float opacity) {
        Graphics2D facet = (Graphics2D) g.create();
        facet.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, opacity));
        facet.setColor(color);
        facet.fill(shape);
        facet.setStroke(new BasicStroke(2, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
        facet.draw(shape);
        facet.dispose();
    }

    private static Path2D polygon(double... points) {
        Path2D shape = new Path2D.Double();
        shape.moveTo(points[0], points[1]);
        for (int i = 2; i < points.length; i += 2) {
            shape.lineTo(points[i], points[i + 1]);
        }
        shape.closePath();
        return shape;
    }

    // A 5 x 7 pixel font for the letters of PLEXUS, as on the early screens before.
    private static final java.util.Map<Character, String[]> GLYPHS = java.util.Map.of(
            'P', new String[] {"1111.", "1...1", "1...1", "1111.", "1....", "1....", "1...."},
            'L', new String[] {"1....", "1....", "1....", "1....", "1....", "1....", "11111"},
            'E', new String[] {"11111", "1....", "1....", "1111.", "1....", "1....", "11111"},
            'X', new String[] {"1...1", "1...1", ".1.1.", "..1..", ".1.1.", "1...1", "1...1"},
            'U', new String[] {"1...1", "1...1", "1...1", "1...1", "1...1", "1...1", ".111."},
            'S', new String[] {".1111", "1....", "1....", ".111.", "....1", "....1", "1111."});

    private static BufferedImage word(String text, int pixel, Color colour, Color shadow) {
        int letter = 5 * pixel;
        int width = text.length() * letter + (text.length() - 1) * pixel + pixel;
        BufferedImage image = new BufferedImage(width, 8 * pixel, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        for (int pass = 0; pass < 2; pass++) {
            int offset = pass == 0 ? pixel : 0;
            g.setColor(pass == 0 ? shadow : colour);
            for (int n = 0; n < text.length(); n++) {
                String[] rows = GLYPHS.get(text.charAt(n));
                for (int row = 0; row < rows.length; row++) {
                    for (int column = 0; column < 5; column++) {
                        if (rows[row].charAt(column) == '1') {
                            g.fillRect(
                                    n * (letter + pixel) + column * pixel + offset,
                                    row * pixel + offset,
                                    pixel,
                                    pixel);
                        }
                    }
                }
            }
        }
        g.dispose();
        return image;
    }

    private static Graphics2D graphics(BufferedImage image) {
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        return g;
    }

    private static byte[] png(BufferedImage image) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private static void write(BufferedImage image, Path target) throws IOException {
        Files.createDirectories(target.getParent());
        Files.write(target, png(image));
    }

    /** An ICO file of PNG images (Windows Vista and later, every browser). */
    private static byte[] ico(BufferedImage... images) throws IOException {
        List<byte[]> pngs = new ArrayList<>();
        for (BufferedImage image : images) {
            pngs.add(png(image));
        }
        int offset = 6 + 16 * images.length;
        int total = offset + pngs.stream().mapToInt(bytes -> bytes.length).sum();
        ByteBuffer out = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN);
        out.putShort((short) 0).putShort((short) 1).putShort((short) images.length);
        for (int i = 0; i < images.length; i++) {
            out.put((byte) images[i].getWidth()).put((byte) images[i].getHeight());
            out.put((byte) 0).put((byte) 0).putShort((short) 1).putShort((short) 32);
            out.putInt(pngs.get(i).length).putInt(offset);
            offset += pngs.get(i).length;
        }
        pngs.forEach(out::put);
        return out.array();
    }
}
