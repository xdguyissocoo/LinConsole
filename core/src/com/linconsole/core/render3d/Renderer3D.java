package com.linconsole.core.render3d;

import com.linconsole.core.Color;
import com.linconsole.core.GCanvas;
import com.linconsole.core.Gfx;

/** Painter's-algorithm rasterizer for {@link Scene3D} onto the platform-neutral GCanvas. */
public final class Renderer3D {
    private static final Renderer3D INSTANCE = new Renderer3D();
    private static final int NV = Scene3D.MAX_VERTS;

    private final double[] vx = new double[NV];
    private final double[] vy = new double[NV];
    private final double[] vz = new double[NV];
    private final double[] ox = new double[NV + 2];
    private final double[] oy = new double[NV + 2];
    private final double[] oz = new double[NV + 2];
    private final int[] sx = new int[NV + 2];
    private final int[] sy = new int[NV + 2];
    private double lx, ly, lz;
    private float strokeWidth = 1f;

    private Renderer3D() {}

    public static void render(GCanvas g, int w, int h, Scene3D scene) {
        INSTANCE.renderTo(g, w, h, scene);
    }

    private void renderTo(GCanvas g, int w, int h, Scene3D scene) {
        Camera cam = scene.camera;
        cam.update(w, h);
        strokeWidth = 1f;
        // A gradient over the sky band plus a flat fill below avoids a costly full-screen gradient.
        g.setColor(scene.skyBottom);
        g.fillRect(0, 0, w, h);
        int band = (int) (h * Math.max(0.15, Math.min(0.6, scene.skyGradientFrac)));
        g.gradientRect(0, 0, w, band, scene.skyTop, scene.skyBottom);

        Scene3D.Item[] items = scene.items();
        int n = scene.size();
        if (n == 0) return;

        // Light direction expressed in camera/view space.
        Vec3 lv = scene.lightDir;
        lx = lv.dot(cam.right);
        ly = lv.dot(cam.camUp);
        lz = lv.dot(cam.forward);

        for (int i = 0; i < n; i++) items[i].depth = depthOf(cam, scene, items[i]);
        // Partition: ground/arena faces always draw before depth-sorted foreground objects.
        int bg = 0;
        for (int i = 0; i < n; i++) {
            if (items[i].background) {
                Scene3D.Item tmp = items[bg]; items[bg] = items[i]; items[i] = tmp;
                bg++;
            }
        }
        sortBackground(items, 0, bg - 1);
        sortByDepth(items, bg, n - 1);

        for (int i = 0; i < n; i++) {
            Scene3D.Item it = items[i];
            switch (it.kind) {
                case Scene3D.FACE: drawFace(g, w, h, cam, scene, it); break;
                case Scene3D.LINE: drawLine(g, w, h, cam, scene, it); break;
                case Scene3D.SPHERE: drawBillboard(g, w, h, cam, scene, it, true); break;
                case Scene3D.DISC: drawBillboard(g, w, h, cam, scene, it, false); break;
                default: break;
            }
        }
        if (strokeWidth != 1f) g.setStrokeWidth(1f);
    }

    private void setStroke(GCanvas g, float width) {
        if (width != strokeWidth) {
            strokeWidth = width;
            g.setStrokeWidth(width);
        }
    }

    private static double depthOf(Camera cam, Scene3D scene, Scene3D.Item it) {
        double x = 0, y = 0, z = 0;
        int n = it.nVerts;
        for (int i = 0; i < n; i++) {
            x += it.v[i * 3]; y += it.v[i * 3 + 1]; z += it.v[i * 3 + 2];
        }
        if (n > 0) { x /= n; y /= n; z /= n; }
        it.sortY = y;
        Vec3 d = new Vec3(x, y, z).sub(cam.position);
        return d.dot(cam.forward) + scene.depthBias;
    }

    /** Background layer: lowest surfaces first, then far-to-near within the same plane. */
    private static void sortBackground(Scene3D.Item[] a, int lo, int hi) {
        for (int i = lo + 1; i <= hi; i++) {
            Scene3D.Item key = a[i];
            int j = i - 1;
            while (j >= lo && (a[j].sortY > key.sortY + 0.002
                    || (Math.abs(a[j].sortY - key.sortY) <= 0.002 && a[j].depth < key.depth))) {
                a[j + 1] = a[j];
                j--;
            }
            a[j + 1] = key;
        }
    }

    /** In-place quicksort, far to near (descending depth). */
    private static void sortByDepth(Scene3D.Item[] a, int lo, int hi) {
        while (lo < hi) {
            if (hi - lo < 12) {
                for (int i = lo + 1; i <= hi; i++) {
                    Scene3D.Item key = a[i];
                    int j = i - 1;
                    while (j >= lo && a[j].depth < key.depth) { a[j + 1] = a[j]; j--; }
                    a[j + 1] = key;
                }
                return;
            }
            int mid = (lo + hi) >>> 1;
            double pivot = a[mid].depth;
            int i = lo, j = hi;
            while (i <= j) {
                while (a[i].depth > pivot) i++;
                while (a[j].depth < pivot) j--;
                if (i <= j) {
                    Scene3D.Item tmp = a[i]; a[i] = a[j]; a[j] = tmp;
                    i++; j--;
                }
            }
            if (j - lo < hi - i) {
                sortByDepth(a, lo, j);
                lo = i;
            } else {
                sortByDepth(a, i, hi);
                hi = j;
            }
        }
    }

    private double fogFactor(Scene3D scene, double depth) {
        double span = Math.max(0.001, scene.fogEnd - scene.fogStart);
        return Gfx.clamp((depth - scene.fogStart) / span, 0, 1) * scene.fogAmount;
    }

    private static int clamp255(double v) {
        return v < 0 ? 0 : (v > 255 ? 255 : (int) v);
    }

    private static Color lit(Color c, double factor, double fog, Color fogColor) {
        int r = clamp255(c.getRed() * factor);
        int g = clamp255(c.getGreen() * factor);
        int b = clamp255(c.getBlue() * factor);
        if (fog > 0 && c.getAlpha() >= 255) {
            r += (fogColor.getRed() - r) * fog;
            g += (fogColor.getGreen() - g) * fog;
            b += (fogColor.getBlue() - b) * fog;
        }
        return new Color(clamp255(r), clamp255(g), clamp255(b), c.getAlpha());
    }

    private static Color brighten(Color c, double mix) {
        return new Color(clamp255(c.getRed() + (255 - c.getRed()) * mix),
                         clamp255(c.getGreen() + (255 - c.getGreen()) * mix),
                         clamp255(c.getBlue() + (255 - c.getBlue()) * mix), c.getAlpha());
    }

    private void drawFace(GCanvas g, int w, int h, Camera cam, Scene3D scene, Scene3D.Item it) {
        int n = it.nVerts;
        if (n < 3) return;
        Vec3 pos = cam.position;
        for (int i = 0; i < n; i++) {
            double dx = it.v[i * 3] - pos.x;
            double dy = it.v[i * 3 + 1] - pos.y;
            double dz = it.v[i * 3 + 2] - pos.z;
            vx[i] = dx * cam.right.x + dy * cam.right.y + dz * cam.right.z;
            vy[i] = dx * cam.camUp.x + dy * cam.camUp.y + dz * cam.camUp.z;
            vz[i] = dx * cam.forward.x + dy * cam.forward.y + dz * cam.forward.z;
        }
        // Clip polygon against near plane vz >= cam.near.
        int m = 0;
        double near = cam.near;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            boolean inI = vz[i] >= near, inJ = vz[j] >= near;
            if (inI) {
                ox[m] = vx[i]; oy[m] = vy[i]; oz[m] = vz[i]; m++;
            }
            if (inI != inJ) {
                double t = (near - vz[i]) / (vz[j] - vz[i]);
                ox[m] = vx[i] + (vx[j] - vx[i]) * t;
                oy[m] = vy[i] + (vy[j] - vy[i]) * t;
                oz[m] = near;
                m++;
            }
        }
        if (m < 3) return;

        double avgDepth = 0, cx = 0, cy = 0, cz = 0;
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        for (int i = 0; i < m; i++) {
            double s = cam.focal / oz[i];
            sx[i] = (int) (cam.halfW + ox[i] * s);
            sy[i] = (int) (cam.halfH - oy[i] * s);
            if (sx[i] < minX) minX = sx[i];
            if (sx[i] > maxX) maxX = sx[i];
            if (sy[i] < minY) minY = sy[i];
            if (sy[i] > maxY) maxY = sy[i];
            avgDepth += oz[i]; cx += ox[i]; cy += oy[i]; cz += oz[i];
        }
        if (maxX < 0 || minX > w || maxY < 0 || minY > h) return;
        if ((maxX - minX) * (maxY - minY) < 2) return;
        avgDepth /= m; cx /= m; cy /= m; cz /= m;

        // View-space face normal, oriented toward the camera (double-sided shading).
        double nx = 0, ny = 0, nz = 0;
        for (int i = 1; i + 1 < m && nx * nx + ny * ny + nz * nz < 1e-8; i++) {
            double ax = ox[i] - ox[0], ay = oy[i] - oy[0], az = oz[i] - oz[0];
            double bx = ox[i + 1] - ox[0], by = oy[i + 1] - oy[0], bz = oz[i + 1] - oz[0];
            nx = ay * bz - az * by;
            ny = az * bx - ax * bz;
            nz = ax * by - ay * bx;
        }
        double nl = Math.sqrt(nx * nx + ny * ny + nz * nz);
        double lambert = 1;
        if (nl > 1e-8) {
            nx /= nl; ny /= nl; nz /= nl;
            if (nx * (-cx) + ny * (-cy) + nz * (-cz) < 0) { nx = -nx; ny = -ny; nz = -nz; }
            lambert = Math.max(0, nx * lx + ny * ly + nz * lz);
        }
        double factor = it.emissive ? 1.0 : (0.40 + 0.60 * lambert) * it.shade;
        Color col = lit(it.color, factor, fogFactor(scene, avgDepth), scene.fogColor);
        g.setColor(col);
        g.fillPolygon(sx, sy, m);
        if (it.outline != null) {
            g.setColor(lit(it.outline, 1.0, fogFactor(scene, avgDepth) * 0.5, scene.fogColor));
            setStroke(g, 1.2f);
            for (int i = 0; i < m; i++) {
                int j = (i + 1) % m;
                g.drawLine(sx[i], sy[i], sx[j], sy[j]);
            }
        }
    }

    private void drawLine(GCanvas g, int w, int h, Camera cam, Scene3D scene, Scene3D.Item it) {
        Vec3 pos = cam.position;
        double ax = it.v[0] - pos.x, ay = it.v[1] - pos.y, az = it.v[2] - pos.z;
        double bx = it.v[3] - pos.x, by = it.v[4] - pos.y, bz = it.v[5] - pos.z;
        double v1x = ax * cam.right.x + ay * cam.right.y + az * cam.right.z;
        double v1y = ax * cam.camUp.x + ay * cam.camUp.y + az * cam.camUp.z;
        double v1z = ax * cam.forward.x + ay * cam.forward.y + az * cam.forward.z;
        double v2x = bx * cam.right.x + by * cam.right.y + bz * cam.right.z;
        double v2y = bx * cam.camUp.x + by * cam.camUp.y + bz * cam.camUp.z;
        double v2z = bx * cam.forward.x + by * cam.forward.y + bz * cam.forward.z;

        double near = cam.near;
        if (v1z < near && v2z < near) return;
        if (v1z < near) {
            double t = (near - v1z) / (v2z - v1z);
            v1x += (v2x - v1x) * t; v1y += (v2y - v1y) * t; v1z = near;
        } else if (v2z < near) {
            double t = (near - v2z) / (v1z - v2z);
            v2x += (v1x - v2x) * t; v2y += (v1y - v2y) * t; v2z = near;
        }
        double s1 = cam.focal / v1z, s2 = cam.focal / v2z;
        int x1 = (int) (cam.halfW + v1x * s1), y1 = (int) (cam.halfH - v1y * s1);
        int x2 = (int) (cam.halfW + v2x * s2), y2 = (int) (cam.halfH - v2y * s2);
        if ((x1 < 0 && x2 < 0) || (x1 > w && x2 > w) || (y1 < 0 && y2 < 0) || (y1 > h && y2 > h)) return;
        g.setColor(lit(it.color, 1.0, fogFactor(scene, 0.5 * (v1z + v2z)), scene.fogColor));
        setStroke(g, it.width);
        g.drawLine(x1, y1, x2, y2);
    }

    private void drawBillboard(GCanvas g, int w, int h, Camera cam, Scene3D scene,
                               Scene3D.Item it, boolean sphere) {
        Vec3 d = new Vec3(it.v[0], it.v[1], it.v[2]).sub(cam.position);
        double vz = d.dot(cam.forward);
        if (vz < cam.near) return;
        double s = cam.focal / vz;
        double cx = cam.halfW + d.dot(cam.right) * s;
        double cy = cam.halfH - d.dot(cam.camUp) * s;
        double r = it.radius * s;
        if (r < 0.6 || cx + r < 0 || cx - r > w || cy + r < 0 || cy - r > h) return;
        double fog = fogFactor(scene, vz);
        int ir = Math.max(1, (int) Math.round(r));

        if (!sphere || r < 3) {
            g.setColor(lit(it.color, 1.0, fog, scene.fogColor));
            g.fillOval((int) (cx - ir), (int) (cy - ir), ir * 2, ir * 2);
            return;
        }
        // Layered lit sphere: shaded body, offset midtone, highlight, specular.
        g.setColor(lit(it.color, 0.68, fog, scene.fogColor));
        g.fillOval((int) (cx - ir), (int) (cy - ir), ir * 2, ir * 2);
        double hx = lx * 0.16 * r, hy = -ly * 0.16 * r;
        int mr = Math.max(1, (int) (r * 0.90));
        g.setColor(lit(it.color, 0.98, fog, scene.fogColor));
        g.fillOval((int) (cx + hx - mr), (int) (cy + hy - mr), mr * 2, mr * 2);
        int hr = Math.max(1, (int) (r * 0.46));
        double ox = cx + hx + lx * 0.18 * r, oy = cy + hy - ly * 0.18 * r;
        g.setColor(lit(brighten(it.color, 0.34), 1.0, fog, scene.fogColor));
        g.fillOval((int) (ox - hr), (int) (oy - hr), hr * 2, hr * 2);
        if (r > 9) {
            int sr = Math.max(1, (int) (r * 0.15));
            g.setColor(lit(brighten(it.color, 0.75), 1.0, fog * 0.5, scene.fogColor));
            g.fillOval((int) (ox - sr), (int) (oy - sr), sr * 2, sr * 2);
        }
    }
}
