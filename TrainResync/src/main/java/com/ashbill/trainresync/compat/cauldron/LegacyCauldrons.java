package com.ashbill.trainresync.compat.cauldron;

import net.hibiscus.naturespirit.blocks.MilkCauldronBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.AbstractCauldronBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;

import com.google.common.base.Suppliers;
import java.util.function.Supplier;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Replace cauldrons from older saves and external placement paths with the unified tank. */
public final class LegacyCauldrons {
    private static final Map<ServerLevel, ConcurrentLinkedQueue<BlockPos>> pending = new ConcurrentHashMap<>();
    // Resolve optional blocks only after registry setup.
    private static final Supplier<Map<Block, String>> TYPES = Suppliers.memoize(() -> {
        var types = new HashMap<Block, String>();
        add(types, "minecraft:water_cauldron", "water");
        add(types, "minecraft:lava_cauldron", "lava");
        add(types, "neapolitan:milk_cauldron", "milk");
        add(types, "natures_spirit:milk_cauldron", "milk");
        for (String flavor : CauldronContents.FLAVORS)
            add(types, CauldronContents.milkshakeId(flavor) + "_cauldron", "shake:" + flavor);
        return Map.copyOf(types);
    });

    private static void add(Map<Block, String> map, String id, String content) {
        var key = new ResourceLocation(id);
        if (ForgeRegistries.BLOCKS.containsKey(key)) map.put(ForgeRegistries.BLOCKS.getValue(key), content);
    }

    private static String type(BlockState state) {
        if (!(state.getBlock() instanceof AbstractCauldronBlock)) return null;
        String type = TYPES.get().get(state.getBlock());
        if (type != null && state.hasProperty(MilkCauldronBlock.AGE_INTO_CHEESE)
                && state.getValue(MilkCauldronBlock.AGE_INTO_CHEESE)) return null;
        return type;
    }

    public static void placed(ServerLevel world, BlockPos pos, BlockState state) {
        if (type(state) != null) enqueue(world, pos);
    }

    private static void enqueue(ServerLevel world, BlockPos pos) {
        pending.computeIfAbsent(world, ignored -> new ConcurrentLinkedQueue<>()).add(pos.immutable());
    }

    @SubscribeEvent
    public static void chunkLoaded(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel world) || !(event.getChunk() instanceof LevelChunk chunk)) return;
        chunk.findBlocks(state -> type(state) != null, (pos, state) -> enqueue(world, pos));
    }

    @SubscribeEvent
    public static void finishTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel world)) return;
        var queue = pending.get(world);
        if (queue == null) return;
        for (int i = 0; i < 256; i++) {
            BlockPos pos = queue.poll();
            if (pos == null) break;
            if (world.hasChunkAt(pos)) convert(world, pos);
        }
    }

    @SubscribeEvent
    public static void levelUnloaded(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel world) pending.remove(world);
    }

    private static void convert(ServerLevel world, BlockPos pos) {
        BlockState old = world.getBlockState(pos);
        String content = type(old);
        if (content == null) return;
        int amount = old.hasProperty(LayeredCauldronBlock.LEVEL) ? old.getValue(LayeredCauldronBlock.LEVEL) * 250 : MilkAmounts.CAPACITY;
        MilkAccess tank = MilkIntegration.createTank(world, pos, old);
        if (tank != null) tank.trainresync$setContent(content, amount, MilkAmounts.CAPACITY);
    }
}
