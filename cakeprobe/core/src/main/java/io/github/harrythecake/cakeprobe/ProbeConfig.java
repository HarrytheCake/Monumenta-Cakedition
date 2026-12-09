package io.github.harrythecake.cakeprobe;

import com.google.gson.JsonSyntaxException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@code config/cakeprobe/config.json}: the rate limit, how often the writer flushes, and one switch per recorded
 * source (all on). Written with the defaults when missing; unknown or broken values fall back to the defaults.
 */
public final class ProbeConfig {
	private static final Logger LOG = LoggerFactory.getLogger("cakeprobe");

	/** More new captures than this within a minute pauses recording (design Q20); 0 = no limit. */
	public int rateLimitPerMinute = 2000;
	/** Seconds between the background writer's flushes. */
	public int flushSeconds = 3;
	/** Recording switches per source id (inventory, container, ground, frame, equipment, chat). */
	public Map<String, Boolean> record = defaults();

	private static Map<String, Boolean> defaults() {
		Map<String, Boolean> m = new LinkedHashMap<>();
		for (Source s : Source.values()) {
			if (s.recorded()) {
				m.put(s.id(), true);
			}
		}
		return m;
	}

	public boolean records(Source s) {
		return s.recorded() && record.getOrDefault(s.id(), true);
	}

	public static ProbeConfig load(Path file) {
		ProbeConfig c = null;
		if (Files.exists(file)) {
			try {
				c = Json.LINE.fromJson(Files.readString(file), ProbeConfig.class);
			} catch (IOException | JsonSyntaxException e) {
				LOG.warn("CakeProbe: can't read {} ({}); using the defaults", file, e.toString());
			}
		}
		boolean write = c == null;
		if (c == null) {
			c = new ProbeConfig();
		}
		c.fix();
		if (write) {
			c.save(file);
		}
		return c;
	}

	void fix() {
		if (rateLimitPerMinute < 0) {
			rateLimitPerMinute = 2000;
		}
		if (flushSeconds < 1 || flushSeconds > 300) {
			flushSeconds = 3;
		}
		Map<String, Boolean> m = defaults();
		if (record != null) {
			for (Map.Entry<String, Boolean> e : record.entrySet()) {
				if (m.containsKey(e.getKey()) && e.getValue() != null) {
					m.put(e.getKey(), e.getValue());
				}
			}
		}
		record = m;
	}

	public void save(Path file) {
		try {
			Files.createDirectories(file.getParent());
			Files.writeString(file, Json.PRETTY.toJson(this));
		} catch (IOException e) {
			LOG.warn("CakeProbe: can't write {}: {}", file, e.toString());
		}
	}
}
