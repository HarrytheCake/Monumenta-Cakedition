package io.github.harrythecake.cakesnapshot;

/** A snapshot's age for its header: the lang key and the number ("cakesnapshot.age.minutes", 3 → "3 min ago"). */
public record Age(String key, long amount) {
	public static Age of(long takenMs, long nowMs) {
		long s = Math.max(0, (nowMs - takenMs) / 1000);
		if (s < 60) {
			return new Age("cakesnapshot.age.now", 0);
		}
		if (s < 3600) {
			return new Age("cakesnapshot.age.minutes", s / 60);
		}
		if (s < 86400) {
			return new Age("cakesnapshot.age.hours", s / 3600);
		}
		return new Age("cakesnapshot.age.days", s / 86400);
	}
}
