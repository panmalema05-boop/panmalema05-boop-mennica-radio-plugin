package com.mennica.radio;

import java.awt.*;
import javax.swing.*;

/** Width-first sidebar layout: every row uses the actual viewport width, never an unbounded preferred width.
 *
 * Swing layout helpers for the recruitment sidebar. Calculate component sizes without changing recruitment data, network state or game state.
 */
final class PartyPanelLayout
{
    private PartyPanelLayout()
    {
    }
    static class Stack extends JPanel implements Scrollable
    {
        Stack()
        {
            super(null);
            setOpaque(false);
        }
        int heightFor(int width)
        {
            Insets i = getInsets();
            int h = i.top+i.bottom;
            int usable = Math.max(1, width-i.left-i.right);
            for (Component c:getComponents())if (c.isVisible())h += height(c, usable);
            return h;
        }
        @Override public Dimension getPreferredSize()
        {
            int w = getWidth();
            if (getParent() instanceof JViewport)w = ((JViewport)getParent()).getExtentSize().width;
            if (w <= 0)w = 205;
            return new Dimension(w, heightFor(w));
        }
        @Override public Dimension getMinimumSize()
        {
            return new Dimension(0, 0);
        }
        @Override public void doLayout()
        {
            Insets i = getInsets();
            int w = Math.max(0, getWidth()-i.left-i.right), y = i.top;
            for (Component c:getComponents())if (c.isVisible())
            {
                int h = height(c, Math.max(1, w));
                c.setBounds(i.left, y, w, h);
                y += h;
            }
        }
        public Dimension getPreferredScrollableViewportSize()
        {
            return getPreferredSize();
        }
        public int getScrollableUnitIncrement(Rectangle r, int o, int d)
        {
            return 20;
        }
        public int getScrollableBlockIncrement(Rectangle r, int o, int d)
        {
            return Math.max(20, r.height-20);
        }
        public boolean getScrollableTracksViewportWidth()
        {
            return true;
        }
        public boolean getScrollableTracksViewportHeight()
        {
            return false;
        }
    }
    static class Row extends JPanel
    {
        Row(int gap)
        {
            super(new BorderLayout(gap, 0));
            setOpaque(false);
        }
        int heightFor(int width)
        {
            BorderLayout layout = (BorderLayout)getLayout();
            Insets i = getInsets();
            int available = Math.max(1, width-i.left-i.right), h = 0;
            Component left = layout.getLayoutComponent(BorderLayout.WEST), right = layout.getLayoutComponent(BorderLayout.EAST), middle = layout.getLayoutComponent(BorderLayout.CENTER);
            for (Component side:new Component[]
            {
                left, right
            })if (side != null && side.isVisible())
            {
                Dimension d = side.getPreferredSize();
                available -= d.width+layout.getHgap();
                h = Math.max(h, d.height);
            }
            if (middle != null && middle.isVisible())h = Math.max(h, height(middle, Math.max(1, available)));
            return h+i.top+i.bottom;
        }
    }
    private static int height(Component c, int width)
    {
        if (c instanceof Stack)return ((Stack)c).heightFor(width);
        if (c instanceof Row)return ((Row)c).heightFor(width);
        if (c instanceof JTextArea)
        {
            JTextArea t = (JTextArea)c;
            t.setSize(Math.max(1, width), Short.MAX_VALUE);
        }
        return Math.max(0, c.getPreferredSize().height);
    }
}
