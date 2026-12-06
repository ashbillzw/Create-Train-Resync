package com.ashbill.trainresync.compat.vvvf;

import utils.Builder;
import utils.DoubleValue;

public final class RailConfig {
    static DoubleValue rail_joint_spacing, rail_axle_spacing, rail_bogey_spacing, rail_coupler_bogey_spacing;

    public static void register(Builder builder) {
        builder.push("rail_joints");
        rail_joint_spacing = builder.defineInRange("joint_spacing_blocks", 25.0, 4.0, 256.0);
        rail_axle_spacing = builder.defineInRange("axle_spacing_blocks", 2.0, 0.25, 16.0);
        rail_bogey_spacing = builder.defineInRange("bogey_spacing_blocks", 14.0, 1.0, 64.0);
        rail_coupler_bogey_spacing = builder.defineInRange("coupler_bogey_spacing_blocks", 4.0, 1.0, 32.0);
        builder.pop();
    }
}
