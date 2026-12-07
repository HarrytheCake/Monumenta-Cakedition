package io.github.harrythecake.cakesound;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Which sound ids are music (design Q2): exact ids or patterns where "*" matches any text. */
public final class MusicList {
	private final List<Pattern> patterns = new ArrayList<>();

	public MusicList(List<String> entries) {
		for (String e : entries) {
			String id = e.trim().toLowerCase(Locale.ROOT);
			if (!id.contains(":")) {
				id = "minecraft:" + id;
			}
			StringBuilder regex = new StringBuilder();
			for (String part : id.split("\\*", -1)) {
				if (!regex.isEmpty()) {
					regex.append(".*");
				}
				regex.append(Pattern.quote(part));
			}
			patterns.add(Pattern.compile(regex.toString()));
		}
	}

	public boolean matches(String soundId) {
		if (soundId == null) {
			return false;
		}
		String id = soundId.toLowerCase(Locale.ROOT);
		for (Pattern p : patterns) {
			if (p.matcher(id).matches()) {
				return true;
			}
		}
		return false;
	}
}
