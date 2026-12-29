package com.zacmods.blockattack.fabric.mixin;

import com.mojang.math.Transformation;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Reaches Display's private setters (private in 26.4). */
@Mixin(Display.class)
public interface DisplayAccessor {
	@Invoker("setPosRotInterpolationDuration")
	void blockattack$setPosRotInterpolationDuration(int ticks);

	@Invoker("setTransformation")
	void blockattack$setTransformation(Transformation transformation);

	@Invoker("setBillboardConstraints")
	void blockattack$setBillboardConstraints(Display.BillboardConstraints constraints);

	@Invoker("setViewRange")
	void blockattack$setViewRange(float range);

	@Invoker("setBrightnessOverride")
	void blockattack$setBrightnessOverride(Brightness brightness);
}
