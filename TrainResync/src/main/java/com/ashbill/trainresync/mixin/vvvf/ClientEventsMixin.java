package com.ashbill.trainresync.mixin.vvvf;

import com.ashbill.trainresync.compat.vvvf.RailJointSound;
import com.ashbill.trainresync.compat.vvvf.TrainAudio;
import createvvvfsim.ClientEvents;
import createvvvfsim.CommonEvents;
import createvvvfsim.Configs;
import genengine.VVVFSoundGen;
import loader.IRLoader;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.common.MinecraftForge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ClientEvents.class, remap = false)
abstract class ClientEventsMixin {
    @Inject(method = "registerCommand", at = @At("HEAD"), cancellable = true)
    private static void skipGlobalCommand(CallbackInfo ci) { ci.cancel(); }

    @Inject(method = "onInit", at = @At("RETURN"))
    private static void setup(CallbackInfo ci) {
        MinecraftForge.EVENT_BUS.register(RailJointSound.class);
    }

    @Inject(method = "onJoin", at = @At(value = "INVOKE", target = "Lcreatevvvfsim/FSmoother;reloadCreate()V"), cancellable = true)
    private static void join(ClientPlayerNetworkEvent.LoggingIn event, CallbackInfo ci) {
        TrainAudio.connected = CommonEvents.channel.isRemotePresent(event.getConnection());
        IRLoader.loadIR(Configs.default_ir);
        VVVFSoundGen.reloadData();
        ci.cancel();
    }

    @Inject(method = "onExit", at = @At("HEAD"))
    private static void leave(CallbackInfo ci) {
        TrainAudio.connected = false;
    }
}
