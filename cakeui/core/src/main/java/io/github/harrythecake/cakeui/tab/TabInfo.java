package io.github.harrythecake.cakeui.tab;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The pieces of the tab list's header and footer as plain text (no Minecraft classes, unit-tested). Monumenta writes
 * "Connected to proxy: &lt;velocity-17&gt; shard: &lt;ring-4&gt;" in the header and
 * "The Impenetrable: 2m 03s | Total players: 34" in the footer; other servers may write something like it. Anything
 * not found is "" (numbers -1). Only what the server already shows the player in the tab list.
 */
public record TabInfo(String proxy, String shard, String timerName, String timer, int total) {
	public static final TabInfo NONE = new TabInfo("", "", "", "", -1);

	private static final Pattern PROXY = Pattern.compile("(?i)proxy:\\s*<([^>]{1,64})>");
	private static final Pattern SHARD = Pattern.compile("(?i)shard:\\s*<([^>]{1,64})>");
	private static final Pattern TOTAL = Pattern.compile("(?i)total players:\\s*(\\d{1,6})");
	/** "Name: 2m 03s" (also "1h 2m", "45s", "1d 4h"): a name, a colon, then only number+unit parts. */
	private static final Pattern TIMER = Pattern.compile("^(.{1,48}?):\\s*((?:\\d{1,4}\\s*[dhms]\\s*)+)$");

	public static TabInfo parse(String header, String footer) {
		String all = (header == null ? "" : header) + "\n" + (footer == null ? "" : footer);
		String proxy = group(PROXY, all);
		String shard = group(SHARD, all);
		String total = group(TOTAL, all);
		String timerName = "";
		String timer = "";
		for (String line : all.split("\n")) {
			for (String part : line.split("\\|")) {
				Matcher m = TIMER.matcher(part.strip());
				if (m.matches()) {
					timerName = m.group(1).strip();
					timer = m.group(2).strip();
					break;
				}
			}
			if (!timer.isEmpty()) {
				break;
			}
		}
		return new TabInfo(proxy, shard, timerName, timer, total.isEmpty() ? -1 : Integer.parseInt(total));
	}

	private static String group(Pattern p, String text) {
		Matcher m = p.matcher(text);
		return m.find() ? m.group(1).strip() : "";
	}

	/**
	 * The lines to show from a header or footer text: split at line breaks, blank lines at the start and end dropped
	 * (servers pad the tab list with them), blank lines inside kept as one empty line.
	 */
	public static List<String> lines(String text) {
		List<String> out = new ArrayList<>();
		if (text == null || text.isBlank()) {
			return out;
		}
		for (String l : text.split("\n", -1)) {
			out.add(l.stripTrailing());
		}
		while (!out.isEmpty() && out.get(0).isBlank()) {
			out.remove(0);
		}
		while (!out.isEmpty() && out.get(out.size() - 1).isBlank()) {
			out.remove(out.size() - 1);
		}
		return out;
	}
}
