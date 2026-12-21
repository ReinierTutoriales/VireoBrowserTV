import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Properties;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import javax.imageio.ImageIO;

/** Verify the approved About artwork and export the TV banner. */
class BrandImages {
    static Path root;
    static boolean check;

    public static void main(String[] args) throws Exception {
        root = Path.of(args[0]);
        check = args.length > 1 && args[1].equals("--check");
        Path artwork = root.resolve("assets/brand/approved-source.png");
        byte[] bytes = Files.readAllBytes(artwork);
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
        if (!HexFormat.of().formatHex(digest).equals("7f7a4166828ad1d1c32cc252e2424817dd87b5be14831167cdb185d04c804772"))
            throw new IllegalStateException("Review the wordmark bounds before changing the source");
        BufferedImage source = ImageIO.read(new java.io.ByteArrayInputStream(bytes));
        // The first letter starts at x=340. Keep the original type and caption together.
        BufferedImage letters = source.getSubimage(340, 120, 580, 272);
        Properties emblem = new Properties();
        try (var stream = Files.newInputStream(root.resolve("assets/brand/emblem.properties"))) {
            emblem.load(stream);
        }
        emit("drawable-xxxhdpi/brand_lockup.png", render(letters, emblem, 1280, 548, 1, false));
        BufferedImage banner = render(letters, emblem, 640, 360, 0.45, true);
        // Ignore faint edge pixels when measuring visible artwork against VireoFlux.
        var bounds = new java.awt.Rectangle(0, 0, -1, -1);
        for (int y = 0; y < banner.getHeight(); y++) {
            for (int x = 0; x < banner.getWidth(); x++) {
                if ((banner.getRGB(x, y) >>> 8 & 255) > 85) {
                    bounds.add(x + 1, y + 1);
                    bounds.add(x, y);
                }
            }
        }
        if (!bounds.equals(new java.awt.Rectangle(65, 91, 516, 178)))
            throw new IllegalStateException("Unexpected TV artwork bounds: " + bounds);
        emit("drawable-nodpi/tv_banner_art.png", banner);
        System.out.println(check ? "Brand assets verified." : "Brand assets generated.");
    }

    static BufferedImage render(BufferedImage letters, Properties emblem, int width, int height, double scale, boolean launcher) {
        BufferedImage output = new BufferedImage(width, height,
            launcher ? BufferedImage.TYPE_INT_RGB : BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = output.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            if (launcher) {
                // Source coordinates are relative to the original 580 x 272 lettering crop.
                drawLine(g, letters, 0, 93, 287.5, 46, 115, 329.0 / 573);
                drawLine(g, letters, 93, 106, 269, 145.5, 179.5, 59.0 / 81);
                drawLine(g, letters, 199, 73, 259, 237.5, 244, 50.0 / 61);
            } else {
                g.setColor(Color.BLACK);
                g.fill(new RoundRectangle2D.Double(4, 5, 1272, 538, 380, 380));
                var text = java.awt.geom.AffineTransform.getTranslateInstance(489, 104);
                text.scale(1.25, 1.25);
                g.drawImage(letters, text, null);
            }
            // Center the shared emblem using VireoFlux reference coordinates.
            g.translate(width / 2.0, height / 2.0);
            g.scale(scale, scale);
            g.translate(-640, -274);
            double radius = Double.parseDouble(emblem.getProperty("outer"));
            double inner = Double.parseDouble(emblem.getProperty("inner"));
            double center = Double.parseDouble(emblem.getProperty("center"));
            g.translate(268, 274);
            g.scale(195 / radius, 195 / radius);
            g.setColor(Color.decode("#" + emblem.getProperty("color")));
            Area ring = new Area(new Ellipse2D.Double(-radius, -radius, radius * 2, radius * 2));
            ring.subtract(new Area(new Ellipse2D.Double(-inner, -inner, inner * 2, inner * 2)));
            g.fill(ring);
            g.translate(-center, -center);
            String[] points = emblem.getProperty("points").split(",");
            Path2D mark = new Path2D.Double();
            mark.moveTo(Double.parseDouble(points[0]), Double.parseDouble(points[1]));
            for (int i = 2; i < points.length; i += 2)
                mark.lineTo(Double.parseDouble(points[i]), Double.parseDouble(points[i + 1]));
            mark.closePath();
            g.fill(mark);
        } finally { g.dispose(); }
        return output;
    }

    private static void drawLine(Graphics2D g, BufferedImage letters, int top, int height,
                                 double sourceX, double sourceY, double targetY, double scale) {
        var transform = java.awt.geom.AffineTransform.getTranslateInstance(416.5, targetY);
        transform.scale(scale, scale);
        transform.translate(-sourceX, top - sourceY);
        g.drawImage(letters.getSubimage(0, top, letters.getWidth(), height), transform, null);
    }

    static void emit(String name, BufferedImage image) throws Exception {
        Path path = root.resolve("app/src/main/res/" + name);
        if (check) {
            if (!Files.isRegularFile(path)) throw new IllegalStateException("Missing " + name);
            BufferedImage actual = ImageIO.read(path.toFile());
            int w = image.getWidth(), h = image.getHeight();
            if (actual.getWidth() != w || actual.getHeight() != h
                || !Arrays.equals(actual.getRGB(0, 0, w, h, null, 0, w), image.getRGB(0, 0, w, h, null, 0, w)))
                throw new IllegalStateException("Regenerate " + name);
        } else {
            Files.createDirectories(path.getParent());
            ImageIO.write(image, "png", path.toFile());
        }
    }
}
