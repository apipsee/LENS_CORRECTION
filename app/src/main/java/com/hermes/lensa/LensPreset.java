package com.hermes.lensa;

/**
 * Lens correction presets optimized for different camera distortion profiles.
 * Each preset defines FOV, correction mode, and blending strategy for flat output.
 */
public final class LensPreset {
    public final String name;
    public final String description;
    public final int minFov;
    public final int defaultFov;
    public final int maxFov;
    public final int defaultProjection;
    public final double blendStrength; // 0.0 (no correction) to 1.0 (full rectilinear)
    public final boolean autoFlatten;

    private LensPreset(String name, String description, int minFov, int defaultFov, int maxFov,
                       int defaultProjection, double blendStrength, boolean autoFlatten) {
        this.name = name;
        this.description = description;
        this.minFov = minFov;
        this.defaultFov = defaultFov;
        this.maxFov = maxFov;
        this.defaultProjection = defaultProjection;
        this.blendStrength = blendStrength;
        this.autoFlatten = autoFlatten;
    }

    // Preset library: FOV range adjusted for real fisheye + ultra-wide lenses
    public static final LensPreset[] PRESETS = {
        // Fisheye presets: aggressive distortion, strong flattening
        new LensPreset(
            "Fisheye 170°",
            "Compact fisheye, strong barrel",
            170, 170, 180,
            LensProcessor.RECTILINEAR,
            0.95, // Near-full rectilinear correction for flat output
            true
        ),
        new LensPreset(
            "Fisheye 190°",
            "Medium fisheye, balanced distortion",
            180, 190, 210,
            LensProcessor.RECTILINEAR,
            0.85,
            true
        ),
        new LensPreset(
            "Fisheye 210°",
            "Wide fisheye, significant barrel",
            190, 210, 240,
            LensProcessor.RECTILINEAR,
            0.75,
            true
        ),

        // Ultra-wide presets: moderate distortion, perspective blend
        new LensPreset(
            "Ultra-wide",
            "Ultra-wide angle (100°–130°), moderate cembung",
            170, 200, 220,
            LensProcessor.PERSPECTIVE,
            0.60, // Blend perspective for natural look
            true
        ),

        // Perspective presets: subtle correction with artistic blend
        new LensPreset(
            "Perspective",
            "Perspective correction, maintains geometry",
            170, 200, 220,
            LensProcessor.PERSPECTIVE,
            0.40, // Light blend to preserve artistic feel
            false
        ),

        // Equidistant preset: maintains angular distance (specialized)
        new LensPreset(
            "Equidistant",
            "Equidistant correction, analytical",
            170, 200, 220,
            LensProcessor.EQUIDISTANT,
            0.50,
            false
        ),

        // Flat output preset: aggressive flattening for all barrel distortion
        new LensPreset(
            "Flat output",
            "Maximum flattening for barrel correction",
            170, 220, 240,
            LensProcessor.RECTILINEAR,
            1.0, // Full rectilinear blend
            true
        ),

        // Custom preset: user-adjustable
        new LensPreset(
            "Custom",
            "User-defined correction",
            170, 200, 240,
            LensProcessor.RECTILINEAR,
            0.75,
            true
        )
    };

    public static LensPreset getPreset(int index) {
        if (index >= 0 && index < PRESETS.length) return PRESETS[index];
        return PRESETS[PRESETS.length - 1]; // Fallback to Custom
    }

    public static int getPresetIndex(String name) {
        for (int i = 0; i < PRESETS.length; i++) {
            if (PRESETS[i].name.equals(name)) return i;
        }
        return PRESETS.length - 1; // Fallback to Custom
    }

    @Override
    public String toString() {
        return name;
    }
}
