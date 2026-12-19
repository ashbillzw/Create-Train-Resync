package com.ashbill.trainresync.schedule;

import java.util.Arrays;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;

/** One controller per schedule runtime. Store masks in fixed carriage order, relative to the assembled front. */
public final class TrainDoors {
    public interface Access {
        TrainDoors trainresync$doors();
        void trainresync$travel(double distance);
        void trainresync$setTitle(String title);
    }

    public static final int LEFT = 1, RIGHT = 2;
    public int mode;
    private byte[] requests = new byte[0];

    public void request(int count, int first, int last, int sides, boolean open, boolean backwards) {
        if (requests.length != count) requests = Arrays.copyOf(requests, count);
        if (last == 0) last = count;
        if (backwards && sides != (LEFT | RIGHT)) sides = sides == LEFT ? RIGHT : LEFT;
        for (int i = Math.max(first, 1) - 1; i < Math.min(last, count); i++) {
            int car = backwards ? count - 1 - i : i;
            if (open) requests[car] |= (byte) sides;
            else requests[car] &= (byte) ~sides;
        }
    }

    public boolean opens(boolean station, int index, Direction assembly, Direction outside) {
        // Create assembles from the leading bogey towards the tail.
        Direction left = assembly.getClockWise();
        int side = outside == left ? LEFT : outside == left.getOpposite() ? RIGHT : 0;
        boolean requested = index >= 0 && index < requests.length && (requests[index] & side) != 0;
        return switch (mode) {
            case 1 -> station && requested;
            case 2 -> requested;
            case 3 -> station || requested;
            default -> station;
        };
    }

    public void write(CompoundTag tag) {
        if (mode != 0) tag.putInt("TrainResyncDoorMode", mode);
        if (requests.length != 0) tag.putByteArray("TrainResyncDoors", requests.clone());
    }

    public void read(CompoundTag tag) {
        mode = tag.getInt("TrainResyncDoorMode");
        requests = tag.getByteArray("TrainResyncDoors").clone();
    }
}
