package io.github.harrythecake.cakeconfighub.cloud;

import io.github.harrythecake.cakeconfighub.json.Json;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * The profiles this PC got from someone's share link, {@code <cloud dir>/shared-links.json} (per PC, like the token:
 * never in a profile or a shared Cake folder). For each copy: the link's server and code, so "Update from link" can
 * read the owner's newer version, and the owner's profile name. Only the link is kept here; the copy itself is an
 * ordinary profile of this PC (author's choice 2026-12-10: a copy that can be updated from the link until its owner
 * stops sharing it). A file that can't be read counts as empty (the copies stay; only "Update from link" is lost).
 */
public final class SharedLinks {
	public static final String FILE = "shared-links.json";
	/** The most copies remembered (a file holding more is cut, by name). */
	static final int MAX = 100;

	/**
	 * @param server  the link's server (an address CakeCloud accepts)
	 * @param code    the share code, normalized
	 * @param from    the owner's profile name at the last read
	 * @param version the version read last
	 * @param updated when this PC last read it (ISO instant)
	 */
	public record Link(String server, String code, String from, long version, String updated) {
		/** The link as the owner shared it: {@code <server>/#share=SHARE-…}. */
		public String url() {
			return server + "/#share=" + Api.formatKey(code);
		}
	}

	private final Map<String, Link> links = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

	public Map<String, Link> all() {
		return java.util.Collections.unmodifiableMap(links);
	}

	public Link get(String profile) {
		return links.get(profile);
	}

	public void put(String profile, Link link) {
		links.remove(profile);
		links.put(profile, link);
	}

	public boolean remove(String profile) {
		return links.remove(profile) != null;
	}

	public static SharedLinks load(Path cloudDir) {
		SharedLinks out = new SharedLinks();
		Path f = cloudDir.resolve(FILE);
		if (!Files.isRegularFile(f)) {
			return out;
		}
		try {
			if (Files.size(f) > 256 * 1024) {
				return out;
			}
			Map<String, Object> m = Json.parseObject(Files.readString(f, StandardCharsets.UTF_8), FILE);
			Map<String, Object> l = Json.obj(m.get("links"));
			if (l == null) {
				return out;
			}
			for (Map.Entry<String, Object> e : l.entrySet()) {
				if (out.links.size() >= MAX) {
					break;
				}
				Map<String, Object> d = Json.obj(e.getValue());
				if (d == null || !Api.validName(e.getKey())) {
					continue;
				}
				URI server = Api.parseServer(Json.str(d.get("server")));
				String code = Api.normalizeKey(Json.str(d.get("code")), Api.SHARE_PREFIX);
				String from = Json.str(d.get("from"));
				if (server == null || code == null) {
					continue;
				}
				out.links.put(e.getKey(), new Link(server.toString(), code, Api.validName(from) ? from : "?", Math.max(0, Json.num(d.get("version"), 0)),
						Api.cleanText(Json.str(d.get("updated")), Api.MAX_SHOWN)));
			}
		} catch (IOException | RuntimeException e) {
			// unreadable: no links (the copies themselves are untouched)
		}
		return out;
	}

	public void save(Path cloudDir) throws IOException {
		Map<String, Object> l = new LinkedHashMap<>();
		links.forEach((name, link) -> {
			Map<String, Object> d = new LinkedHashMap<>();
			d.put("server", link.server());
			d.put("code", link.code());
			d.put("from", link.from());
			d.put("version", link.version());
			d.put("updated", link.updated());
			l.put(name, d);
		});
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("format", 1);
		m.put("links", l);
		Files.createDirectories(cloudDir);
		Files2.writeAtomic(cloudDir.resolve(FILE), Json.write(m, true));
	}
}
