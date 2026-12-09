package io.github.harrythecake.cakeconfighub.cloud;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** gzip for profile bodies and gzip'd answers, always with a cap on the unpacked size (a gzip bomb costs nothing). */
public final class Gzip {
	private Gzip() {
	}

	public static byte[] pack(byte[] plain) {
		ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(64, plain.length / 3));
		try (GZIPOutputStream z = new GZIPOutputStream(out)) {
			z.write(plain);
		} catch (IOException e) {
			throw new IllegalStateException(e);  // a memory stream doesn't fail
		}
		return out.toByteArray();
	}

	/** Unpacks at most {@code max} bytes. */
	public static byte[] unpack(byte[] packed, int max) throws TooLarge, IOException {
		try (InputStream z = new GZIPInputStream(new ByteArrayInputStream(packed))) {
			ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(max, Math.max(256, packed.length * 4)));
			byte[] buf = new byte[8192];
			for (int n; (n = z.read(buf)) > 0; ) {
				if (out.size() + n > max) {
					throw new TooLarge();
				}
				out.write(buf, 0, n);
			}
			return out.toByteArray();
		}
	}

	/** Packed bytes unpack to more than allowed. */
	public static final class TooLarge extends IOException {
		public TooLarge() {
			super("unpacks to more than allowed");
		}
	}
}
