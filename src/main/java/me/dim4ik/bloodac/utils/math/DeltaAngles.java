package me.dim4ik.bloodac.utils.math;

import me.dim4ik.bloodac.BloodAC;
import me.dim4ik.bloodac.utils.PlayerData;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.UUID;

public class DeltaAngles {

    public static float[] calculate(Player player, Player target) {
        Location eyeLoc = player.getEyeLocation();
        Location targetLoc = target.getEyeLocation();
        Vector dir = targetLoc.toVector().subtract(eyeLoc.toVector());

        float targetYaw = (float) Math.toDegrees(Math.atan2(-dir.getX(), dir.getZ()));
        float targetPitch = (float) Math.toDegrees(-Math.atan2(dir.getY(), Math.sqrt(dir.getX() * dir.getX() + dir.getZ() * dir.getZ())));

        float deltaYaw = MathUtil.wrapDegrees(targetYaw - player.getLocation().getYaw());
        float deltaPitch = targetPitch - player.getLocation().getPitch();

        return new float[]{deltaYaw, deltaPitch};
    }

    public static float[] calculate(Player player, Vector playerPos, float yaw, float pitch, Player target, Vector targetPos) {
        Vector eye = playerPos.clone().add(new Vector(0, getEyeHeight(player), 0));

        Vector[] box = hitbox(target, targetPos);
        Vector min = box[0];
        Vector max = box[1];
        Vector center = min.clone().add(max).multiply(0.5);

        float[] delta = toPoint(eye, yaw, pitch, center);
        float yawDelta = delta[0];
        float pitchDelta = delta[1];

        float minYaw = Float.MAX_VALUE, maxYaw = -Float.MAX_VALUE;
        float minPit = Float.MAX_VALUE, maxPit = -Float.MAX_VALUE;

        double[] xs = {min.getX(), max.getX()};
        double[] ys = {min.getY(), max.getY()};
        double[] zs = {min.getZ(), max.getZ()};

        for (double x : xs) {
            for (double y : ys) {
                for (double z : zs) {
                    float[] d = toPoint(eye, yaw, pitch, new Vector(x, y, z));
                    float edgeYaw = yawDelta + MathUtil.wrapDegrees(d[0] - yawDelta);
                    minYaw = Math.min(minYaw, edgeYaw);
                    maxYaw = Math.max(maxYaw, edgeYaw);
                    minPit = Math.min(minPit, d[1]);
                    maxPit = Math.max(maxPit, d[1]);
                }
            }
        }

        double cx = Math.max(min.getX(), Math.min(eye.getX(), max.getX()));
        double cz = Math.max(min.getZ(), Math.min(eye.getZ(), max.getZ()));

        for (double y : ys) {
            float[] d = toPoint(eye, yaw, pitch, new Vector(cx, y, cz));
            minPit = Math.min(minPit, d[1]);
            maxPit = Math.max(maxPit, d[1]);
        }

        float halfWidthAngle = (maxYaw - minYaw) / 2f;
        float halfHeightAngle = (maxPit - minPit) / 2f;

        float yawMargin = Math.min(-minYaw, maxYaw);
        float pitchMargin = Math.min(-minPit, maxPit);

        float yawOffset = 0f;
        if (minYaw > 0f) {
            yawOffset = minYaw;
        } else if (maxYaw < 0f) {
            yawOffset = maxYaw;
        }

        double rad = Math.toRadians(yaw + yawOffset);
        double[] span = horizontalSpan(eye, -Math.sin(rad), Math.cos(rad), min, max);

        if (span != null) {
            float rayMinPit = Float.MAX_VALUE, rayMaxPit = -Float.MAX_VALUE;
            for (double y : ys) {
                for (double t : span) {
                    float p = (float) Math.toDegrees(-Math.atan2(y - eye.getY(), t)) - pitch;
                    rayMinPit = Math.min(rayMinPit, p);
                    rayMaxPit = Math.max(rayMaxPit, p);
                }
            }
            pitchMargin = Math.min(-rayMinPit, rayMaxPit);
        }

        return new float[]{yawDelta, pitchDelta, halfWidthAngle, halfHeightAngle, yawMargin, pitchMargin};
    }

    private static double[] horizontalSpan(Vector eye, double dx, double dz, Vector min, Vector max) {
        double tMin = 0;
        double tMax = Double.MAX_VALUE;

        if (Math.abs(dx) < 1e-9) {
            if (eye.getX() < min.getX() || eye.getX() > max.getX()) return null;
        } else {
            double a = (min.getX() - eye.getX()) / dx;
            double b = (max.getX() - eye.getX()) / dx;
            tMin = Math.max(tMin, Math.min(a, b));
            tMax = Math.min(tMax, Math.max(a, b));
        }

        if (Math.abs(dz) < 1e-9) {
            if (eye.getZ() < min.getZ() || eye.getZ() > max.getZ()) return null;
        } else {
            double a = (min.getZ() - eye.getZ()) / dz;
            double b = (max.getZ() - eye.getZ()) / dz;
            tMin = Math.max(tMin, Math.min(a, b));
            tMax = Math.min(tMax, Math.max(a, b));
        }

        if (tMax < tMin) {
            if (tMin - tMax > 1e-6) return null;
            double mid = (tMin + tMax) / 2.0;
            tMin = mid;
            tMax = mid;
        }

        if (tMax <= 0) return null;

        return new double[]{Math.max(tMin, 1e-6), tMax};
    }

    private static Vector[] hitbox(Player target, Vector targetPos) {
        BoundingBox bb = target.getBoundingBox();
        Location loc = target.getLocation();

        Vector offsetMin = new Vector(bb.getMinX() - loc.getX(), bb.getMinY() - loc.getY(), bb.getMinZ() - loc.getZ());
        Vector offsetMax = new Vector(bb.getMaxX() - loc.getX(), bb.getMaxY() - loc.getY(), bb.getMaxZ() - loc.getZ());

        return new Vector[]{targetPos.clone().add(offsetMin), targetPos.clone().add(offsetMax)};
    }

    private static boolean isSwimming(Player player) {
        UUID uuid = player.getUniqueId();
        PlayerData playerData = BloodAC.getInstance().playersData.get(uuid);
        return playerData != null && player.isInWater() && playerData.isSprinting;
    }

    private static float[] toPoint(Vector eye, float yaw, float pitch, Vector point) {
        Vector dir = point.clone().subtract(eye);

        float targetYaw = (float) Math.toDegrees(Math.atan2(-dir.getX(), dir.getZ()));
        float targetPitch = (float) Math.toDegrees(-Math.atan2(dir.getY(), Math.sqrt(dir.getX() * dir.getX() + dir.getZ() * dir.getZ())));

        float deltaYaw = MathUtil.wrapDegrees(targetYaw - yaw);
        float deltaPitch = targetPitch - pitch;

        return new float[]{deltaYaw, deltaPitch};
    }

    public static double getEyeHeight(Player player) {
        if (isSwimming(player)) {
            return 0.4 * getScale(player);
        }
        return player.getEyeHeight();
    }

    private static double getScale(Player player) {
        return player.getWidth() / 0.6;
    }
}