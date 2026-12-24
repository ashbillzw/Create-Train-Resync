package com.ashbill.trainresync.mixin;

import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import com.llamalad7.mixinextras.MixinExtrasBootstrap;

import net.minecraftforge.fml.loading.LoadingModList;


public class TrainResyncMixinPlugin implements IMixinConfigPlugin {
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo info) {
        if (!mixinClassName.equals("com.ashbill.trainresync.mixin.cauldron.HeatableBlockEntityMixin")) return;
        // Keep Farmer's Delight's complete heat logic, including any other mods' injections.
        String read = "(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;";
        int reads = 0;
        for (var method : targetClass.methods) {
            if (!method.name.equals("isHeated") || !method.desc.equals("(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)Z")) continue;
            for (var insn : method.instructions) {
                if (insn instanceof MethodInsnNode call && call.getOpcode() == Opcodes.INVOKEVIRTUAL
                        && call.owner.equals("net/minecraft/world/level/Level")
                        && (call.name.equals("getBlockState") || call.name.equals("m_8055_"))
                        && call.desc.equals(read)) {
                    call.setOpcode(Opcodes.INVOKESTATIC);
                    call.owner = "com/ashbill/trainresync/compat/cauldron/CauldronViews";
                    call.name = "heat";
                    call.desc = "(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;";
                    reads++;
                }
            }
        }
        if (reads != 2) throw new IllegalStateException("Unexpected Farmer's Delight heat reads: " + reads);
    }
    @Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo info) {}

    @Override public void onLoad(String mixinPackage) {
        MixinExtrasBootstrap.init();
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        LoadingModList mods = LoadingModList.get();
        String prefix = "com.ashbill.trainresync.mixin.";
        if (mixinClassName.equals(prefix + "client.ComputerMenuScreenMixin") || mixinClassName.equals(prefix + "DiscPlaybackMixin")) return hasMods(mods, "netmusic");
        if (mixinClassName.equals(prefix + "client.BackgroundLaunchMixin"))
            return Boolean.getBoolean("niijima.background");
        if (mixinClassName.equals(prefix + "client.MaidStorageScrollMixin")) {
            return hasVersion(mods, "maid_storage_manager", "1.15.6");
        }
        if (mixinClassName.equals(prefix + "client.VoiceChatSetupHintMixin")) return hasMods(mods, "voicechat");
        if (mixinClassName.equals(prefix + "client.BinocularVoiceKeyMixin")) return hasMods(mods, "voicechat", "create_radar");
        if (mixinClassName.equals(prefix + "ria.SeatKeyMixin")) return hasMods(mods, "riautomobility");
        if (mixinClassName.equals(prefix + "ria.JadeSeatKeyMixin")) return hasMods(mods, "riautomobility", "jade", "jei");
        if (mixinClassName.startsWith(prefix + "vvvf.")) {
            // Older Niijima builds already include these hooks.
            return hasMods(mods, "create", "vvvf_simulator_lib") && hasVersion(mods, "create_vvvf_simulator", "1.2.1");
        }
        if (mixinClassName.startsWith(prefix + "search.fruitsdelight.")) return hasMods(mods, "jei", "fruitsdelight");
        if (mixinClassName.startsWith(prefix + "search.modernfix.")) return hasMods(mods, "jei", "modernfix");
        if (mixinClassName.startsWith(prefix + "search.")) return hasMods(mods, "jei");

        if (mixinClassName.startsWith(prefix + "cauldron.")) {
            if (!com.ashbill.trainresync.compat.cauldron.CauldronCompatibility.available()) return false;
            if (mixinClassName.startsWith(prefix + "cauldron.tavern.")) return hasMods(mods, "kaleidoscope_tavern");
            if (mixinClassName.startsWith(prefix + "cauldron.cookery.")) return hasMods(mods, "kaleidoscope_cookery");
            if (mixinClassName.startsWith(prefix + "cauldron.supplementaries.")) return hasMods(mods, "supplementaries");
            if (mixinClassName.startsWith(prefix + "cauldron.jei.")) return hasMods(mods, "jei");
            return true;
        }
        if (mixinClassName.equals(prefix + "vanilla.LeashableTagMixin"))
            return com.ashbill.trainresync.config.NiijimaPack.MANAGED;
        if (mixinClassName.equals(prefix + "localization.RplClientMessageMixin"))
            return hasMods(mods, "ritchiesprojectilelib");
        if (mixinClassName.startsWith(prefix + "xaeros.")) return hasMods(mods, "xaeroworldmap");
        if (mixinClassName.startsWith(prefix + "railways.")) return hasMods(mods, "railways");
        if (mixinClassName.startsWith(prefix + "chloride.")) return hasMods(mods, "chloride");
        if (mixinClassName.equals(prefix + "create.SoapFanMixin"))
            return hasMods(mods, "create", "supplementaries", "moonlight");
        if (mixinClassName.equals(prefix + "create.schedule.client.SchedulePreviewMixin"))
            return hasMods(mods, "create") && hasVersion(mods, "watut", "1.20.1-1.2.3");
        if (mixinClassName.startsWith(prefix + "create.")) return hasMods(mods, "create");
        if (mixinClassName.equals(prefix + "cookery.StockpotCarrierMixin")) {
            return hasMods(mods, "farmersdelight") && hasVersion(mods, "kaleidoscope_cookery", "1.7.0-forge+mc1.20.1");
        }
        if (mixinClassName.equals(prefix + "AutoRestartTaskMixin")) {
            return hasVersion(mods, "auto_restart", "2.0.2");
        }
        if (mixinClassName.startsWith(prefix + "inbox.")) return hasMods(mods, "email");
        if (mixinClassName.startsWith(prefix + "kubejs.")) return hasMods(mods, "kubejs");
        if (mixinClassName.startsWith(prefix + "oei.")) {
            return hasVersion(mods, "oneenoughitem", "1.0.5.1");
        }
        if (mixinClassName.startsWith(prefix + "pantographs.")) return hasMods(mods, "pantographsandwires");
        if (mixinClassName.startsWith(prefix + "maid.")) return hasMods(mods, "touhou_little_maid");
        if (mixinClassName.startsWith(prefix + "trainlights.")) return hasMods(mods, "ctl");
        if (mixinClassName.equals(prefix + "supplementaries.SuspiciousBlockJeiMixin"))
            return hasMods(mods, "supplementaries", "moonlight", "jei");
        if (mixinClassName.startsWith(prefix + "supplementaries.")) return hasMods(mods, "supplementaries", "moonlight");
        if (mixinClassName.startsWith(prefix + "simpleplanes.")) return hasMods(mods, "simpleplanes", "supplementaries");
        if (mixinClassName.startsWith(prefix + "shaders.")) return hasMods(mods, "oculus", "irisflw", "flywheel");
        if (mixinClassName.startsWith(prefix + "mcef.")) {
            return hasMods(mods, "mcef")
                    && System.getProperty("os.name").toLowerCase(Locale.ROOT).startsWith("windows");
        }
        return true;
    }

    private static boolean hasVersion(LoadingModList mods, String id, String version) {
        var file = mods.getModFileById(id);
        return file != null && file.getMods().stream().anyMatch(mod ->
                mod.getModId().equals(id) && mod.getVersion().toString().equals(version));
    }

    private static boolean hasMods(LoadingModList mods, String... ids) {
        for (String id : ids) {
            if (mods.getModFileById(id) == null) return false;
        }
        return true;
    }
}
