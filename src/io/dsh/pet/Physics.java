package io.dsh.pet;

import java.util.ArrayList;
import java.util.List;

/**
 * 拖拽抛掷物理：逐行移植自 dsh-pet src/shared/physics.ts
 * （过阻尼弹簧跟手、末段轨迹估速、重力/碰壁恢复/地面摩擦/Q 弹挤压）。
 */
public final class Physics {
    public static final double SPRING_K = 200;
    public static final double SPRING_C = 30;
    public static final long TRAIL_KEEP_MS = 200;
    public static final long RELEASE_WINDOW_MS = 150;
    public static final long RELEASE_STALE_MS = 150;
    public static final long MIN_SPAN_MS = 20;
    public static final long SEG_MIN_DT_MS = 8;
    public static final double DEAD_ZONE_SPEED = 500;
    public static final double MAX_THROW_SPEED = 3600;
    public static final double PEAK_WEIGHT = 0.5;
    public static final double ACCEL_REF = 8000;
    public static final double ACCEL_GAIN_MAX = 0.6;
    public static final double REST_VY = 40;
    public static final double REST_NORMAL = 40;
    public static final double REST_TANGENT = 15;
    public static final double REST_VX = 15;
    public static final double MAX_STEP_DT = 0.05;

    public static final double SQ_SQUASH = 0.55;
    public static final long SQ_DURATION_MS = 220;
    public static final double SQ_SOFT_SPEED = 300;
    public static final double SQ_HARD_SPEED = 1500;

    private Physics() {}

    public static final class Sample {
        public final long t;
        public final float x;
        public final float y;
        public Sample(long t, float x, float y) { this.t = t; this.x = x; this.y = y; }
    }

    public static final class Bounds {
        public double minX, minY, maxX, maxY;
    }

    public static final class State {
        public double x, y, vx, vy;
        public boolean bounced, atRest;
    }

    public static final class Vel {
        public final double vx, vy;
        public Vel(double vx, double vy) { this.vx = vx; this.vy = vy; }
    }

    public static final class Box {
        public float left, top, right, bottom;
        public boolean overlaps(Box o) {
            return left < o.right && right > o.left && top < o.bottom && bottom > o.top;
        }
    }

    public static double springStep(double v, double x, double target, double dt, double power) {
        return v + ((target - x) * SPRING_K - v * SPRING_C) * power * dt;
    }

    public static List<Sample> trimTrail(List<Sample> trail, long now) {
        long cutoff = now - TRAIL_KEEP_MS;
        int i = 0;
        while (i < trail.size() && trail.get(i).t < cutoff) i++;
        if (i == 0) return trail;
        return new ArrayList<>(trail.subList(i, trail.size()));
    }

    private static double softClamp(double speed) {
        if (speed <= 0) return 0;
        return MAX_THROW_SPEED * (1 - Math.exp(-speed / MAX_THROW_SPEED));
    }

    /** 由拖拽轨迹估速；null = 温柔放下。 */
    public static Vel estimateReleaseVelocity(List<Sample> trail, long now, double power) {
        if (trail == null || trail.isEmpty()) return null;
        Sample last = trail.get(trail.size() - 1);
        if (now - last.t > RELEASE_STALE_MS) return null;

        List<Sample> win = new ArrayList<>();
        for (Sample s : trail) if (now - s.t <= RELEASE_WINDOW_MS) win.add(s);
        if (win.size() < 2) return null;

        Sample first = win.get(0);
        Sample lastS = win.get(win.size() - 1);
        double span = lastS.t - first.t;
        if (span < MIN_SPAN_MS) return null;

        double baseVx = ((double) (lastS.x - first.x) / span) * 1000.0;
        double baseVy = ((double) (lastS.y - first.y) / span) * 1000.0;
        double baseSpeed = Math.hypot(baseVx, baseVy);
        if (baseSpeed < 1e-6) return null;

        List<double[]> segs = new ArrayList<>();
        float px = first.x, py = first.y;
        long pt = first.t;
        for (int i = 1; i < win.size(); i++) {
            Sample s = win.get(i);
            long dt = s.t - pt;
            if (dt >= SEG_MIN_DT_MS) {
                double speed = (Math.hypot(s.x - px, s.y - py) / dt) * 1000.0;
                segs.add(new double[]{speed, s.t});
                px = s.x; py = s.y; pt = s.t;
            }
        }
        double peak = baseSpeed;
        for (double[] s : segs) peak = Math.max(peak, s[0]);

        double accel = 0;
        if (segs.size() >= 2) {
            double[] lastSeg = segs.get(segs.size() - 1);
            double[] firstSeg = segs.get(0);
            accel = (lastSeg[0] - firstSeg[0])
                    / Math.max((lastSeg[1] - firstSeg[1]) / 1000.0, MIN_SPAN_MS / 1000.0);
        }
        double before = ((1 - PEAK_WEIGHT) * baseSpeed + PEAK_WEIGHT * peak)
                * (1 + Math.min(Math.max(accel, 0) / ACCEL_REF, 1) * ACCEL_GAIN_MAX);
        double speed = softClamp(before) * power;
        if (speed < DEAD_ZONE_SPEED) return null;
        return new Vel((baseVx / baseSpeed) * speed, (baseVy / baseSpeed) * speed);
    }

    /** 宠物包围盒左上角的允许范围（身体两侧贴边，脚底贴地）。 */
    public static Bounds bounds(int W, int H, float size) {
        Bounds b = new Bounds();
        double h = size * 9.0 / 16.0;
        double side = size * 200.0 / 640.0;
        b.minX = -side;
        b.minY = 0;
        b.maxX = W - size + side;
        b.maxY = H - h * (330.0 / 360.0);
        return b;
    }

    public static State step(State s, double dtRaw, Bounds b,
                             double gravity, double restitution, double groundFriction,
                             boolean ceilingBounce) {
        double dt = Math.min(Math.max(dtRaw, 0), MAX_STEP_DT);
        // 高速时按位移拆步，避免一帧穿过地面/墙后再被夹回造成抖动
        int steps = 1;
        double speed = Math.hypot(s.vx, s.vy);
        if (speed * dt > 8) steps = (int) Math.min(64, Math.ceil(speed * dt / 8));
        double sub = dt / steps;
        State out = new State();
        out.x = s.x; out.y = s.y; out.vx = s.vx; out.vy = s.vy;
        boolean bounced = false;
        boolean floorContact = false;
        for (int i = 0; i < steps; i++) {
            out.vy += gravity * sub;
            out.x += out.vx * sub;
            out.y += out.vy * sub;
            if (out.x < b.minX) {
                out.x = b.minX;
                double vn = Math.abs(out.vx);
                out.vx = vn >= REST_NORMAL ? vn * restitution : 0;
                out.vy *= Math.max(0, 1 - groundFriction * sub);
                if (vn >= REST_NORMAL) bounced = true;
            } else if (out.x > b.maxX) {
                out.x = b.maxX;
                double vn = Math.abs(out.vx);
                out.vx = vn >= REST_NORMAL ? -vn * restitution : 0;
                out.vy *= Math.max(0, 1 - groundFriction * sub);
                if (vn >= REST_NORMAL) bounced = true;
            }
            if (out.y < b.minY) {
                if (ceilingBounce) {
                    out.y = b.minY;
                    double vn = Math.abs(out.vy);
                    out.vy = vn >= REST_NORMAL ? vn * restitution : 0;
                    out.vx *= Math.max(0, 1 - groundFriction * sub);
                    if (vn >= REST_NORMAL) bounced = true;
                }
            } else if (out.y >= b.maxY) {
                out.y = b.maxY;
                double vn = Math.abs(out.vy);
                out.vy = vn >= REST_NORMAL ? -vn * restitution : 0;
                out.vx *= Math.max(0, 1 - groundFriction * sub);
                floorContact = true;
                if (vn >= REST_NORMAL) bounced = true;
            }
        }
        out.bounced = bounced;
        out.atRest = floorContact
                && Math.abs(out.vy) < 1
                && Math.abs(out.vx) < REST_VX;
        return out;
    }

    public static float landingSquash(double impactSpeed) {
        double t = Math.min(Math.max((Math.abs(impactSpeed) - SQ_SOFT_SPEED) / (SQ_HARD_SPEED - SQ_SOFT_SPEED), 0), 1);
        return (float) Math.min(0.8, 1 - t * (1 - SQ_SQUASH));
    }

    public static float squashScale(double u, double squash) {
        if (u < 0.45) {
            double p = u / 0.45;
            return (float) (1 - (1 - squash) * p * p);
        }
        double p = (u - 0.45) / 0.55;
        double c1 = 1.70158;
        double c3 = c1 + 1;
        double f = 1 + c3 * Math.pow(p - 1, 3) + c1 * Math.pow(p - 1, 2);
        return (float) Math.min(1.12, squash + (1 - squash) * Math.max(f, 0));
    }

    public static Box bodyBox(double x, double y, float size) {
        double h = size * 9.0 / 16.0;
        Box b = new Box();
        b.left = (float) (x + (200.0 / 640.0) * size);
        b.top = (float) (y + (50.0 / 360.0) * h);
        b.right = (float) (x + (440.0 / 640.0) * size);
        b.bottom = (float) (y + (335.0 / 360.0) * h);
        return b;
    }

    /** 两宠碰撞（动量守恒 + e=0.995）；null = 中心重合或正在分离。 */
    public static double[] collide(double fx, double fy, double fvx, double fvy, float fsize,
                                   double hx, double hy, double hvx, double hvy, float hsize) {
        double hf = fsize * 9.0 / 16.0 / 2.0;
        double hh = hsize * 9.0 / 16.0 / 2.0;
        double cx = hx + hsize / 2.0 - (fx + fsize / 2.0);
        double cy = hy + hh - (fy + hf);
        double dist = Math.hypot(cx, cy);
        if (dist < 1e-6) return null;
        double nx = cx / dist, ny = cy / dist;
        double vrel = (fvx - hvx) * nx + (fvy - hvy) * ny;
        if (vrel <= 0) return null;
        double e = 0.995;
        double m1 = (double) fsize * fsize, m2 = (double) hsize * hsize;
        double v1n = fvx * nx + fvy * ny;
        double v2n = hvx * nx + hvy * ny;
        double v1n2 = ((m1 - e * m2) * v1n + (1 + e) * m2 * v2n) / (m1 + m2);
        double v2n2 = ((m2 - e * m1) * v2n + (1 + e) * m1 * v1n) / (m1 + m2);
        return new double[]{
                fvx - v1n * nx + v1n2 * nx,
                fvy - v1n * ny + v1n2 * ny,
                hvx - v2n * nx + v2n2 * nx,
                hvy - v2n * ny + v2n2 * ny
        };
    }
}
