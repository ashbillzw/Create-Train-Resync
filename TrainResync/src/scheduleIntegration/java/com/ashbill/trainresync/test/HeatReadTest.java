package com.ashbill.trainresync.test;

import com.ashbill.trainresync.mixin.TrainResyncMixinPlugin;
import net.minecraft.launchwrapper.Launch;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;

final class HeatReadTest {
    static void run() throws Exception {
        String name = "vectorwing.farmersdelight.common.block.entity.HeatableBlockEntity";
        var node = new ClassNode();
        new ClassReader(Launch.classLoader.getClassBytes(name)).accept(node, 0);
        new TrainResyncMixinPlugin().preApply(name, node,
                "com.ashbill.trainresync.mixin.cauldron.HeatableBlockEntityMixin", null);
        var method = node.methods.stream().filter(m -> m.name.equals("isHeated")).findFirst().orElseThrow();
        new Analyzer<>(new BasicVerifier()).analyze(node.name, method);
        int reads = 0;
        for (var insn : method.instructions)
            if (insn instanceof MethodInsnNode call && call.owner.endsWith("/CauldronViews") && call.name.equals("heat")) reads++;
        if (reads != 2) throw new AssertionError("Missing heat reads: " + reads);
        System.out.println("Verified Farmer's Delight heat reads");
    }
}
