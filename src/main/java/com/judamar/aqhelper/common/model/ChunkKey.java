package com.judamar.aqhelper.common.model;

public record ChunkKey(String dimension, int x, int z) {
    /** Horizontal distance from a point to the nearest point of the chunk, squared. */
    public double squaredDistance(double x, double z) {
        double dx = outside(x, 16.0 * this.x);
        double dz = outside(z, 16.0 * this.z);
        return dx * dx + dz * dz;
    }

    private static double outside(double p, double min) {
        return Math.max(0, Math.max(min - p, p - min - 16));
    }
}
