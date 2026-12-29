package io.github.wiktorodoc.betterboats.client.screen;

import io.github.wiktorodoc.betterboats.client.BetterBoatsConfig;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.IntFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.Component;

/** Changes apply immediately and are saved when the screen closes. Doesn't need Mod Menu itself. */
public final class BetterBoatsConfigScreen extends OptionsSubScreen {
	private static final String KEY = "betterboats.options.";
	private static final double HEIGHT_STEP = 0.25;
	private static final int OPACITY_STEP_PERCENT = 5;
	private static final int DELAY_STEP_MS = 5;

	private boolean changed;

	public BetterBoatsConfigScreen(Screen parent) {
		super(parent, Minecraft.getInstance().options, Component.translatable(KEY + "title"));
	}

	@Override
	protected void addOptions() {
		list.addBig(mode());
		list.addBig(toggle("softCollisions", config -> config.softCollisions, (config, value) -> config.softCollisions = value));
		list.addHeader(Component.translatable(KEY + "header.ghosts"));
		list.addBig(toggle("showGhosts", config -> config.showGhosts, (config, value) -> config.showGhosts = value));
		list.addSmall(
				toggle("otherVanillaGhosts", config -> config.otherVanillaGhosts, (config, value) -> config.otherVanillaGhosts = value),
				toggle("otherPredictedGhosts", config -> config.otherPredictedGhosts, (config, value) -> config.otherPredictedGhosts = value),
				toggle("ownVanillaGhost", config -> config.ownVanillaGhost, (config, value) -> config.ownVanillaGhost = value),
				toggle("ownPredictedGhost", config -> config.ownPredictedGhost, (config, value) -> config.ownPredictedGhost = value));
		list.addSmall(
				slider("ghostHeightOffset", BetterBoatsConfig.MIN_HEIGHT_OFFSET, BetterBoatsConfig.MAX_HEIGHT_OFFSET, HEIGHT_STEP,
						config -> config.ghostHeightOffset, (config, value) -> config.ghostHeightOffset = value,
						step -> Component.translatable(KEY + "value.blocks", String.format("%.2f", step * HEIGHT_STEP))),
				slider("ghostOpacity", BetterBoatsConfig.MIN_OPACITY, BetterBoatsConfig.MAX_OPACITY, OPACITY_STEP_PERCENT / 100.0,
						config -> config.ghostOpacity, (config, value) -> config.ghostOpacity = value,
						step -> Component.translatable(KEY + "value.percent", step * OPACITY_STEP_PERCENT)));

		list.addHeader(Component.translatable(KEY + "header.measuring"));
		list.addSmall(toggle("overlay", config -> config.overlay, (config, value) -> config.overlay = value), speedUnit());
		list.addBig(slider("delayOffsetMs", BetterBoatsConfig.MIN_DELAY_OFFSET_MS, BetterBoatsConfig.MAX_DELAY_OFFSET_MS, DELAY_STEP_MS,
				config -> config.delayOffsetMs, (config, value) -> config.delayOffsetMs = value,
				step -> Component.translatable(KEY + "value.ms", step * DELAY_STEP_MS)));
	}

	private OptionInstance<Boolean> toggle(String name, Function<BetterBoatsConfig, Boolean> getter, BiConsumer<BetterBoatsConfig, Boolean> setter) {
		return OptionInstance.createBoolean(KEY + name, tooltip(name), getter.apply(BetterBoatsConfig.get()), value -> {
			setter.accept(BetterBoatsConfig.get(), value);
			changed = true;
		});
	}

	private OptionInstance<Boolean> mode() {
		return OptionInstance.createBoolean(KEY + "mode", tooltip("mode"),
				(caption, debug) -> Options.genericValueLabel(caption, Component.translatable(KEY + (debug ? "mode.debug" : "mode.predicted"))),
				BetterBoatsConfig.get().mode == BetterBoatsConfig.Mode.DEBUG,
				debug -> {
					BetterBoatsConfig.get().mode = debug ? BetterBoatsConfig.Mode.DEBUG : BetterBoatsConfig.Mode.PREDICTED;
					changed = true;
				});
	}

	private OptionInstance<Boolean> speedUnit() {
		return OptionInstance.createBoolean(KEY + "speedUnit", tooltip("speedUnit"),
				(caption, kmh) -> Options.genericValueLabel(caption, Component.literal(
						(kmh ? BetterBoatsConfig.SpeedUnit.KILOMETERS_PER_HOUR : BetterBoatsConfig.SpeedUnit.METERS_PER_SECOND).label)),
				BetterBoatsConfig.get().speedUnit == BetterBoatsConfig.SpeedUnit.KILOMETERS_PER_HOUR,
				kmh -> {
					BetterBoatsConfig.get().speedUnit = kmh ? BetterBoatsConfig.SpeedUnit.KILOMETERS_PER_HOUR : BetterBoatsConfig.SpeedUnit.METERS_PER_SECOND;
					changed = true;
				});
	}

	/** A slider over whole steps, as vanilla's only has integer ranges. */
	private OptionInstance<Integer> slider(String name, double min, double max, double stepSize,
			Function<BetterBoatsConfig, Double> getter, BiConsumer<BetterBoatsConfig, Double> setter, IntFunction<Component> label) {
		int minStep = (int) Math.round(min / stepSize);
		int maxStep = (int) Math.round(max / stepSize);
		int initial = Math.clamp(Math.round(getter.apply(BetterBoatsConfig.get()) / stepSize), minStep, maxStep);
		return new OptionInstance<>(KEY + name, tooltip(name),
				(caption, step) -> Options.genericValueLabel(caption, label.apply(step)),
				new OptionInstance.IntRange(minStep, maxStep), initial,
				step -> {
					setter.accept(BetterBoatsConfig.get(), Math.round(step * stepSize * 100.0) / 100.0); // No 0.35000000000000003 in the file
					changed = true;
				});
	}

	private static <T> OptionInstance.TooltipSupplier<T> tooltip(String name) {
		return OptionInstance.cachedConstantTooltip(Component.translatable(KEY + name + ".tooltip"));
	}

	@Override
	public void removed() {
		if (changed) {
			BetterBoatsConfig.save();
			changed = false;
		}
	}
}
