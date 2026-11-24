package io.github.harrythecake.cakedisplay.design;

import io.github.harrythecake.cakeui.api.CakeUIApi;
import io.github.harrythecake.cakeui.api.CakeUIPlugin;

/** CakeUI's plugin entrypoint (only loaded when CakeUI is there): hooks designs in when CakeUI is new enough. */
public final class CakeDisplayCakeUIPlugin implements CakeUIPlugin {
	@Override
	public void register(CakeUIApi api) {
		if (CakeUILink.ready()) {
			CakeUIDesigns.hook();
		}
	}
}
