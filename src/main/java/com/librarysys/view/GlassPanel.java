package com.librarysys.view;

import javax.swing.JPanel;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.LayoutManager;
import java.awt.RenderingHints;

/**
 * A translucent, rounded card that lets the background artwork show through.
 *
 * <p>Used for every content area in the application, so the homepage image stays
 * visible behind the interface instead of being covered by opaque grey panels,
 * while the text on top keeps its contrast.</p>
 */
public class GlassPanel extends JPanel {

    private final Color fill;
    private final int arc;

    public GlassPanel(LayoutManager layout) {
        this(layout, UITheme.PANEL, 14);
    }

    public GlassPanel(LayoutManager layout, Color fill, int arc) {
        super(layout);
        this.fill = fill;
        this.arc = arc;
        setOpaque(false);
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(fill);
        g.fillRoundRect(0, 0, getWidth(), getHeight(), arc, arc);
        g.setColor(new Color(255, 255, 255, 18));
        g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, arc, arc);
        g.dispose();
        super.paintComponent(graphics);
    }
}
