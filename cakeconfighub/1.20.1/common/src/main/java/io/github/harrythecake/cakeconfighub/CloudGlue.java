package io.github.harrythecake.cakeconfighub;

import io.github.harrythecake.cakeconfighub.cloud.Cloud;
import io.github.harrythecake.cakeconfighub.cloud.CloudService;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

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
				mc.getMinecraftSessionService().joinServer(user.getGameProfile(), user.getAccessToken(), serverId);  // authlib 4 (1.20.1): a GameProfile, not a UUID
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

	/**
	 * A press's answer as text. Its arguments (the account label a server sent, the address, …) go in as literal text
	 * only, cleaned once more ({@link io.github.harrythecake.cakeconfighub.cloud.Api#cleanText}: no {@code §} codes,
	 * no control characters, capped), so a server can't style, break or flood the line.
	 */
	static MutableComponent text(CloudService.Message m) {
		Object[] args = m.args().stream()
				.map(a -> Component.literal(io.github.harrythecake.cakeconfighub.cloud.Api.cleanText(a, io.github.harrythecake.cakeconfighub.cloud.Api.MAX_SHOWN)))
				.toArray();
		return Component.translatable(m.key(), args);
	}
}
