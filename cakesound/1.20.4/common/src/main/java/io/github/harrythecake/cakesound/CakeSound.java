package io.github.harrythecake.cakesound;

import io.github.harrythecake.cakesound.platform.Services;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;

/**
 * CakeSound in game: the player's files, the {@link Director}, the {@link MusicPlayer} and the {@link Catalog}; the
 * loader part calls {@link #load}, {@link #tick}, {@link #onJoin}, {@link #onLeave}; the mixins call
 * {@link #onServerSound}, {@link #onServerStop}, {@link #holdVanillaMusic}, {@link #ownTrackFile}. Render thread.
 */
public final class CakeSound {
	public static final String MOD_ID = CakeSoundMod.MOD_ID;

	private static Settings settings = new Settings();
	private static Playlists playlists = new Playlists();
	private static Replacements replacements = new Replacements();
	private static LocalTracks local = new LocalTracks();
	private static MusicList musicList = settings.musicList();
	/** The joined server's rules; null outside a server or world. */
	private static Places places;
	private static String server;
	private static Catalog catalog;
	private static long ticks;

	static final MusicPlayer PLAYER = new MusicPlayer();
	static final Director DIRECTOR = new Director(new Director.Library() {
		@Override
		public Settings settings() {
			return settings;
		}

		@Override
		public String replacement(String event) {
			return replacements.get(event);
		}

		@Override
		public boolean placeholder(String track) {
			Catalog.Entry e = catalog().get(track);
			return e != null && e.placeholder();
		}

		@Override
		public Playlist playlist(String name) {
			return playlists.get(name);
		}

		@Override
		public PlaceRule rule(String place) {
			return places != null ? places.rule(place) : PlaceRule.MONUMENTA;
		}

		@Override
		public String pin() {
			return places != null ? places.pin : null;
		}
	}, PLAYER, new Random());

	private CakeSound() {
	}

	// --- files ---

	static Path configDir() {
		return Services.PLATFORM.configDir().resolve(MOD_ID);
	}

	/** {@code <game>/cakeseries/cakesound} (Cakedition ADR 0026; {@code <game>/cakesound} before 0.1.1, moved once). */
	static Path dataDir() {
		return CakeSeriesDir.of(Services.PLATFORM.gameDir(), MOD_ID, org.slf4j.LoggerFactory.getLogger("CakeSound")::info);
	}

	static Path musicDir() {
		return dataDir().resolve("music");
	}

	private static Path placesFile() {
		return dataDir().resolve(server).resolve("places.json");
	}

	/** Reads every file again (start, /cakesound reload, CakeConfighub). */
	public static void load() {
		settings = Settings.load(configDir().resolve("config.json5"));
		musicList = settings.musicList();
		playlists = Playlists.load(configDir().resolve("playlists.json"));
		replacements = Replacements.load(configDir().resolve("replacements.json"));
		local = LocalTracks.scan(musicDir());
		if (server != null) {
			places = Places.load(placesFile());
		}
		catalog = null;
		if (!settings.enabled) {
			DIRECTOR.leave();
		} else {
			DIRECTOR.rulesChanged();
		}
	}

	static void saveSettings() {
		try {
			settings.fix().save(configDir().resolve("config.json5"));
			musicList = settings.musicList();
		} catch (IOException e) {
			CakeSoundMod.LOG.warn("CakeSound: could not save the settings: {}", e.toString());
		}
	}

	static void savePlaylists() {
		try {
			playlists.save(configDir().resolve("playlists.json"));
		} catch (IOException e) {
			CakeSoundMod.LOG.warn("CakeSound: could not save the playlists: {}", e.toString());
		}
		DIRECTOR.rulesChanged();
	}

	static void saveReplacements() {
		try {
			replacements.save(configDir().resolve("replacements.json"));
		} catch (IOException e) {
			CakeSoundMod.LOG.warn("CakeSound: could not save the replacements: {}", e.toString());
		}
	}

	static void savePlaces() {
		if (places == null) {
			return;
		}
		try {
			places.save(placesFile());
		} catch (IOException e) {
			CakeSoundMod.LOG.warn("CakeSound: could not save the place rules: {}", e.toString());
		}
		DIRECTOR.rulesChanged();
	}

	public static Settings settings() {
		return settings;
	}

	static Playlists playlists() {
		return playlists;
	}

	static Replacements replacements() {
		return replacements;
	}

	static LocalTracks local() {
		return local;
	}

	/** The joined server's places, or null (not in a server or world). */
	static Places places() {
		return places;
	}

	static Catalog catalog() {
		if (catalog == null) {
			catalog = Catalog.build(Minecraft.getInstance(), settings, local);
		}
		return catalog;
	}

	/** Resources reloaded (resource packs on or off): the catalog is read again when next needed. */
	public static void invalidateCatalog() {
		catalog = null;
		TrackLengths.clear();
	}

	/** Own tracks were added: scan the folder; the sounds reload with the next resource reload or play. */
	static void rescanOwnTracks() {
		local = LocalTracks.scan(musicDir());
		catalog = null;
		TrackLengths.clear();
	}

	// --- game events ---

	public static void onJoin(Minecraft mc) {
		DIRECTOR.leave();
		server = Places.folderName(serverKey(mc));
		places = Places.load(placesFile());
		syncPlace(mc);
	}

	public static void onLeave() {
		DIRECTOR.leave();
		PLAYER.stopAll();
		places = null;
		server = null;
	}

	public static void tick(Minecraft mc) {
		ticks++;
		if (settings.enabled && places != null) {
			syncPlace(mc);
		}
		DIRECTOR.tick(ticks);
		PLAYER.tick(mc);
	}

	private static void syncPlace(Minecraft mc) {
		if (mc.level == null || places == null) {
			return;
		}
		String place = Places.placeOf(mc.level.dimension().location().toString());
		if (!place.equals(DIRECTOR.place())) {
			if (places.see(place)) {
				try {
					places.save(placesFile());
				} catch (IOException e) {
					CakeSoundMod.LOG.warn("CakeSound: could not save the place list: {}", e.toString());
				}
			}
			DIRECTOR.placeChanged(place);
		}
	}

	/** A sound from the server: true = it's music, CakeSound took it (it won't play as sent). */
	public static boolean onServerSound(ResourceLocation id) {
		Minecraft mc = Minecraft.getInstance();
		if (!settings.enabled || mc.level == null || places == null || !musicList.matches(id.toString())) {
			return false;
		}
		syncPlace(mc); // a shard change and its first cue come in the same batch of packets
		Catalog.Entry e = catalog().get(id.toString());
		DIRECTOR.cue(id.toString(), e != null ? e.kind() : Kind.PLACE);
		return true;
	}

	/** The server's /stopsound: one music event, or (no name) every sound of a music category or everything. */
	public static void onServerStop(ResourceLocation name, SoundSource source) {
		if (!settings.enabled || places == null) {
			return;
		}
		if (name != null) {
			if (musicList.matches(name.toString())) {
				DIRECTOR.stop(name.toString());
			}
		} else if (source == null || source == SoundSource.RECORDS || source == SoundSource.MUSIC || source == SoundSource.MASTER) {
			DIRECTOR.stop(null);
		}
	}

	/** In a world, with CakeSound on: Minecraft's own music waits while CakeSound plays, and between tracks unless wanted. */
	public static boolean holdVanillaMusic() {
		Minecraft mc = Minecraft.getInstance();
		return settings.enabled && mc.level != null && (PLAYER.active() || !settings.vanillaMusicWhenIdle);
	}

	/** The file of an own track the sound engine asks for, or null. */
	public static Path ownTrackFile(ResourceLocation soundPath) {
		return local.fileForSoundPath(soundPath.getNamespace(), soundPath.getPath());
	}

	// --- the player's presses ---

	static void setEnabled(boolean on) {
		settings.enabled = on;
		saveSettings();
		if (!on) {
			DIRECTOR.leave();
			PLAYER.stopAll();
		} else {
			Minecraft mc = Minecraft.getInstance();
			if (mc.level != null && places != null) {
				syncPlace(mc);
				DIRECTOR.rulesChanged();
			}
		}
	}

	/** Pins a playlist on this server; false when not in a server/world or no such playlist. */
	static boolean pin(String name) {
		Playlist p = playlists.get(name);
		if (places == null || p == null) {
			return false;
		}
		places.pin = p.name;
		places.lastPin = p.name;
		DIRECTOR.forgetHand(); // the pin plays now, not the playlist started by hand
		savePlaces();
		return true;
	}

	static void unpin() {
		if (places != null && places.pin != null) {
			places.pin = null;
			savePlaces();
		}
	}

	/** The pin key: unpin, else pin the last pinned playlist. The chat line says what happened. */
	public static void togglePin(Minecraft mc) {
		if (places == null) {
			return;
		}
		if (places.pin != null) {
			unpin();
			say(mc, Component.translatable("cakesound.pin.off"));
		} else if (places.lastPin != null && pin(places.lastPin)) {
			say(mc, Component.translatable("cakesound.pin.on", places.lastPin));
		} else {
			say(mc, Component.translatable("cakesound.pin.none"));
		}
	}

	public static java.util.List<String> playlistNames() {
		return playlists.names();
	}

	/** {@code /cakesound pin <playlist>}: the answer line. */
	public static Component pinByCommand(String name) {
		if (places == null) {
			return Component.translatable("cakesound.command.notinworld");
		}
		if (!pin(name)) {
			return Component.translatable("cakesound.command.nosuchplaylist", name);
		}
		return Component.translatable("cakesound.pin.on", places.pin);
	}

	/** {@code /cakesound unpin}: the answer line. */
	public static Component unpinByCommand() {
		if (places == null) {
			return Component.translatable("cakesound.command.notinworld");
		}
		unpin();
		return Component.translatable("cakesound.pin.off");
	}

	public static void togglePause(Minecraft mc) {
		boolean paused = DIRECTOR.togglePause();
		say(mc, Component.translatable(paused ? "cakesound.paused" : "cakesound.resumed"));
	}

	public static void next(Minecraft mc) {
		if (!DIRECTOR.next()) {
			say(mc, Component.translatable("cakesound.next.none"));
		}
	}

	static void say(Minecraft mc, Component message) {
		if (mc.player != null) {
			mc.player.displayClientMessage(Component.literal("[CakeSound] ").withStyle(net.minecraft.ChatFormatting.GOLD)
					.append(message.copy().withStyle(net.minecraft.ChatFormatting.GRAY)), false);
		}
	}

	/** The name shown for a track: composer – title from the pack's subtitle, or an own track's file name. */
	static String title(String track) {
		if (track == null) {
			return "";
		}
		if (LocalTracks.isLocal(track)) {
			return local.title(track);
		}
		Catalog.Entry e = catalog().get(track);
		return e != null ? e.title() : track;
	}

	/** "valley", "Instance of white", or the name for "everywhere else". */
	static Component placeName(String place) {
		if (Places.EVERYWHERE_ELSE.equals(place)) {
			return Component.translatable("cakesound.place.otherwise");
		}
		if (place != null && place.startsWith("instance:")) {
			return Component.translatable("cakesound.place.instance", place.substring("instance:".length()));
		}
		return Component.literal(place == null ? "-" : place);
	}

	static Component ruleName(PlaceRule rule) {
		return switch (rule.mode) {
			case MONUMENTA -> Component.translatable("cakesound.rule.monumenta");
			case SILENCE -> Component.translatable("cakesound.rule.silence");
			case PLAYLIST -> Component.translatable("cakesound.rule.playlist", rule.playlist);
		};
	}

	private static String serverKey(Minecraft mc) {
		if (mc.getCurrentServer() != null) {
			return mc.getCurrentServer().ip;
		}
		if (mc.getSingleplayerServer() != null) {
			java.nio.file.Path world = mc.getSingleplayerServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).normalize();
			return "singleplayer_" + world.getFileName();
		}
		return "unknown";
	}
}
