package io.github.harrythecake.cakelua.sandbox;

import io.github.harrythecake.cakelua.shadow.cobalt.Constants;
import io.github.harrythecake.cakelua.shadow.cobalt.LengthLimit;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaError;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaTable;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaValue;
import io.github.harrythecake.cakelua.shadow.cobalt.Varargs;
import io.github.harrythecake.cakelua.shadow.cobalt.function.RegisteredFunction;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.TextStyle;
import java.util.Locale;
import java.util.function.LongSupplier;

import static io.github.harrythecake.cakelua.shadow.cobalt.ValueFactory.valueOf;

/**
 * The only part of {@code os} scripts get (ADR 0016): {@code os.time}, {@code os.clock}, {@code os.date}. Written
 * here because Cobalt has no {@code os} library. {@code os.date} knows the C locale's {@code strftime} conversions
 * (English names); the time zone is the game's.
 * <p>
 * {@code os.clock()} is the seconds since the engine started (monotonic), not the process's CPU time.
 */
final class OsLibrary {
	private static final String[] DAYS = {"Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"};
	private static final String[] MONTHS = {"January", "February", "March", "April", "May", "June", "July", "August",
			"September", "October", "November", "December"};

	private OsLibrary() {
	}

	/**
	 * @param epochSeconds The wall clock ({@code os.time()}), in seconds since 1970.
	 * @param zone         The time zone for local dates.
	 * @param monotonic    For {@code os.clock()}.
	 * @param start        {@code monotonic}'s reading when the engine started.
	 */
	static LuaTable create(LongSupplier epochSeconds, ZoneId zone, Clock monotonic, long start) {
		LuaTable os = new LuaTable();
		RegisteredFunction.bind(os, new RegisteredFunction[]{
				RegisteredFunction.ofV("time", (state, args) -> time(args, epochSeconds, zone)),
				RegisteredFunction.of("clock", state -> valueOf((monotonic.nanoTime() - start) / 1e9)),
				RegisteredFunction.ofV("date", (state, args) -> date(args, epochSeconds, zone)),
		});
		return os;
	}

	private static Varargs time(Varargs args, LongSupplier epochSeconds, ZoneId zone) throws LuaError {
		LuaValue arg = args.arg(1);
		if (arg.isNil()) return valueOf(epochSeconds.getAsLong());
		LuaTable t = arg.checkTable();
		int year = field(t, "year", -1);
		int month = field(t, "month", -1);
		int day = field(t, "day", -1);
		int hour = field(t, "hour", 12);
		int min = field(t, "min", 0);
		int sec = field(t, "sec", 0);
		try {
			LocalDateTime dt = LocalDateTime.of(year, 1, 1, 0, 0, 0)
					.plusMonths(month - 1L).plusDays(day - 1L).plusHours(hour).plusMinutes(min).plusSeconds(sec);
			return valueOf(dt.atZone(zone).toEpochSecond());
		} catch (DateTimeException | ArithmeticException e) {
			return Constants.NIL;
		}
	}

	private static int field(LuaTable t, String key, int def) throws LuaError {
		LuaValue v = t.rawget(key);
		if (v.isNil()) {
			if (def < 0) throw new LuaError("field '" + key + "' missing in date table");
			return def;
		}
		if (!v.isNumber()) throw new LuaError("field '" + key + "' is not a number");
		double d = v.checkDouble();
		if (d < Integer.MIN_VALUE || d > Integer.MAX_VALUE) throw new LuaError("field '" + key + "' is out-of-bound");
		return (int) d;
	}

	private static Varargs date(Varargs args, LongSupplier epochSeconds, ZoneId zone) throws LuaError {
		String format = args.arg(1).isNil() ? "%c" : args.arg(1).checkLuaString().toString();
		long seconds = args.arg(2).isNil() ? epochSeconds.getAsLong() : args.arg(2).checkLong();

		ZoneId z = zone;
		if (format.startsWith("!")) {
			z = ZoneOffset.UTC;
			format = format.substring(1);
		}
		ZonedDateTime dt;
		try {
			dt = Instant.ofEpochSecond(seconds).atZone(z);
		} catch (DateTimeException e) {
			throw new LuaError("time out-of-bounds");
		}

		if (format.startsWith("*t")) {
			LuaTable t = new LuaTable();
			t.rawset("year", valueOf(dt.getYear()));
			t.rawset("month", valueOf(dt.getMonthValue()));
			t.rawset("day", valueOf(dt.getDayOfMonth()));
			t.rawset("hour", valueOf(dt.getHour()));
			t.rawset("min", valueOf(dt.getMinute()));
			t.rawset("sec", valueOf(dt.getSecond()));
			t.rawset("wday", valueOf(dt.getDayOfWeek().getValue() % 7 + 1));
			t.rawset("yday", valueOf(dt.getDayOfYear()));
			t.rawset("isdst", valueOf(dt.getZone().getRules().isDaylightSavings(dt.toInstant())));
			return t;
		}

		StringBuilder out = new StringBuilder();
		for (int i = 0; i < format.length(); i++) {
			char c = format.charAt(i);
			if (c != '%') {
				out.append(c);
			} else {
				if (i + 1 >= format.length()) throw new LuaError("bad argument #1 to 'date' (invalid conversion specifier '%')");
				char spec = format.charAt(++i);
				if (!convert(out, spec, dt)) {
					throw new LuaError("bad argument #1 to 'date' (invalid conversion specifier '%" + spec + "')");
				}
			}
			// CakeLua's string cap also holds here: a 1 MiB format of "%c" would otherwise grow 12 times.
			if (out.length() > LengthLimit.max()) LengthLimit.check(out.length());
		}
		return valueOf(out.toString());
	}

	private static boolean convert(StringBuilder out, char spec, ZonedDateTime dt) {
		switch (spec) {
			case 'a' -> out.append(DAYS[dt.getDayOfWeek().getValue() % 7], 0, 3);
			case 'A' -> out.append(DAYS[dt.getDayOfWeek().getValue() % 7]);
			case 'b', 'h' -> out.append(MONTHS[dt.getMonthValue() - 1], 0, 3);
			case 'B' -> out.append(MONTHS[dt.getMonthValue() - 1]);
			case 'c' -> {
				convert(out, 'a', dt);
				out.append(' ');
				convert(out, 'b', dt);
				out.append(' ');
				convert(out, 'e', dt);
				out.append(' ');
				convert(out, 'T', dt);
				out.append(' ');
				convert(out, 'Y', dt);
			}
			case 'd' -> two(out, dt.getDayOfMonth());
			case 'D' -> {
				convert(out, 'm', dt);
				out.append('/');
				convert(out, 'd', dt);
				out.append('/');
				convert(out, 'y', dt);
			}
			case 'e' -> {
				if (dt.getDayOfMonth() < 10) out.append(' ');
				out.append(dt.getDayOfMonth());
			}
			case 'F' -> {
				convert(out, 'Y', dt);
				out.append('-');
				convert(out, 'm', dt);
				out.append('-');
				convert(out, 'd', dt);
			}
			case 'H' -> two(out, dt.getHour());
			case 'I' -> two(out, dt.getHour() % 12 == 0 ? 12 : dt.getHour() % 12);
			case 'j' -> {
				int d = dt.getDayOfYear();
				if (d < 100) out.append('0');
				if (d < 10) out.append('0');
				out.append(d);
			}
			case 'm' -> two(out, dt.getMonthValue());
			case 'M' -> two(out, dt.getMinute());
			case 'n' -> out.append('\n');
			case 'p' -> out.append(dt.getHour() < 12 ? "AM" : "PM");
			case 'r' -> {
				convert(out, 'I', dt);
				out.append(':');
				convert(out, 'M', dt);
				out.append(':');
				convert(out, 'S', dt);
				out.append(' ');
				convert(out, 'p', dt);
			}
			case 'R' -> {
				convert(out, 'H', dt);
				out.append(':');
				convert(out, 'M', dt);
			}
			case 'S' -> two(out, dt.getSecond());
			case 't' -> out.append('\t');
			case 'T', 'X' -> {
				convert(out, 'H', dt);
				out.append(':');
				convert(out, 'M', dt);
				out.append(':');
				convert(out, 'S', dt);
			}
			case 'u' -> out.append(dt.getDayOfWeek().getValue());
			case 'U' -> two(out, (dt.getDayOfYear() + 6 - dt.getDayOfWeek().getValue() % 7) / 7);
			case 'w' -> out.append(dt.getDayOfWeek().getValue() % 7);
			case 'W' -> two(out, (dt.getDayOfYear() + 6 - (dt.getDayOfWeek().getValue() + 6) % 7) / 7);
			case 'x' -> convert(out, 'D', dt);
			case 'y' -> two(out, Math.floorMod(dt.getYear(), 100));
			case 'Y' -> out.append(dt.getYear());
			case 'z' -> {
				int offset = dt.getOffset().getTotalSeconds() / 60;
				out.append(offset < 0 ? '-' : '+');
				offset = Math.abs(offset);
				two(out, offset / 60);
				two(out, offset % 60);
			}
			case 'Z' -> out.append(dt.getZone().getDisplayName(TextStyle.SHORT, Locale.ROOT));
			case '%' -> out.append('%');
			default -> {
				return false;
			}
		}
		return true;
	}

	private static void two(StringBuilder out, int value) {
		if (value < 10) out.append('0');
		out.append(value);
	}
}
