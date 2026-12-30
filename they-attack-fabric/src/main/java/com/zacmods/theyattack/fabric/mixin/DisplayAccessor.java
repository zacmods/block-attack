package com.zacmods.theyattack.fabric.mixin;

import com.mojang.math.Transformation;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Reaches Display's private setters (private in 26.4). */
@Mixin(Display.class)
public interface DisplayAccessor {
	@Invoker("setPosRotInterpolationDuration")
	void theyattack$setPosRotInterpolationDuration(int ticks);

	@Invoker("setTransformation")
	void theyattack$setTransformation(Transformation transformation);

	@Invoker("setBillboardConstraints")
	void theyattack$setBillboardConstraints(Display.BillboardConstraints constraints);

	@Invoker("setViewRange")
	void theyattack$setViewRange(float range);

	@Invoker("setBrightnessOverride")
	void theyattack$setBrightnessOverride(Brightness brightness);
}
