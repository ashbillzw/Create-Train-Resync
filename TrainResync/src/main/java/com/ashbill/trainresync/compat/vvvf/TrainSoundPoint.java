package com.ashbill.trainresync.compat.vvvf;

import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.Train;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import utils.PosHandler;

/** The closest audible point on the loaded part of one train, in listener space and world space. */
public record TrainSoundPoint(long tick, Vec3 location, Vec3 offset, double distance, double pan) {
    private static final WeakHashMap<Train, TrainSoundPoint> points = new WeakHashMap<>();

    public static TrainSoundPoint get(Train train) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.cameraEntity == null) return null;
        long tick = mc.level.getGameTime();
        TrainSoundPoint cached = points.get(train);
        if (cached != null && cached.tick == tick) return cached;
        Vec3 ear = mc.cameraEntity.getEyePosition();
        Vec3 best = null, previous = null;
        boolean vvvf = net.minecraftforge.fml.ModList.get().isLoaded("create_vvvf_simulator");
        for (Carriage car : train.carriages) {
            var dce = car.getDimensionalIfPresent(mc.level.dimension());
            var entity = dce == null ? null : dce.entity.get();
            if (entity == null || entity.isRemoved() || !dce.pointsInitialised || dce.pivot != null) {
                previous = null;
                continue;
            }
            Vec3 front = dce.leadingAnchor(), rear = dce.trailingAnchor();
            if (front == null || rear == null) {
                previous = null;
                continue;
            }
            if (vvvf) {
                front = PosHandler.convert(front, mc.level);
                rear = PosHandler.convert(rear, mc.level);
            }
            if (previous != null) best = nearer(ear, best, project(ear, previous, front));
            best = nearer(ear, best, project(ear, front, rear));
            previous = rear;
        }
        if (best == null) return null;
        Vec3 delta = best.subtract(ear);
        double distance = delta.length();
        var left = mc.gameRenderer.getMainCamera().getLeftVector();
        double pan = -(delta.x * left.x() + delta.y * left.y() + delta.z * left.z()) / Math.max(1, distance);
        var point = new TrainSoundPoint(tick, best, delta, distance, Mth.clamp(pan, -1, 1));
        points.put(train, point);
        return point;
    }

    static Vec3 project(Vec3 ear, Vec3 a, Vec3 b) {
        Vec3 axis = b.subtract(a);
        double length2 = axis.lengthSqr();
        if (length2 == 0) return a;
        return a.add(axis.scale(Mth.clamp(ear.subtract(a).dot(axis) / length2, 0, 1)));
    }

    private static Vec3 nearer(Vec3 ear, Vec3 best, Vec3 candidate) {
        return best == null || ear.distanceToSqr(candidate) < ear.distanceToSqr(best) ? candidate : best;
    }
}
