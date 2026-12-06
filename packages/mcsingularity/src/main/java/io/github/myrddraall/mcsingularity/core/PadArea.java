package io.github.myrddraall.mcsingularity.core;

/**
 * The area of effect of a pad: a cube with side {@code range}, centred {@code round(range / 2)}
 * blocks out from the pad's face. Same layout as mc-ae-quantum.
 */
public final class PadArea {
    private PadArea() {}

    /** @param padX,padY,padZ block position of the block the pad part sits in */
    public static Box of(int padX, int padY, int padZ, Face face, int range) {
        int offset = Math.round(range / 2f);
        double cx = padX + face.dx * offset + 0.5;
        double cy = padY + face.dy * offset + 0.5;
        double cz = padZ + face.dz * offset + 0.5;
        double half = range / 2.0;
        return new Box(cx - half, cy - half, cz - half, cx + half, cy + half, cz + half);
    }
}
