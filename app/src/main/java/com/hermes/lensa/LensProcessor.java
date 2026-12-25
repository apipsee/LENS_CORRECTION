package com.hermes.lensa;


/** CPU radial fisheye correction. Output uses a 100-degree diagonal rectilinear frame. */
public final class LensProcessor {
    public static final int RECTILINEAR = 0;
    public static final int PERSPECTIVE = 1;
    public static final int EQUIDISTANT = 2;

    private LensProcessor() {}

    public static final class Result {
        public final int[] pixels;
        public final int width;
        public final int height;

        Result(int[] pixels, int width, int height) {
            this.pixels = pixels;
            this.width = width;
            this.height = height;
        }
    }

    public static Result correct(int[] source, int width, int height,
                                 double fovDegrees, double strength, int projection,
                                 boolean autoCrop) {
        if (source == null || source.length != width * height || width < 2 || height < 2) {
            throw new IllegalArgumentException("Invalid image");
        }
        if (fovDegrees < 170 || fovDegrees > 240) {
            throw new IllegalArgumentException("FOV must be 170..240");
        }
        strength = Math.max(0, Math.min(1, strength));
        if (strength == 0) return new Result(source.clone(), width, height);
        double cx = (width - 1) / 2.0;
        double cy = (height - 1) / 2.0;
        double radius = Math.min(width, height) / 2.0;
        double sourceHalfFov = Math.toRadians(fovDegrees / 2.0);
        double outputHalfFov = Math.toRadians(50.0);
        double outputScale = Math.tan(outputHalfFov);
        double corner = Math.max(radiusNorm(Math.hypot(cx, cy), radius, sourceHalfFov,
                outputScale, projection, strength),
                radiusNorm(Math.hypot(width - 1 - cx, cy), radius, sourceHalfFov,
                        outputScale, projection, strength));
        double crop = autoCrop && strength > 0 ? Math.min(1.0, 1.0 / corner) : 1.0;
        int outW = Math.max(2, (int) Math.round(width * crop));
        int outH = Math.max(2, (int) Math.round(height * crop));
        if (crop < 1.0) {
            if (outW % 2 == 0) outW--;
            if (outH % 2 == 0) outH--;
        }
        int[] output = new int[outW * outH];
        double outCx = (outW - 1) / 2.0;
        double outCy = (outH - 1) / 2.0;

        for (int y = 0; y < outH; y++) {
            for (int x = 0; x < outW; x++) {
                double nx = (x - outCx) / radius;
                double ny = (y - outCy) / radius;
                double r = Math.hypot(nx, ny);
                double corrected = radiusNorm(r, radius, sourceHalfFov, outputScale,
                        projection, strength);
                double sr = corrected * radius;
                if (sr > radius) {
                    output[y * outW + x] = 0xFF09090D;
                    continue;
                }
                double scale = sr == 0 ? 0 : sr / r;
                double sx = cx + nx * scale;
                double sy = cy + ny * scale;
                output[y * outW + x] = sampleBilinear(source, width, height, sx, sy);
            }
        }
        return new Result(output, outW, outH);
    }

    private static double radiusNorm(double r, double radius, double sourceHalfFov,
                                     double outputScale, int projection, double strength) {
        double theta = Math.atan(r * outputScale);
        double rectilinear = theta / sourceHalfFov;
        double base;
        switch (projection) {
            case RECTILINEAR:
                base = rectilinear;
                break;
            case PERSPECTIVE:
                // Adaptive perspective blend: edge regions blend toward rectilinear for flattening.
                // Edge index (0 at center, 1 at corners) drives blend ratio.
                double edgeIndex = Math.min(1.0, r);
                double perspectiveMix = 0.45 + 0.1 * edgeIndex; // 0.45–0.55 at edges
                base = perspectiveMix * rectilinear + (1.0 - perspectiveMix) * r;
                break;
            case EQUIDISTANT:
                base = r;
                break;
            default:
                throw new IllegalArgumentException("Unknown projection");
        }
        return r + strength * (base - r);
    }

    private static int sampleBilinear(int[] src, int width, int height, double x, double y) {
        int x0 = (int) Math.floor(x);
        int y0 = (int) Math.floor(y);
        int x1 = Math.min(x0 + 1, width - 1);
        int y1 = Math.min(y0 + 1, height - 1);
        x0 = Math.max(0, x0);
        y0 = Math.max(0, y0);
        double fx = x - Math.floor(x);
        double fy = y - Math.floor(y);
        int c00 = src[y0 * width + x0];
        int c10 = src[y0 * width + x1];
        int c01 = src[y1 * width + x0];
        int c11 = src[y1 * width + x1];
        int a = blend(c00, c10, fx);
        int b = blend(c01, c11, fx);
        return blend(a, b, fy);
    }

    private static int blend(int a, int b, double t) {
        int ar = (a >>> 16) & 255, ag = (a >>> 8) & 255, ab = a & 255;
        int br = (b >>> 16) & 255, bg = (b >>> 8) & 255, bb = b & 255;
        return 0xFF000000 | (channel(ar, br, t) << 16) | (channel(ag, bg, t) << 8) | channel(ab, bb, t);
    }

    private static int channel(int a, int b, double t) {
        return Math.max(0, Math.min(255, (int) Math.round(a + (b - a) * t)));
    }

    public static int[] solidGrid(int width, int height) {
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int value = ((x * 255 / Math.max(1, width - 1)) + (y * 255 / Math.max(1, height - 1))) / 2;
                pixels[y * width + x] = 0xFF000000 | (value << 16) | (value << 8) | value;
            }
        }
        return pixels;
    }

    public static double[] pixelBounds(int width, int height, double fovDegrees,
                                       double strength, int projection) {
        double radius = Math.min(width, height) / 2.0;
        double cx = (width - 1) / 2.0, cy = (height - 1) / 2.0;
        double sourceHalfFov = Math.toRadians(fovDegrees / 2.0);
        double outputScale = Math.tan(Math.toRadians(50));
        double corner = Math.max(
                radiusNorm(Math.hypot(cx, cy), radius, sourceHalfFov, outputScale, projection, strength),
                radiusNorm(Math.hypot(width - 1 - cx, cy), radius, sourceHalfFov, outputScale, projection, strength));
        return new double[]{corner, Math.min(1.0, 1.0 / corner)};
    }
}
