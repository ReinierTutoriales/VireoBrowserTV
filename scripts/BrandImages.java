import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import javax.imageio.ImageIO;

/** Build-time exports from the approved wordmark and shared vector geometry. */
class BrandImages {
    static Path root;
    static boolean check;

    public static void main(String[] args) throws Exception {
        root = Path.of(args[0]);
        check = args.length > 1 && args[1].equals("--check");
        byte[] bytes = Files.readAllBytes(root.resolve("assets/brand/approved-source.png"));
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        if (!hash.equals("7f7a4166828ad1d1c32cc252e2424817dd87b5be14831167cdb185d04c804772"))
            throw new IllegalStateException("Review the approved artwork and emblem bounds before regenerating.");
        BufferedImage source = ImageIO.read(new java.io.ByteArrayInputStream(bytes));
        if (source.getWidth() != 1024 || source.getHeight() != 441)
            throw new IllegalStateException("Unexpected artwork dimensions");
        java.util.Properties emblem = new java.util.Properties();
        try (var input = Files.newInputStream(root.resolve("assets/brand/emblem.properties"))) {
            emblem.load(input);
        }
        BufferedImage lockup = new BufferedImage(1280, 548, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = lockup.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            var outline = new java.awt.geom.RoundRectangle2D.Double(4, 5, 1272, 538, 380, 380);
            g.setColor(Color.BLACK);
            g.fill(outline);
            g.setClip(outline);
            // Keep only the original wordmark. The old oval emblem and its glow are excluded.
            g.clip(new java.awt.geom.Rectangle2D.Double(425, 0, 855, 548));
            g.drawImage(source, AffineTransform.getScaleInstance(1.25, 1.25), null);
            g.setClip(outline);
            g.translate(96.25, 107.125);
            g.scale(0.64453125, 0.64453125);
            g.setColor(Color.decode("#" + emblem.getProperty("color")));
            double center = Double.parseDouble(emblem.getProperty("center"));
            double outer = Double.parseDouble(emblem.getProperty("outer"));
            double inner = Double.parseDouble(emblem.getProperty("inner"));
            var ring = new java.awt.geom.Area(new java.awt.geom.Ellipse2D.Double(
                center - outer, center - outer, outer * 2, outer * 2));
            ring.subtract(new java.awt.geom.Area(new java.awt.geom.Ellipse2D.Double(
                center - inner, center - inner, inner * 2, inner * 2)));
            g.fill(ring);
            String[] points = emblem.getProperty("points").split(",");
            var mark = new java.awt.geom.Path2D.Double();
            mark.moveTo(Double.parseDouble(points[0]), Double.parseDouble(points[1]));
            for (int i = 2; i < points.length; i += 2)
                mark.lineTo(Double.parseDouble(points[i]), Double.parseDouble(points[i + 1]));
            mark.closePath();
            g.fill(mark);
        } finally { g.dispose(); }
        emit("drawable-xxxhdpi/brand_lockup.png", lockup);
        // TV launchers provide their own card mask. Retain an opaque 16:9 canvas.
        emit("mipmap-xxxhdpi/tv_banner.png", fit(lockup, 640, 360, 576.0 * 548 / 1280, Color.BLACK));
        System.out.println(check ? "Artwork pixels match the approved wordmark and shared emblem." : "Lossless PNG resources generated.");
    }

    static BufferedImage fit(BufferedImage input, int width, int height, double contentHeight, Color backdrop) {
        if (contentHeight > height || input.getWidth() * contentHeight / input.getHeight() > width)
            throw new IllegalArgumentException("Artwork exceeds canvas");
        BufferedImage output = new BufferedImage(width, height,
            backdrop != null ? BufferedImage.TYPE_INT_RGB : BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = output.createGraphics();
        try {
            if (backdrop != null) {
                graphics.setColor(backdrop);
                graphics.fillRect(0, 0, width, height);
            }
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setRenderingHint(RenderingHints.KEY_ALPHA_INTERPOLATION, RenderingHints.VALUE_ALPHA_INTERPOLATION_QUALITY);
            double scale = contentHeight / input.getHeight();
            AffineTransform transform = AffineTransform.getTranslateInstance(
                (width - input.getWidth() * scale) / 2, (height - contentHeight) / 2);
            transform.scale(scale, scale);
            graphics.drawImage(input, transform, null);
        } finally { graphics.dispose(); }
        return output;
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
