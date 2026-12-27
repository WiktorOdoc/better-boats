package io.github.wiktorodoc.betterboats.client.compat;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import io.github.wiktorodoc.betterboats.client.screen.BetterBoatsConfigScreen;

/** Only loaded by Mod Menu, through its entrypoint. Nothing else may reference this class, as Mod Menu is optional. */
public final class ModMenuIntegration implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return BetterBoatsConfigScreen::new;
	}
}
