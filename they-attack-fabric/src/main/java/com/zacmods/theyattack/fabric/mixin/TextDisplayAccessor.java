package com.zacmods.theyattack.fabric.mixin;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Reaches TextDisplay's private setters (private in 26.4). */
@Mixin(Display.TextDisplay.class)
public interface TextDisplayAccessor {
	@Invoker("setText")
	void theyattack$setText(Component text);

	@Invoker("setLineWidth")
	void theyattack$setLineWidth(int width);

	@Invoker("setBackgroundColor")
	void theyattack$setBackgroundColor(int argb);
}
