package com.librarysys.view;

import javax.imageio.ImageIO;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.LayoutManager;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The panel that paints the homepage background image.
 *
 * <p>The image lives inside the project at
 * {@code src/main/resources/images/library_background.png} and is packaged into
 * the jar, so it is loaded from the classpath and travels with the application
 * rather than depending on an absolute path on one machine. A filesystem
 * fallback is attempted first, which lets the artwork be swapped during
 * development without a rebuild.</p>
 *
 * <p>The image is scaled to <em>cover</em> the panel - enlarged until both
 * dimensions are filled and then centred - so resizing the window never leaves
 * bars down the side or distorts the picture. A translucent overlay is painted
 * on top so that white text and controls keep their contrast against the
 * artwork.</p>
 *
 * <p>If the image cannot be found the panel degrades to a flat colour rather
 * than failing: a missing decorative asset is not a reason to stop the
 * application from starting.</p>
 */
public class BackgroundPanel extends JPanel {

    /** Location inside the jar. */
    private static final String CLASSPATH_IMAGE = "images/library_background.png";

    /** Development-time location, relative to the project root. */
    private static final Path SOURCE_IMAGE =
            Path.of("src", "main", "resources", "images", "library_background.png");

    private final transient BufferedImage image;
    private final boolean overlayEnabled;

    public BackgroundPanel(LayoutManager layout) {
        this(layout, true);
    }

    public BackgroundPanel(LayoutManager layout, boolean overlayEnabled) {
        super(layout);
        this.overlayEnabled = overlayEnabled;
        this.image = loadImage();
        setOpaque(true);
        setBackground(UITheme.OVERLAY);
    }

    public BackgroundPanel() {
        this(new BorderLayout());
    }

    /** True when the artwork was found and will be painted. */
    public boolean hasImage() {
        return image != null;
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);

        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

        int panelWidth = getWidth();
        int panelHeight = getHeight();

        if (image != null) {
            // "Cover" scaling: take the larger of the two ratios so the image
            // always fills the panel, then centre the overflow.
            double scale = Math.max(
                    panelWidth / (double) image.getWidth(),
                    panelHeight / (double) image.getHeight());
            int drawWidth = (int) Math.ceil(image.getWidth() * scale);
            int drawHeight = (int) Math.ceil(image.getHeight() * scale);
            int x = (panelWidth - drawWidth) / 2;
            int y = (panelHeight - drawHeight) / 2;
            g.drawImage(image, x, y, drawWidth, drawHeight, this);
        } else {
            g.setColor(UITheme.PANEL);
            g.fillRect(0, 0, panelWidth, panelHeight);
        }

        if (overlayEnabled) {
            g.setColor(UITheme.OVERLAY);
            g.fillRect(0, 0, panelWidth, panelHeight);
        }

        g.dispose();
    }

    private static BufferedImage loadImage() {
        // 1) the working copy on disk, so the artwork can be replaced without a rebuild
        try {
            if (Files.isReadable(SOURCE_IMAGE)) {
                return ImageIO.read(SOURCE_IMAGE.toFile());
            }
        } catch (IOException e) {
            System.err.println("[view] could not read " + SOURCE_IMAGE + ": " + e.getMessage());
        }

        // 2) the copy packaged inside the jar
        try (InputStream in = BackgroundPanel.class.getClassLoader()
                .getResourceAsStream(CLASSPATH_IMAGE)) {
            if (in != null) {
                return ImageIO.read(in);
            }
            System.err.println("[view] background image not found on the classpath at " + CLASSPATH_IMAGE);
        } catch (IOException e) {
            System.err.println("[view] could not decode the background image: " + e.getMessage());
        }
        return null;
    }
}
