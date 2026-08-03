import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;

/**
 * Build-time tool that draws the homepage background image.
 *
 * <p>Run with: {@code java tools/GenerateBackground.java}</p>
 *
 * <p>The artwork is generated rather than downloaded so that the repository owns
 * the asset outright - there is no third-party image licence to attribute, and
 * the file lives inside the project directory alongside the code, as the brief
 * requires. A fixed random seed makes the output reproducible: re-running the
 * tool always produces the identical image.</p>
 */
public final class GenerateBackground {

    private static final int WIDTH = 1600;
    private static final int HEIGHT = 1000;
    private static final long SEED = 20260803L;

    public static void main(String[] args) throws Exception {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

        paintSky(g);
        paintGlow(g);
        paintShelves(g);
        paintVignette(g);

        g.dispose();

        File output = new File(args.length > 0 ? args[0]
                : "src/main/resources/images/library_background.png");
        File parent = output.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IllegalStateException("Could not create " + parent);
        }
        ImageIO.write(image, "png", output);
        System.out.println("Wrote " + output.getAbsolutePath()
                + " (" + WIDTH + "x" + HEIGHT + ", " + output.length() / 1024 + " KB)");

        // Touching Graphics2D starts the AWT toolkit, whose threads are not
        // daemons; exit explicitly so the tool does not hang after writing.
        System.exit(0);
    }

    /** Deep navy vertical gradient behind everything. */
    private static void paintSky(Graphics2D g) {
        g.setPaint(new GradientPaint(
                0, 0, new Color(0x0A1020),
                0, HEIGHT, new Color(0x172A45)));
        g.fillRect(0, 0, WIDTH, HEIGHT);
    }

    /** Warm reading-lamp glow, high on the left. */
    private static void paintGlow(Graphics2D g) {
        RadialGradientPaint glow = new RadialGradientPaint(
                new Point2D.Float(WIDTH * 0.28f, HEIGHT * 0.18f),
                WIDTH * 0.55f,
                new float[]{0.0f, 0.45f, 1.0f},
                new Color[]{
                        new Color(255, 196, 120, 60),
                        new Color(255, 170, 90, 22),
                        new Color(0, 0, 0, 0)});
        g.setPaint(glow);
        g.fillRect(0, 0, WIDTH, HEIGHT);
    }

    /**
     * Rows of book spines in silhouette across the lower half. Colours are drawn
     * from a muted palette and kept dark so that white interface text placed over
     * the image stays legible.
     */
    private static void paintShelves(Graphics2D g) {
        Random random = new Random(SEED);

        Color[] palette = {
                new Color(0x8C3B4A), new Color(0x3F6B7D), new Color(0x7A6136),
                new Color(0x4C5B8A), new Color(0x64614F), new Color(0x7D4A63),
                new Color(0x3E6B58), new Color(0x8A5A3C)
        };

        int shelfCount = 4;
        int shelfHeight = 150;
        int firstShelfTop = HEIGHT - (shelfCount * shelfHeight) - 20;

        for (int shelf = 0; shelf < shelfCount; shelf++) {
            int baseline = firstShelfTop + (shelf + 1) * shelfHeight;

            // Books further back sit lower in the frame and fade out.
            float depthAlpha = 0.30f + 0.13f * shelf;

            int x = -20 + random.nextInt(30);
            while (x < WIDTH) {
                int bookWidth = 16 + random.nextInt(30);
                int bookHeight = 70 + random.nextInt(58);
                int gap = random.nextInt(4);

                Color colour = palette[random.nextInt(palette.length)];
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, depthAlpha));
                g.setColor(colour);

                // A few spines lean, as they do on a real shelf.
                boolean leaning = random.nextInt(14) == 0;
                if (leaning) {
                    java.awt.geom.AffineTransform saved = g.getTransform();
                    g.rotate(Math.toRadians(random.nextBoolean() ? 7 : -7), x, baseline);
                    g.fill(new RoundRectangle2D.Float(
                            x, baseline - bookHeight, bookWidth, bookHeight, 3, 3));
                    g.setTransform(saved);
                } else {
                    g.fill(new RoundRectangle2D.Float(
                            x, baseline - bookHeight, bookWidth, bookHeight, 3, 3));
                }

                // Highlight band across the spine, suggesting a title label.
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, depthAlpha * 0.45f));
                g.setColor(colour.brighter());
                g.fill(new Rectangle2D.Float(
                        x + 2, baseline - bookHeight * 0.62f, bookWidth - 4, bookHeight * 0.10f));

                x += bookWidth + gap;
            }

            // The shelf board itself.
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, depthAlpha * 0.7f));
            g.setColor(new Color(0x231A14));
            g.fill(new Rectangle2D.Float(0, baseline, WIDTH, 9));
            g.setColor(new Color(0x000000));
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, depthAlpha * 0.35f));
            g.fill(new Rectangle2D.Float(0, baseline + 9, WIDTH, 16));
        }

        g.setComposite(AlphaComposite.SrcOver);
    }

    /** Darkened edges, so controls near the border keep their contrast. */
    private static void paintVignette(Graphics2D g) {
        RadialGradientPaint vignette = new RadialGradientPaint(
                new Point2D.Float(WIDTH / 2f, HEIGHT / 2f),
                WIDTH * 0.72f,
                new float[]{0.0f, 0.62f, 1.0f},
                new Color[]{
                        new Color(0, 0, 0, 0),
                        new Color(0, 0, 0, 40),
                        new Color(0, 0, 0, 150)});
        g.setPaint(vignette);
        g.fillRect(0, 0, WIDTH, HEIGHT);
    }

    private GenerateBackground() {
    }
}
