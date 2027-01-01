package dev.openfish.beta;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/**
 * World-space basis of one panel. Canvas pixels map onto the panel plane:
 * x to the viewer's right, y down, positive offsets move toward the viewer.
 */
public record PanelFrame(
        World world,
        Vector center,
        Vector normal,
        Vector right,
        Vector up,
        double widthBlocks,
        double heightBlocks,
        double unitsPerPixel,
        float yaw,
        double distance
) {
    public static PanelFrame inFrontOf(Player player, double distance) {
        Location eye = player.getEyeLocation();
        Vector forward = eye.getDirection().clone().setY(0);
        if (forward.lengthSquared() < 1.0E-6) {
            forward = player.getLocation().getDirection().setY(0);
        }
        forward.normalize();
        Vector normal = forward.clone().multiply(-1);
        Vector right = new Vector(-forward.getZ(), 0, forward.getX()).normalize();
        Vector up = new Vector(0, 1, 0);
        Vector center = eye.toVector().add(forward.clone().multiply(distance)).subtract(new Vector(0, 0.1, 0));
        double width = UiMetrics.WORLD_WIDTH;
        double height = width * UiMetrics.CANVAS_H / UiMetrics.CANVAS_W;
        return new PanelFrame(eye.getWorld(), center, normal, right, up,
                width, height, width / UiMetrics.CANVAS_W,
                player.getLocation().getYaw() + 180f, distance);
    }

    public Vector topLeft() {
        return center.clone()
                .add(right.clone().multiply(-widthBlocks / 2.0))
                .add(up.clone().multiply(heightBlocks / 2.0));
    }

    public Vector at(double px, double py, double towardViewer) {
        return topLeft()
                .add(right.clone().multiply(px * unitsPerPixel))
                .add(up.clone().multiply(-py * unitsPerPixel))
                .add(normal.clone().multiply(towardViewer));
    }

    public Location locationAt(double px, double py, double towardViewer) {
        return at(px, py, towardViewer).toLocation(world, yaw, 0f);
    }

    public Location centerLocation(double towardViewer) {
        return center.clone().add(normal.clone().multiply(towardViewer))
                .toLocation(world, yaw, 0f);
    }

    /**
     * Intersects an eye ray with the panel plane and returns canvas
     * coordinates {x, y}, or null when looking away, behind or too far.
     */
    public double[] rayToCanvas(Vector eye, Vector direction, double maxDistance) {
        double denom = direction.dot(normal);
        if (denom >= -1.0E-6) {
            return null;
        }
        double t = center.clone().subtract(eye).dot(normal) / denom;
        if (t <= 0 || t > maxDistance) {
            return null;
        }
        Vector hit = eye.clone().add(direction.clone().multiply(t));
        Vector rel = hit.subtract(center);
        double px = UiMetrics.CANVAS_W / 2.0 + rel.dot(right) / unitsPerPixel;
        double py = UiMetrics.CANVAS_H / 2.0 - rel.dot(up) / unitsPerPixel;
        if (px < 0 || py < 0 || px > UiMetrics.CANVAS_W || py > UiMetrics.CANVAS_H) {
            return null;
        }
        return new double[]{px, py};
    }

    /** World location on the ground (or panel bottom) for the player model. */
    public Location modelFeet(double canvasX, double canvasY, double towardViewer) {
        Location base = locationAt(canvasX, canvasY, towardViewer);
        Location floor = null;
        for (double dy = 0.0; dy <= 2.5; dy += 0.25) {
            Location probe = base.clone().subtract(0, dy, 0);
            if (probe.getBlock().getType().isSolid()) {
                floor = probe.getBlock().getLocation().add(0.5, 1.0, 0.5);
                break;
            }
        }
        return floor != null ? floor : base;
    }
}
