package io.github.harrythecake.cakesound;

import java.io.IOException;
import java.io.InputStream;

/**
 * The length of an Ogg Vorbis file: the sample rate from the identification header (first page) and the granule
 * position (samples played) of the last page. Reads the pages' headers and skips their bodies; no decoding.
 */
public final class OggLength {
	private OggLength() {
	}

	/** Milliseconds, or -1 when the stream isn't Ogg Vorbis or has no end position. */
	public static long millis(InputStream in) throws IOException {
		byte[] header = new byte[27];
		long rate = -1;
		long last = -1;
		long serial = 0;
		boolean first = true;
		while (readFully(in, header)) {
			if (header[0] != 'O' || header[1] != 'g' || header[2] != 'g' || header[3] != 'S') {
				return -1;
			}
			long granule = le(header, 6, 8);
			long pageSerial = le(header, 14, 4);
			int segments = header[26] & 0xFF;
			byte[] table = new byte[segments];
			if (!readFully(in, table)) {
				break;
			}
			int body = 0;
			for (byte b : table) {
				body += b & 0xFF;
			}
			if (first) {
				byte[] packet = new byte[body];
				if (!readFully(in, packet)) {
					break;
				}
				if (body < 16 || packet[0] != 1 || packet[1] != 'v' || packet[2] != 'o' || packet[3] != 'r') {
					return -1;
				}
				rate = le(packet, 12, 4);
				serial = pageSerial;
				first = false;
			} else if (!skip(in, body)) {
				break;
			}
			if (granule != -1 && pageSerial == serial) {
				last = granule;
			}
		}
		return rate <= 0 || last < 0 ? -1 : last * 1000 / rate;
	}

	/** "1:05", "12:00", "1:02:03". */
	public static String format(long millis) {
		long s = Math.max(0, millis) / 1000;
		if (s >= 3600) {
			return "%d:%02d:%02d".formatted(s / 3600, s / 60 % 60, s % 60);
		}
		return "%d:%02d".formatted(s / 60, s % 60);
	}

	private static long le(byte[] b, int at, int n) {
		long v = 0;
		for (int i = n - 1; i >= 0; i--) {
			v = (v << 8) | (b[at + i] & 0xFF);
		}
		return v;
	}

	/** False at the end of the stream before the buffer was filled. */
	private static boolean readFully(InputStream in, byte[] buf) throws IOException {
		int at = 0;
		while (at < buf.length) {
			int n = in.read(buf, at, buf.length - at);
			if (n < 0) {
				return false;
			}
			at += n;
		}
		return true;
	}

	private static boolean skip(InputStream in, long n) throws IOException {
		while (n > 0) {
			long k = in.skip(n);
			if (k <= 0) {
				if (in.read() < 0) {
					return false;
				}
				k = 1;
			}
			n -= k;
		}
		return true;
	}
}
