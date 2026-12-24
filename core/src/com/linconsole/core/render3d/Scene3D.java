package com.linconsole.core.render3d;

import com.linconsole.core.Color;
import com.linconsole.core.GCanvas;

/**
 * Collects 3D faces, lines and billboards for one frame and renders them with
 * {@link Renderer3D} using a painter's algorithm. Item storage is pooled so
 * repeated frames do not allocate large arrays.
 */
public final class Scene3D {
    public static final int FACE = 0, LINE = 1, SPHERE = 2, DISC = 3;
    static final int MAX_VERTS = 16;

    public Camera camera;
    public Vec3 lightDir = new Vec3(-0.45, 0.82, -0.35).normalize();
    public Color skyTop = new Color(70, 155, 230);
    public Color skyBottom = new Color(195, 230, 252);
    public Color fogColor = new Color(175, 212, 235);
    public double fogStart = 8, fogEnd = 34, fogAmount = 0.55;
    public double skyGradientFrac = 0.38;
    /** When true, added faces belong to the ground/arena layer drawn before depth-sorted objects. */
    public boolean backgroundFaces;
    /** Negative values pull subsequently added items slightly closer in painter's order. */
    public double depthBias;
    public int maxItems = 700;

    private Item[] items = new Item[256];
    private int count;

    public Scene3D() {
        this(new Camera(new Vec3(0, 3, -9), new Vec3(0, 1, 0), 58));
    }

    public Scene3D(Camera camera) { this.camera = camera; }

    public static final class Item {
        int kind;
        final double[] v = new double[MAX_VERTS * 3];
        int nVerts;
        Color color = Color.WHITE;
        Color outline;
        double shade = 1, depth, radius, sortY;
        boolean emissive, background;
        float width = 1;
    }

    /** Clears the frame, sets the camera and prepares its basis for the viewport. */
    public void reset(Camera cam, int w, int h) {
        count = 0;
        backgroundFaces = false;
        depthBias = 0;
        camera = cam;
        cam.update(w, h);
    }

    public int size() { return count; }
    Item[] items() { return items; }

    private Item alloc() {
        if (count >= maxItems) return null;
        if (count >= items.length) {
            int n = Math.min(maxItems, Math.max(items.length + 128, count + 1));
            Item[] next = new Item[n];
            System.arraycopy(items, 0, next, 0, count);
            items = next;
        }
        Item it = items[count];
        if (it == null) {
            it = new Item();
            items[count] = it;
        }
        it.nVerts = 0;
        it.outline = null;
        it.emissive = false;
        it.background = false;
        it.shade = 1;
        it.radius = 0;
        it.width = 1;
        it.color = Color.WHITE;
        count++;
        return it;
    }

    private static double centroidDepth(Camera cam, double[] v, int n) {
        double cx = 0, cy = 0, cz = 0;
        for (int i = 0; i < n; i++) {
            cx += v[i * 3]; cy += v[i * 3 + 1]; cz += v[i * 3 + 2];
        }
        cx /= n; cy /= n; cz /= n;
        return new Vec3(cx, cy, cz).sub(cam.position).dot(cam.forward);
    }

    public void addFace(Vec3[] verts, Color color, double shade, boolean emissive, Color outline) {
        if (verts == null || verts.length < 3) return;
        Item it = alloc();
        if (it == null) return;
        int n = Math.min(MAX_VERTS, verts.length);
        it.kind = FACE;
        it.background = backgroundFaces;
        for (int i = 0; i < n; i++) {
            Vec3 p = verts[i];
            it.v[i * 3] = p.x; it.v[i * 3 + 1] = p.y; it.v[i * 3 + 2] = p.z;
        }
        it.nVerts = n;
        it.color = color;
        it.shade = shade;
        it.emissive = emissive;
        it.outline = outline;
        it.depth = centroidDepth(camera, it.v, n);
    }

    public void quad(Vec3 p1, Vec3 p2, Vec3 p3, Vec3 p4, Color color) {
        quadShaded(p1, p2, p3, p4, color, 1, false, null);
    }

    public void quadShaded(Vec3 p1, Vec3 p2, Vec3 p3, Vec3 p4, Color color,
                           double shade, boolean emissive, Color outline) {
        Item it = alloc();
        if (it == null) return;
        it.kind = FACE;
        it.background = backgroundFaces;
        setV(it, 0, p1); setV(it, 1, p2); setV(it, 2, p3); setV(it, 3, p4);
        it.nVerts = 4;
        it.color = color;
        it.shade = shade;
        it.emissive = emissive;
        it.outline = outline;
        it.depth = centroidDepth(camera, it.v, 4);
    }

    private static void setV(Item it, int i, Vec3 p) {
        it.v[i * 3] = p.x; it.v[i * 3 + 1] = p.y; it.v[i * 3 + 2] = p.z;
    }

    public void box(Vec3 center, Vec3 half, Color color) {
        boxRotY(center, half, 0, color);
    }

    public void box(double cx, double cy, double cz, double hx, double hy, double hz, Color color) {
        boxRotY(new Vec3(cx, cy, cz), new Vec3(hx, hy, hz), 0, color);
    }

    /** Axis-aligned box rotated around Y, useful for tilted stands and articulated limbs. */
    public void boxRotY(Vec3 center, Vec3 half, double yaw, Color color) {
        double c = Math.cos(yaw), s = Math.sin(yaw);
        double[][] o = new double[8][3];
        int idx = 0;
        for (int dy = -1; dy <= 1; dy += 2)
            for (int dz = -1; dz <= 1; dz += 2)
                for (int dx = -1; dx <= 1; dx += 2) {
                    double lx = dx * half.x, lz = dz * half.z;
                    o[idx][0] = center.x + lx * c + lz * s;
                    o[idx][1] = center.y + dy * half.y;
                    o[idx][2] = center.z - lx * s + lz * c;
                    idx++;
                }
        // indices: 0=(-,-,-) 1=(+,-,-) 2=(-,-,+) 3=(+,-,+)
        //          4=(-,+,-) 5=(+,+,-) 6=(-,+,+) 7=(+,+,+)
        quad(p(o[4]), p(o[5]), p(o[7]), p(o[6]), color); // top
        quad(p(o[0]), p(o[2]), p(o[3]), p(o[1]), color); // bottom
        quad(p(o[0]), p(o[1]), p(o[5]), p(o[4]), color); // back
        quad(p(o[2]), p(o[6]), p(o[7]), p(o[3]), color); // front
        quad(p(o[0]), p(o[4]), p(o[6]), p(o[2]), color); // left
        quad(p(o[1]), p(o[3]), p(o[7]), p(o[5]), color); // right
    }

    private static Vec3 p(double[] a) { return new Vec3(a[0], a[1], a[2]); }

    /** Four-sided beam from a to b; ideal for arms, legs, racket handles and ropes. */
    public void beam(Vec3 a, Vec3 b, double radius, Color color) {
        Vec3 d = b.sub(a);
        if (d.lengthSq() < 1e-8) return;
        Vec3 axis = d.normalize();
        Vec3 ref = Math.abs(axis.y) > 0.9 ? new Vec3(1, 0, 0) : Vec3.UP;
        Vec3 u = ref.cross(axis).normalize().scale(radius);
        Vec3 v = axis.cross(u.normalize()).normalize().scale(radius);
        Vec3 a0 = a.sub(u).sub(v), a1 = a.add(u).sub(v), a2 = a.add(u).add(v), a3 = a.sub(u).add(v);
        Vec3 b0 = b.sub(u).sub(v), b1 = b.add(u).sub(v), b2 = b.add(u).add(v), b3 = b.sub(u).add(v);
        quad(a0, a1, b1, b0, color);
        quad(a1, a2, b2, b1, color);
        quad(a2, a3, b3, b2, color);
        quad(a3, a0, b0, b3, color);
        quad(b0, b1, b2, b3, color);
    }

    /** Tapered vertical cylinder extending +height from baseCenter. */
    public void cylinder(Vec3 baseCenter, double radiusTop, double radiusBottom,
                         double height, int sides, Color color) {
        cylinderBand(baseCenter, 0, height, radiusBottom, radiusTop, sides, color, true);
    }

    /** Tapered cylinder section between two heights (used for pin neck stripes). */
    public void cylinderBand(Vec3 baseCenter, double y0, double y1,
                             double r0, double r1, int sides, Color color, boolean capTop) {
        int n = Math.max(3, Math.min(12, sides));
        double cx = baseCenter.x, cy = baseCenter.y, cz = baseCenter.z;
        Vec3[] top = new Vec3[n];
        for (int i = 0; i < n; i++) {
            double a0 = 2 * Math.PI * i / n, a1 = 2 * Math.PI * ((i + 1) % n) / n;
            quad(new Vec3(cx + r0 * Math.cos(a0), cy + y0, cz + r0 * Math.sin(a0)),
                 new Vec3(cx + r0 * Math.cos(a1), cy + y0, cz + r0 * Math.sin(a1)),
                 new Vec3(cx + r1 * Math.cos(a1), cy + y1, cz + r1 * Math.sin(a1)),
                 new Vec3(cx + r1 * Math.cos(a0), cy + y1, cz + r1 * Math.sin(a0)), color);
            top[i] = new Vec3(cx + r1 * Math.cos(a0), cy + y1, cz + r1 * Math.sin(a0));
        }
        if (capTop && r1 > 0.001) addFace(top, color, 1, false, null);
    }

    public void sphereBillboard(Vec3 center, double radius, Color baseColor) {
        Item it = alloc();
        if (it == null) return;
        it.kind = SPHERE;
        setV(it, 0, center);
        it.nVerts = 1;
        it.radius = radius;
        it.color = baseColor;
        it.depth = center.sub(camera.position).dot(camera.forward);
    }

    public void discBillboard(Vec3 center, double radius, Color color) {
        Item it = alloc();
        if (it == null) return;
        it.kind = DISC;
        setV(it, 0, center);
        it.nVerts = 1;
        it.radius = radius;
        it.color = color;
        it.depth = center.sub(camera.position).dot(camera.forward);
    }

    public void line3(Vec3 a, Vec3 b, Color color, float width) {
        Item it = alloc();
        if (it == null) return;
        it.kind = LINE;
        setV(it, 0, a); setV(it, 1, b);
        it.nVerts = 2;
        it.color = color;
        it.width = Math.max(0.5f, width);
        it.depth = 0.5 * (a.add(b)).sub(camera.position).dot(camera.forward);
    }

    /** Flat, perspective-foreshortened shadow ellipse on the ground plane. */
    public void groundShadow(double x, double z, double rx, double rz, Color color) {
        Item it = alloc();
        if (it == null) return;
        int n = Math.min(10, MAX_VERTS);
        it.kind = FACE;
        it.background = backgroundFaces;
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * i / n;
            it.v[i * 3] = x + rx * Math.cos(a);
            it.v[i * 3 + 1] = 0.006;
            it.v[i * 3 + 2] = z + rz * Math.sin(a);
        }
        it.nVerts = n;
        it.color = color;
        it.emissive = true;
        it.depth = new Vec3(x, 0.006, z).sub(camera.position).dot(camera.forward);
    }

    public void render(GCanvas g, int w, int h) {
        Renderer3D.render(g, w, h, this);
    }
}
