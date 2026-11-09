import java.awt.Color;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * Generates every raster and SVG of the Plexus Mod Loader logo from its pixel-art sources in {@code tools/logo/pixel/}
 * (made with Aseprite, {@code plexus_logo.lua}): {@code plexus_logo.png} (the logo, 32 x 32, no background) and
 * {@code plexus_logo_tile_512.png} (the logo on its dark tile).
 *
 * <p>Run from the repository root (Java 25, no dependencies; the website's packages must be installed for the Galmuri
 * font, {@code npm --prefix site ci}): {@code java tools/logo/LogoArt.java}. It writes:
 *
 * <ul>
 *   <li>{@code logo.svg} (the repository's logo, README) and its copies {@code site/static/img/logo.svg} and {@code
 *       favicon.svg}: one square per pixel; {@code tools/logo/logo-tile.svg}, the logo on its tile;
 *   <li>the website's icons: {@code favicon.png} and {@code favicon-48x48.png} (48), {@code favicon-192x192.png},
 *       {@code site/static/favicon.ico} (16, 32, 48), {@code apple-touch-icon.png} (180, the tile, as iOS fills a home
 *       screen icon's transparent pixels with black), and {@code social-card.png} (1200 x 630, on the pixel-art night
 *       landscape, in the website's pixel font);
 *   <li>Forge's early screen logo {@code forge_logo.png} (589 x 94, the logo and PLEXUS);
 *   <li>the installer's icons {@code plexus_logo.png} and {@code plexus_logo_tile.png} (its window, tray and launcher
 *       profile icons are drawn from them, {@code ProfileIcon}).
 * </ul>
 *
 * <p>The loading marks ({@code plexus_cube.png}, {@code forge_spinner.png}, {@code neoforge_spinner.png}) and the
 * early windows' icons ({@code plexus_icon.png}, {@code neoforge_icon.png}) come from {@code plexus_loading.lua} and
 * {@code plexus_logo.lua} directly.
 *
 * <p>Scaling keeps the pixels square: by a whole number of times when the logo still fills most of its box
 * ({@link #fitted}), otherwise drawn 16 times larger and reduced smoothly, as for the 16 and 48 pixel icons.
 */
public final class LogoArt {

    private static final Path PIXEL = Path.of("tools/logo/pixel");
    private static final Path EARLY_SCREEN =
            Path.of("plexus-bridge-forge/src/main/resources/dev/plexusmodloader/compat/forge/earlyscreen");
    private static final Path INSTALLER =
            Path.of("plexus-installer/src/main/resources/dev/plexusmodloader/installer");
    private static final Path SITE_IMG = Path.of("site/static/img");
    private static final Path FONT = Path.of("site/node_modules/galmuri/dist/Galmuri11-Bold.ttf");
    private static final Path NIGHT = Path.of("site/static/img/brand/bg-dark.png");

    private static BufferedImage logo;
    private static BufferedImage tileArt;

    public static void main(String[] args) throws IOException, FontFormatException {
        logo = crop(ImageIO.read(PIXEL.resolve("plexus_logo.png").toFile()));
        tileArt = ImageIO.read(PIXEL.resolve("plexus_logo_tile_512.png").toFile());

        String svg = svg();
        Files.writeString(Path.of("logo.svg"), svg);
        Files.writeString(SITE_IMG.resolve("logo.svg"), svg);
        Files.writeString(SITE_IMG.resolve("favicon.svg"), svg);
        Files.writeString(Path.of("tools/logo/logo-tile.svg"), tileSvg());
        write(icon(48), SITE_IMG.resolve("favicon.png"));
        write(icon(48), SITE_IMG.resolve("favicon-48x48.png"));
        write(icon(192), SITE_IMG.resolve("favicon-192x192.png"));
        write(smooth(tileArt, 180, 180), SITE_IMG.resolve("apple-touch-icon.png"));
        Files.write(Path.of("site/static/favicon.ico"), ico(icon(16), icon(32), icon(48)));
        write(socialCard(), SITE_IMG.resolve("social-card.png"));

        write(forgeLogo(), EARLY_SCREEN.resolve("forge_logo.png"));

        Files.copy(PIXEL.resolve("plexus_logo.png"), INSTALLER.resolve("plexus_logo.png"),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        write(smooth(tileArt, 128, 128), INSTALLER.resolve("plexus_logo_tile.png"));
    }

    /** The logo cut to the box of its pixels (its source keeps a margin in the 32 x 32 square). */
    private static BufferedImage crop(BufferedImage source) {
        int x0 = source.getWidth(), y0 = source.getHeight(), x1 = -1, y1 = -1;
        for (int y = 0; y < source.getHeight(); y++) {
            for (int x = 0; x < source.getWidth(); x++) {
                if ((source.getRGB(x, y) >>> 24) != 0) {
                    x0 = Math.min(x0, x);
                    y0 = Math.min(y0, y);
                    x1 = Math.max(x1, x);
                    y1 = Math.max(y1, y);
                }
            }
        }
        return source.getSubimage(x0, y0, x1 - x0 + 1, y1 - y0 + 1);
    }

    /** The logo without a background, as large as fits {@code size} pixels square with 3% to spare each side. */
    static BufferedImage icon(int size) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        fitted(g, 0, 0, size, size);
        g.dispose();
        return image;
    }

    /**
     * Draws the logo centred in the box, as large as fits with 3% to spare: a whole number of times its size when that
     * still fills four fifths of the room, else smoothly reduced from 16 times its size.
     */
    static void fitted(Graphics2D g, int x, int y, int width, int height) {
        double room = Math.min(width * 0.94 / logo.getWidth(), height * 0.94 / logo.getHeight());
        int whole = (int) Math.floor(room);
        BufferedImage drawn;
        if (whole >= 1 && whole >= room * 0.8) {
            drawn = nearest(logo, whole);
        } else {
            drawn = smooth(
                    nearest(logo, 16),
                    (int) Math.round(logo.getWidth() * room),
                    (int) Math.round(logo.getHeight() * room));
        }
        g.drawImage(drawn, x + (width - drawn.getWidth()) / 2, y + (height - drawn.getHeight()) / 2, null);
    }

    private static BufferedImage nearest(BufferedImage source, int times) {
        BufferedImage image = new BufferedImage(
                source.getWidth() * times, source.getHeight() * times, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.drawImage(source, 0, 0, image.getWidth(), image.getHeight(), null);
        g.dispose();
        return image;
    }

    private static BufferedImage smooth(BufferedImage source, int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.drawImage(source.getScaledInstance(width, height, Image.SCALE_AREA_AVERAGING), 0, 0, null);
        g.dispose();
        return image;
    }

    /** The logo as SVG: one square per pixel (runs of one colour in a row merged), crisp at any size. */
    static String svg() {
        return "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 " + logo.getWidth() + " " + logo.getHeight()
                + "\" shape-rendering=\"crispEdges\">\n" + pixels(logo) + "</svg>\n";
    }

    /** The logo on its dark tile as SVG, the logo filling the tile but for about a seventh each side. */
    static String tileSvg() {
        int size = 40;
        double scale = 30.0 / Math.max(logo.getWidth(), logo.getHeight());
        double dx = (size - logo.getWidth() * scale) / 2;
        double dy = (size - logo.getHeight() * scale) / 2;
        return "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 " + size + " " + size
                + "\" shape-rendering=\"crispEdges\">\n<rect width=\"" + size + "\" height=\"" + size
                + "\" rx=\"9\" fill=\"#0b0f19\"/>\n<g transform=\"translate(" + fmt(dx) + " " + fmt(dy) + ") scale("
                + fmt(scale) + ")\">\n" + pixels(logo) + "</g>\n</svg>\n";
    }

    private static String fmt(double value) {
        return String.format(java.util.Locale.ROOT, "%.4f", value).replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    private static String pixels(BufferedImage image) {
        StringBuilder out = new StringBuilder();
        for (int y = 0; y < image.getHeight(); y++) {
            int x = 0;
            while (x < image.getWidth()) {
                int argb = image.getRGB(x, y);
                int run = 1;
                while (x + run < image.getWidth() && image.getRGB(x + run, y) == argb) {
                    run++;
                }
                if ((argb >>> 24) != 0) {
                    out.append(String.format("<rect x=\"%d\" y=\"%d\" width=\"%d\" height=\"1\" fill=\"#%06x\"", x, y,
                            run, argb & 0xFFFFFF));
                    int alpha = argb >>> 24;
                    if (alpha != 255) {
                        out.append(" fill-opacity=\"").append(fmt(alpha / 255.0)).append('"');
                    }
                    out.append("/>\n");
                }
                x += run;
            }
        }
        return out.toString();
    }

    /** The logo and PLEXUS, in place of Forge's logo on its early screen. */
    static BufferedImage forgeLogo() {
        BufferedImage image = new BufferedImage(589, 94, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        BufferedImage word = word("PLEXUS", 11, Color.WHITE, new Color(0x1E1B4B));
        BufferedImage mark = nearest(logo, Math.max(1, 90 / logo.getHeight()));
        int total = mark.getWidth() + 24 + word.getWidth();
        int x = (image.getWidth() - total) / 2;
        g.drawImage(mark, x, (image.getHeight() - mark.getHeight()) / 2, null);
        g.drawImage(word, x + mark.getWidth() + 24, (image.getHeight() - word.getHeight()) / 2, null);
        g.dispose();
        return image;
    }

    /**
     * The website's card for links: the logo, the name and what it does, in the website's pixel font on its night
     * landscape (5 times its 240 x 150 pixels), darkened on the left for the text.
     */
    static BufferedImage socialCard() throws IOException, FontFormatException {
        BufferedImage image = new BufferedImage(1200, 630, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        BufferedImage night = ImageIO.read(NIGHT.toFile());
        g.drawImage(nearest(night, 5), 0, -100, null);
        g.setPaint(new GradientPaint(0, 0, new Color(6, 7, 12, 215), 1000, 0, new Color(6, 7, 12, 40)));
        g.fillRect(0, 0, 1200, 630);
        BufferedImage mark = nearest(logo, 5);
        g.drawImage(mark, 84, 96, null);
        Font pixel = Font.createFont(Font.TRUETYPE_FONT, FONT.toFile());
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
        int textX = 84 + mark.getWidth() + 40;
        g.setColor(Color.WHITE);
        g.setFont(pixel.deriveFont(72f));
        g.drawString("Plexus", textX, 170);
        g.drawString("Mod Loader", textX, 250);
        g.setColor(new Color(0xC4B5FD));
        g.setFont(pixel.deriveFont(36f));
        g.drawString("One loader for Fabric, Quilt, NeoForge", 96, 392);
        g.drawString("and Forge mods", 96, 440);
        g.setColor(new Color(0xCBD5E1));
        g.setFont(pixel.deriveFont(24f));
        g.drawString("Minecraft 1.20.1 – 26.3", 96, 512);
        g.dispose();
        return image;
    }

    // A 5 x 7 pixel font for the letters of PLEXUS, as on the early screens before.
    private static final Map<Character, String[]> GLYPHS = Map.of(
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
