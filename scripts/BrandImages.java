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

/** Verify the approved About artwork and export the TV banner. */
class BrandImages {
    static Path root;
    static boolean check;

    public static void main(String[] args) throws Exception {
        root = Path.of(args[0]);
        check = args.length > 1 && args[1].equals("--check");
        Path artwork = root.resolve("app/src/main/res/drawable-xxxhdpi/brand_lockup.png");
        byte[] bytes = Files.readAllBytes(artwork);
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
        if (!HexFormat.of().formatHex(digest).equals("3daaad5be97b866efd44fd453d80f54ac726736cb7d074989b37cac1cddada30"))
            throw new IllegalStateException("The About logo differs from the approved 1280 x 548 artwork");
        BufferedImage lockup = ImageIO.read(new java.io.ByteArrayInputStream(bytes));
        // TV launchers provide their own card mask. Retain an opaque 16:9 canvas.
        emit("mipmap-xxxhdpi/tv_banner.png", fit(lockup, 640, 360, 576.0 * 548 / 1280, Color.BLACK));
        System.out.println(check ? "Approved About artwork and TV banner verified." : "Lossless PNG resources generated.");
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
