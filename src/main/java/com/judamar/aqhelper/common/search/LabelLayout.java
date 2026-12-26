package com.judamar.aqhelper.common.search;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.IntFunction;
import java.util.stream.IntStream;

/** Which labels get drawn so that none covers another, the ones nearest the crosshair first. */
public final class LabelLayout {
    private LabelLayout() {}

    /** From the eye; y is up. */
    public record Direction(double x, double y, double z) {}

    /** In text pixels. The label stands on the point its direction leads to. */
    public record Size(int width, int height) {}

    private record Rect(double yaw, double pitch, double halfWidth, double halfHeight) {}

    /** World units per text pixel: a label always looks as large as one of 0.025 does at 5 blocks. */
    public static double scale(double distance) {
        return 0.025 * distance / 5;
    }

    /** Returns indexes into to. size is only asked for the candidates looked at. */
    public static List<Integer> choose(List<Direction> to, Direction look, IntFunction<Size> size, int max) {
        // with the scale above, the angle a pixel covers is the same at any distance
        double pixel = scale(1);
        List<Integer> chosen = new ArrayList<>();
        List<Rect> taken = new ArrayList<>();
        List<Integer> order = IntStream.range(0, to.size()).boxed()
                .sorted(Comparator.comparingDouble(i -> -cosine(to.get(i), look))).toList();
        for (int i : order) {
            if (chosen.size() == max) break;
            Direction d = to.get(i);
            Size s = size.apply(i);
            double halfHeight = s.height() * pixel / 2;
            Rect rect = new Rect(Math.atan2(-d.x(), d.z()), Math.atan2(d.y(), Math.hypot(d.x(), d.z())) + halfHeight,
                    s.width() * pixel / 2, halfHeight);
            if (taken.stream().anyMatch(other -> overlap(rect, other))) continue;
            taken.add(rect);
            chosen.add(i);
        }
        return chosen;
    }

    private static double cosine(Direction a, Direction b) {
        double length = Math.sqrt((a.x() * a.x() + a.y() * a.y() + a.z() * a.z())
                * (b.x() * b.x() + b.y() * b.y() + b.z() * b.z()));
        return length == 0 ? 1 : (a.x() * b.x() + a.y() * b.y() + a.z() * b.z()) / length;
    }

    private static boolean overlap(Rect a, Rect b) {
        double yaw = Math.abs(a.yaw() - b.yaw());
        if (yaw > Math.PI) yaw = 2 * Math.PI - yaw;
        // a turn of yaw covers less the further up or down one looks
        yaw *= Math.cos((a.pitch() + b.pitch()) / 2);
        return yaw < a.halfWidth() + b.halfWidth()
                && Math.abs(a.pitch() - b.pitch()) < a.halfHeight() + b.halfHeight();
    }
}
