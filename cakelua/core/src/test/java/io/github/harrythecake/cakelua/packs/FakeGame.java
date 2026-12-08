package io.github.harrythecake.cakelua.packs;

import io.github.harrythecake.cakelua.game.GameView;
import io.github.harrythecake.cakelua.game.Mode;
import io.github.harrythecake.cakelua.game.PackScreen;
import io.github.harrythecake.cakelua.game.TextData;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** A pretend game for the client API's unit tests: fixed data in, every call recorded. */
final class FakeGame implements GameView {
	boolean inWorld = true;
	Mode mode = Mode.STRICT;
	String language = "en_us";
	final List<String> calls = new ArrayList<>();
	final Set<String> keysDown = new HashSet<>();
	final List<Map<String, Object>> entities = new ArrayList<>();
	double lastRadius;
	PackScreen screen;

	@Override
	public boolean inWorld() {
		return inWorld;
	}

	@Override
	public Mode mode() {
		return mode;
	}

	@Override
	public String language() {
		return language;
	}

	@Override
	public Map<String, Object> player() {
		if (!inWorld) return null;
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("name", "Tester");
		m.put("health", 20.0);
		m.put("maxHealth", 20.0);
		m.put("x", 1.5);
		m.put("y", 64.0);
		m.put("z", -2.5);
		m.put("slot", 2);
		return m;
	}

	@Override
	public List<Object> inventory() {
		if (!inWorld) return null;
		List<Object> inv = new ArrayList<>();
		for (int i = 0; i < 41; i++) inv.add(null);
		inv.set(1, Map.of("id", "minecraft:diamond", "count", 3));
		inv.set(40, Map.of("id", "minecraft:shield", "count", 1));
		return inv;
	}

	@Override
	public Map<String, Object> world() {
		return inWorld ? Map.of("dimension", "minecraft:overworld", "time", 1000) : null;
	}

	@Override
	public Map<String, Object> block(int x, int y, int z) {
		return inWorld ? Map.of("id", "minecraft:stone", "x", x, "y", y, "z", z) : null;
	}

	@Override
	public List<Map<String, Object>> entities(double radius, String type) {
		lastRadius = radius;
		return type == null ? entities : entities.stream().filter(e -> type.equals(e.get("type"))).toList();
	}

	@Override
	public Map<String, Object> target() {
		return null;
	}

	@Override
	public boolean keyDown(String pack, String key) {
		return keysDown.contains(pack + ":" + key);
	}

	@Override
	public boolean playSound(String id, float volume, float pitch) {
		calls.add("sound " + id);
		return id.startsWith("minecraft:");
	}

	@Override
	public boolean particle(String id, double x, double y, double z, double dx, double dy, double dz, int count, double speed) {
		calls.add("particle " + id + " " + count);
		return true;
	}

	@Override
	public void toast(TextData title, TextData text) {
		calls.add("toast " + title.plainText());
	}

	@Override
	public void chatShow(TextData text) {
		calls.add("chat.show " + text.plainText());
	}

	@Override
	public void titleShow(TextData title, TextData subtitle, int fadeIn, int stay, int fadeOut) {
		calls.add("title " + (title == null ? "" : title.plainText()));
	}

	@Override
	public void actionbarShow(TextData text) {
		calls.add("actionbar " + text.plainText());
	}

	@Override
	public void sendChat(String text) {
		calls.add("SEND chat " + text);
	}

	@Override
	public void sendCommand(String command) {
		calls.add("SEND command " + command);
	}

	@Override
	public void openScreen(PackScreen screen) {
		calls.add("open screen " + screen.pack);
		this.screen = screen;
	}

	@Override
	public void closeScreen(PackScreen screen) {
		calls.add("close screen " + screen.pack);
		if (this.screen == screen) this.screen = null;
	}

	List<String> sends() {
		return calls.stream().filter(c -> c.startsWith("SEND")).toList();
	}
}
