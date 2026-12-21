package com.mennica.radio;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import net.runelite.api.Model;
import net.runelite.api.TextureProvider;

/** Renders the game's actual cache mesh once into a transparent overlay image.
 * No game widgets or global rasterizer state are modified.
 *
 * Software rasterizer for the parchment model read by QuestJournalSkin. Projects model geometry, resolves texture colors and draws pixels using a depth buffer; no game interaction or external assets.
 */
final class QuestParchmentRenderer
{
    private QuestParchmentRenderer()
    {
    }
    /** Project the existing model into a buffered image without modifying the model or game UI. */
    static BufferedImage render(Model model, TextureProvider textures, QuestJournalSkin.Definition def, int width, int height)
    {
        int n = model.getVerticesCount(), faces = model.getFaceCount();
        if (n<3 || faces<1 || width<1 || height<1)return null;
        float[] vx = model.getVerticesX(), vy = model.getVerticesY(), vz = model.getVerticesZ();
        double[] x = new double[n], y = new double[n], z = new double[n];
        double ax = def.rx*Math.PI/1024, ay = def.ry*Math.PI/1024, az = def.rz*Math.PI/1024;
        double sx = Math.sin(ax), cx = Math.cos(ax), sy = Math.sin(ay), cy = Math.cos(ay), sz = Math.sin(az), cz = Math.cos(az);
        double minX = Double.POSITIVE_INFINITY, maxX = -minX, minY = minX, maxY = -minX;
        for (int i = 0;i<n;i++)
        {
            // Same orientation as the interface model: roll, yaw, then camera pitch.
            double a = vx[i]*cz+vy[i]*sz, b = vy[i]*cz-vx[i]*sz, c = vz[i];
            double d = a*cy+c*sy, e = c*cy-a*sy;
            x[i] = d+def.offsetX;
            y[i] = b*cx-e*sx+def.offsetY;
            z[i] = b*sx+e*cx;
            minX = Math.min(minX, x[i]);
            maxX = Math.max(maxX, x[i]);
            minY = Math.min(minY, y[i]);
            maxY = Math.max(maxY, y[i]);
        }
        if (maxX-minX<1 || maxY-minY<1)return null;
        // The journal clientscript expands its small default widget; normalize the actual
        // projected mesh to the independent board's bounds instead of relying on that script.
        double scaleX = (width-12)/(maxX-minX), scaleY = (height-12)/(maxY-minY);
        for (int i = 0;i<n;i++)
        {
            x[i] = 6+(x[i]-minX)*scaleX;
            y[i] = 6+(y[i]-minY)*scaleY;
        }
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        int[] pixels = ((DataBufferInt)image.getRaster().getDataBuffer()).getData();
        double[] depth = new double[pixels.length];
        Arrays.fill(depth, Double.POSITIVE_INFINITY);
        int[] a = model.getFaceIndices1(), b = model.getFaceIndices2(), c = model.getFaceIndices3();
        int[] colors1 = model.getFaceColors1(), colors2 = model.getFaceColors2(), colors3 = model.getFaceColors3();
        byte[] transparency = model.getFaceTransparencies();
        short[] textureIds = model.getFaceTextures(), base = model.getUnlitFaceColors();
        double brightness = textures == null?.8:textures.getBrightness();
        if (!Double.isFinite(brightness) || brightness <= 0)brightness = .8;
        Map<Integer, Integer> averages = new HashMap<>();
        for (int i = 0;i<faces;i++)
        {
            int alpha = transparency == null?255:255-(transparency[i]&255);
            if (alpha == 0 || colors3[i] == -2)continue;
            int ia = a[i], ib = b[i], ic = c[i];
            int ca, cb, cc;
            if (textureIds != null && textureIds[i] != -1)
            {
                int tid = textureIds[i]&65535;
                final double gamma = brightness;
                int fallback = base == null?0x9f936e:hsl(base[i]&65535, gamma);
                int rgb = averages.computeIfAbsent(tid, k -> averageTexture(textures, k, fallback));
                ca = shade(rgb, colors1[i]);
                cb = shade(rgb, colors3[i] == -1?colors1[i]:colors2[i]);
                cc = shade(rgb, colors3[i] == -1?colors1[i]:colors3[i]);
            } else
            {
                ca = hsl(colors1[i], brightness);
                cb = colors3[i] == -1?ca:hsl(colors2[i], brightness);
                cc = colors3[i] == -1?ca:hsl(colors3[i], brightness);
            }
            triangle(pixels, depth, width, height, x[ia], y[ia], z[ia], x[ib], y[ib], z[ib], x[ic], y[ic], z[ic], ca, cb, cc, alpha);
        }
        int filled = 0;
        for (int p:pixels)if ((p>>>24) != 0)filled++;
        return filled<width*height/20?null:image;
    }
    private static int averageTexture(TextureProvider provider, int id, int fallback)
    {
        if (provider == null)return fallback;
        try
        {
            int[] p = provider.load(id);
            if (p == null)return fallback;
            long r = 0, g = 0, b = 0, n = 0;
            for (int rgb:p)if ((rgb&0xffffff) != 0)
            {
                r += rgb>>16&255;
                g += rgb>>8&255;
                b += rgb&255;
                n++;
            }
            return n == 0?fallback:((int)(r/n)<<16)|((int)(g/n)<<8)|(int)(b/n);
        } catch (RuntimeException e)
        {
            return fallback;
        }
    }
    private static int shade(int rgb, int light)
    {
        double f = Math.max(.15, Math.min(1.7, (light&127)/64.0));
        return (Math.min(255, (int)((rgb>>16&255)*f))<<16)|(Math.min(255, (int)((rgb>>8&255)*f))<<8)|Math.min(255, (int)((rgb&255)*f));
    }
    static int hsl(int value, double gamma)
    {
        int hsl = value&65535;
        double h = ((hsl>>10&63)+.5)/64.0, s = ((hsl>>7&7)+.5)/8.0, l = (hsl&127)/128.0;
        double q = l<.5?l*(1+s):l+s-l*s, p = 2*l-q;
        return channel(hue(p, q, h+1.0/3), gamma)<<16|channel(hue(p, q, h), gamma)<<8|channel(hue(p, q, h-1.0/3), gamma);
    }
    private static double hue(double p, double q, double t)
    {
        t -= Math.floor(t);
        if (t<1.0/6)return p+(q-p)*6*t;
        if (t<.5)return q;
        if (t<2.0/3)return p+(q-p)*(2.0/3-t)*6;
        return p;
    }
    private static int channel(double v, double gamma)
    {
        return Math.max(0, Math.min(255, (int)(Math.pow(Math.max(0, v), gamma)*255)));
    }
    private static double edge(double ax, double ay, double bx, double by, double x, double y)
    {
        return (bx-ax)*(y-ay)-(by-ay)*(x-ax);
    }
    static void triangle(int[] pixels, double[] depth, int w, int h, double ax, double ay, double az, double bx, double by, double bz, double cx, double cy, double cz, int a, int b, int c, int alpha)
    {
        double area = edge(ax, ay, bx, by, cx, cy);
        if (Math.abs(area)<1e-8)return;
        int x0 = Math.max(0, (int)Math.floor(Math.min(ax, Math.min(bx, cx)))), x1 = Math.min(w-1, (int)Math.ceil(Math.max(ax, Math.max(bx, cx))));
        int y0 = Math.max(0, (int)Math.floor(Math.min(ay, Math.min(by, cy)))), y1 = Math.min(h-1, (int)Math.ceil(Math.max(ay, Math.max(by, cy))));
        for (int y = y0;y <= y1;y++)for (int x = x0;x <= x1;x++)
        {
            double u = edge(bx, by, cx, cy, x+.5, y+.5)/area, v = edge(cx, cy, ax, ay, x+.5, y+.5)/area, t = 1-u-v;
            if (u<-.00001 || v<-.00001 || t<-.00001)continue;
            int idx = y*w+x;
            double z = u*az+v*bz+t*cz;
            if (z >= depth[idx])continue;
            int r = (int)(u*(a>>16&255)+v*(b>>16&255)+t*(c>>16&255));
            int g = (int)(u*(a>>8&255)+v*(b>>8&255)+t*(c>>8&255));
            int bl = (int)(u*(a&255)+v*(b&255)+t*(c&255));
            pixels[idx] = (alpha<<24)|(r<<16)|(g<<8)|bl;
            depth[idx] = z;
        }
    }
}
