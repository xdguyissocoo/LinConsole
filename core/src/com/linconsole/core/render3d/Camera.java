package com.linconsole.core.render3d;

/** Perspective camera with an orthonormal right/up/forward basis and near plane. */
public final class Camera {
    public Vec3 position;
    public Vec3 target;
    public Vec3 up;
    public double fovDeg;
    public double near = 0.08;

    public Vec3 forward = new Vec3(0, 0, 1);
    public Vec3 right = new Vec3(1, 0, 0);
    public Vec3 camUp = Vec3.UP;
    public double focal = 1, halfW = 1, halfH = 1;
    private boolean basisReady;

    public Camera(Vec3 position, Vec3 target, double fovDeg) {
        this(position, target, Vec3.UP, fovDeg);
    }

    public Camera(Vec3 position, Vec3 target, Vec3 up, double fovDeg) {
        this.position = position;
        this.target = target;
        this.up = up;
        this.fovDeg = fovDeg;
    }

    public void set(Vec3 position, Vec3 target) {
        this.position = position;
        this.target = target;
        basisReady = false;
    }

    public void set(Vec3 position, Vec3 target, double fovDeg) {
        this.position = position;
        this.target = target;
        this.fovDeg = fovDeg;
        basisReady = false;
    }

    /** Recomputes the basis and focal length for a viewport of the given size. */
    public void update(int w, int h) {
        Vec3 f = target.sub(position);
        if (f.lengthSq() < 1e-8) f = new Vec3(0, 0, 1);
        forward = f.normalize();
        Vec3 r = up.cross(forward);
        if (r.lengthSq() < 1e-8) r = new Vec3(1, 0, 0);
        right = r.normalize();
        camUp = forward.cross(right).normalize();
        halfW = w * 0.5;
        halfH = h * 0.5;
        double rad = Math.toRadians(Math.max(20, Math.min(110, fovDeg)));
        focal = 0.5 * Math.max(1, Math.min(w, h)) / Math.tan(0.5 * rad);
        basisReady = true;
    }

    private void ensure() {
        if (!basisReady) update(1280, 720);
    }

    /** Signed depth along the camera forward axis (positive in front). */
    public double viewDepth(Vec3 p) {
        ensure();
        return p.sub(position).dot(forward);
    }

    /** Projected screen point with view-space depth and perspective scale. */
    public Projected project(Vec3 p) {
        ensure();
        Vec3 d = p.sub(position);
        double vz = d.dot(forward);
        double s = focal / Math.max(near, vz);
        return new Projected(halfW + d.dot(right) * s, halfH - d.dot(camUp) * s, vz, s, vz >= near);
    }

    public static final class Projected {
        public final double x, y, depth, scale;
        public final boolean visible;
        Projected(double x, double y, double depth, double scale, boolean visible) {
            this.x = x; this.y = y; this.depth = depth; this.scale = scale; this.visible = visible;
        }
    }
}
