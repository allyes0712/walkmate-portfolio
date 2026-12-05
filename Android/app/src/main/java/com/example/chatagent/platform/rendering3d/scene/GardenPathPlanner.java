package com.example.chatagent.platform.rendering3d.scene;

import java.util.*;

/** Visibility-graph routing around padded circular object footprints, on the ground's X/Z plane. */
final class GardenPathPlanner {
    private static final int SAMPLES = 12;

    static List<float[]> plan(float x, float z, float goalX, float goalZ, float[][] obstacles) {
        float[] start = {x, z}, goal = {goalX, goalZ};
        // A tap inside an object's footprint stops at a nearby free point instead of entering it.
        for (int pass = 0; pass < Math.max(1, obstacles.length * 4); pass++) {
            boolean adjusted = false;
            for (float[] circle : obstacles) {
                double dx = goal[0] - circle[0], dz = goal[1] - circle[1], distance = Math.hypot(dx, dz);
                if (distance < circle[2] + 0.5) {
                    if (distance < 0.001) { dx = x - circle[0]; dz = z - circle[1]; distance = Math.hypot(dx, dz); }
                    if (distance < 0.001) { dx = 1; dz = 0; distance = 1; }
                    goal[0] = circle[0] + (float) (dx / distance * (circle[2] + 1));
                    goal[1] = circle[1] + (float) (dz / distance * (circle[2] + 1));
                    adjusted = true;
                }
            }
            if (!adjusted) break;
        }
        if (!outside(goal, obstacles)) return Collections.emptyList();
        if (clear(start, goal, obstacles)) return Collections.singletonList(goal);
        List<float[]> nodes = new ArrayList<>();
        nodes.add(start); nodes.add(goal);
        for (float[] circle : obstacles) {
            // Vertices lie beyond the radius so each adjacent chord clears the whole circle.
            double radius = (circle[2] + 1) / Math.cos(Math.PI / SAMPLES);
            for (int i = 0; i < SAMPLES; i++) {
                double angle = i * 2 * Math.PI / SAMPLES;
                float[] point = {circle[0] + (float) (radius * Math.cos(angle)), circle[1] + (float) (radius * Math.sin(angle))};
                if (outside(point, obstacles)) nodes.add(point);
            }
        }
        int count = nodes.size();
        double[] costs = new double[count]; Arrays.fill(costs, Double.POSITIVE_INFINITY); costs[0] = 0;
        int[] previous = new int[count]; Arrays.fill(previous, -1);
        boolean[] visited = new boolean[count];
        PriorityQueue<double[]> queue = new PriorityQueue<>(Comparator.comparingDouble(a -> a[1]));
        queue.add(new double[]{0, distance(start, goal)});
        while (!queue.isEmpty()) {
            int current = (int) queue.remove()[0];
            if (visited[current]) continue;
            visited[current] = true;
            if (current == 1) break;
            for (int next = 1; next < count; next++) {
                if (visited[next] || !clear(nodes.get(current), nodes.get(next), obstacles)) continue;
                double cost = costs[current] + distance(nodes.get(current), nodes.get(next));
                if (cost < costs[next]) {
                    costs[next] = cost; previous[next] = current;
                    queue.add(new double[]{next, cost + distance(nodes.get(next), goal)});
                }
            }
        }
        if (previous[1] < 0) return Collections.emptyList();
        LinkedList<float[]> route = new LinkedList<>();
        for (int node = 1; node != 0; node = previous[node]) route.addFirst(nodes.get(node));
        return route;
    }

    static boolean clear(float[] from, float[] to, float[][] obstacles) {
        double dx = to[0] - from[0], dz = to[1] - from[1], length = dx * dx + dz * dz;
        for (float[] circle : obstacles) {
            double ox = from[0] - circle[0], oz = from[1] - circle[1];
            if (ox * ox + oz * oz < circle[2] * circle[2] && ox * dx + oz * dz >= 0) continue;
            double t = length < 0.000001 ? 0 : Math.max(0, Math.min(1, -(ox * dx + oz * dz) / length));
            double px = ox + t * dx, pz = oz + t * dz;
            if (px * px + pz * pz < circle[2] * circle[2] - 0.01) return false;
        }
        return true;
    }
    private static boolean outside(float[] point, float[][] obstacles) {
        for (float[] circle : obstacles) if (Math.hypot(point[0] - circle[0], point[1] - circle[1]) < circle[2]) return false;
        return true;
    }
    private static double distance(float[] a, float[] b) { return Math.hypot(a[0] - b[0], a[1] - b[1]); }
}
