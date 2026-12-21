package com.ashbill.trainresync.mixin;

import com.ashbill.trainresync.disc.DiscBurner;
import com.github.tartaricacid.netmusic.item.ItemMusicCD.SongInfo;
import com.github.tartaricacid.netmusic.tileentity.TileEntityMusicPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = TileEntityMusicPlayer.class, remap = false)
public abstract class DiscPlaybackMixin {
    @Inject(method = "lambda$setPlayToClient$0", at = @At("TAIL"))
    private void trainresync$played(SongInfo original, SongInfo resolved, CallbackInfo ci) {
        DiscBurner.played(original.songUrl);
    }
}
