package com.ashbill.trainresync.schedule;

import com.ashbill.trainresync.schedule.music.TrainDiscPacket;
import com.github.tartaricacid.netmusic.init.InitItems;
import com.github.tartaricacid.netmusic.item.ItemMusicCD;
import com.github.tartaricacid.netmusic.item.ItemMusicCD.SongInfo;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.content.trains.schedule.destination.ScheduleInstruction;
import com.simibubi.create.foundation.utility.Pair;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

public final class PlayDiscInstruction extends ScheduleInstruction {
    public static final ResourceLocation ID = new ResourceLocation("trainresync", "play_disc");

    public static void register() {
        Schedule.INSTRUCTION_TYPES.add(Pair.of(ID, PlayDiscInstruction::new));
        TrainDiscPacket.register();
    }

    @Override public ResourceLocation getId() { return ID; }
    @Override public boolean supportsConditions() { return false; }
    @Override public int slotsTargeted() { return 1; }

    @Override
    public Pair<ItemStack, Component> getSummary() {
        SongInfo song = song();
        return Pair.of(new ItemStack(InitItems.MUSIC_CD.get()), song == null || song.songName.isBlank()
                ? Component.translatable("trainresync.schedule.instruction.play_disc")
                : Component.literal(song.songName));
    }

    @Override
    public List<Component> getSecondLineTooltip(int slot) {
        return List.of(Component.translatable("trainresync.schedule.play_disc.slot"));
    }

    public static boolean accepts(ItemStack stack) {
        return stack.isEmpty() || ItemMusicCD.getSongInfo(stack) != null;
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        if (stack.isEmpty()) {
            data.remove(ItemMusicCD.SONG_INFO_TAG);
            return;
        }
        // Store only the track, never a transferable stack or its custom item data.
        SongInfo song = ItemMusicCD.getSongInfo(stack);
        if (song == null) return;
        CompoundTag tag = new CompoundTag();
        SongInfo.serializeNBT(song, tag);
        data.put(ItemMusicCD.SONG_INFO_TAG, tag);
    }

    @Override
    public ItemStack getItem(int slot) {
        SongInfo song = song();
        return song == null ? ItemStack.EMPTY
                : ItemMusicCD.setSongInfo(song, new ItemStack(InitItems.MUSIC_CD.get()));
    }

    private SongInfo song() {
        return data.contains(ItemMusicCD.SONG_INFO_TAG, Tag.TAG_COMPOUND)
                ? SongInfo.deserializeNBT(data.getCompound(ItemMusicCD.SONG_INFO_TAG)) : null;
    }

    public void play(Train train) {
        SongInfo song = song();
        if (song != null) TrainDiscPacket.request(train, song);
    }
}
