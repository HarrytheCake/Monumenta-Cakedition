package io.github.harrythecake.cakedisplay;

/** What the Fabric self-test reads from {@link HealthBars} (development only). */
public final class SelfTestAccess {
	private SelfTestAccess() {
	}

	public static boolean drawnSince(int id, long tick) {
		return HealthBars.drawnSince(id, tick);
	}

	public static long textsBuilt() {
		return HealthBars.textsBuilt();
	}

	/** Designs built so far (the self-test checks that unchanged mobs build none). */
	public static long designBuilds() {
		return HealthBars.designBuilds();
	}

	public static long sightChecks() {
		return HealthBars.sightChecks();
	}

	public static void timing(boolean on) {
		HealthBars.timing = on;
		HealthBars.nanos = 0;
		HealthBars.bars = 0;
	}

	/** Average render-thread time per drawn bar so far, in microseconds (needs timing on). */
	public static String microsPerBar() {
		return HealthBars.bars == 0 ? "-" : String.format(java.util.Locale.ROOT, "%.1f", HealthBars.nanos / 1000.0 / HealthBars.bars);
	}
}
