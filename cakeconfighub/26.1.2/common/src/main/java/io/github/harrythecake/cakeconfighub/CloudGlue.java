package io.github.harrythecake.cakeconfighub;

import io.github.harrythecake.cakeconfighub.cloud.Cloud;
import io.github.harrythecake.cakeconfighub.cloud.CloudService;
import net.minecraft.util.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;

/**
 * The game's side of the cloud (ADR 0025; {@link Cloud.Game}): answers on the render thread, the player's Minecraft
 * session for "Sign in with Minecraft" (Mojang's joinServer, what joining a server does: the access token goes to
 * Mojang only, never to the cloud server), and the account's web page after the game's own link warning.
 */
final class CloudGlue implements Cloud.Game {
	static void install() {
		Cloud.setGame(new CloudGlue());
	}

	@Override
	public void execute(Runnable r) {
		Minecraft.getInstance().execute(r);
	}

	@Override
	public CloudService.MojangSession session() {
		Minecraft mc = Minecraft.getInstance();
		User user = mc.getUser();
		if (user == null) {
			return null;
		}
		return new CloudService.MojangSession() {
			@Override
			public String username() {
				return user.getName();
			}

			@Override
			public void joinServer(String serverId) throws Exception {
				mc.services().sessionService().joinServer(user.getProfileId(), user.getAccessToken(), serverId);
			}
		};
	}

	@Override
	public void openLink(String url) {
		Minecraft mc = Minecraft.getInstance();
		Screen back = mc.screen;
		mc.setScreen(new ConfirmLinkScreen(yes -> {
			if (yes) {
				Util.getPlatform().openUri(url);
			}
			mc.setScreen(back);
		}, url, true));
	}
}
