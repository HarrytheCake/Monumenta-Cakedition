package io.github.harrythecake.cakecloud;

import io.github.harrythecake.cakecloud.local.CakePaths;
import io.github.harrythecake.cakecloud.local.CloudConfig;
import io.github.harrythecake.cakecloud.local.SyncState;
import io.github.harrythecake.cakecloud.protocol.Api;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Text a server sent (the account label, …) is shown plain: no § codes, no control characters, at most 64 characters. */
class UntrustedTextTest {
	@TempDir
	Path dir;

	@Test
	void cleanTextStripsCodesAndControlsAndCaps() {
		assertEquals("Red bold", Api.cleanText("§cRed §lbold", 64));
		assertEquals("ab", Api.cleanText("a\u0000\u0007\n\r\tb", 64));
		assertEquals("evil", Api.cleanText("\u202eevil\u2066\u200b", 64), "bidi overrides and zero-width characters");
		assertEquals("a b", Api.cleanText("a\u2028 b\u2029", 64), "line/paragraph separators");
		assertEquals("x", Api.cleanText("x\ud800", 64), "a lone surrogate");
		assertEquals("科技 😀", Api.cleanText("科技 😀", 64), "real text stays, surrogate pairs count as one");
		assertEquals("😀".repeat(3), Api.cleanText("😀".repeat(10), 3));
		assertEquals("a".repeat(64), Api.cleanText("a".repeat(1000), Api.MAX_SHOWN));
		assertEquals("", Api.cleanText(null, 64));
		assertEquals("", Api.cleanText("§", 64), "a § at the very end");
		assertEquals("trim", Api.cleanText("  trim \n", 64));
	}

	@Test
	void tokensAndAccountsAreChecked() {
		assertTrue(Api.validToken(Api.newToken()));
		assertTrue(Api.validAccount(Api.newId()));
		assertFalse(Api.validToken(null));
		assertFalse(Api.validToken("short"));
		assertFalse(Api.validToken("a".repeat(20) + "\r\nX: 1"));
		assertFalse(Api.validToken("a".repeat(257)));
		assertFalse(Api.validAccount("../x"));
		assertFalse(Api.validAccount(""));
	}

	CloudService service(Path cloud) {
		return new CloudService(new CakePaths(dir.resolve("cake"), cloud), Clock.systemUTC(), () -> {
			throw new IOException("no profiles in this test");
		});
	}

	@Test
	void statusShowsTheLabelClean() throws Exception {
		Path cloud = dir.resolve("cloud");
		CloudConfig c = new CloudConfig();
		c.token = Api.newToken();
		c.account = "acc1";
		c.label = "§4§kMy\u0000 PCs\n" + "z".repeat(300);  // as an older CakeCloud may have saved it
		c.paired = "2026-12-08T00:00:00Z";
		c.save(cloud);
		CloudService.Message m = service(cloud).status();
		assertEquals("cakecloud.status.paired", m.key());
		assertEquals(("My PCs" + "z".repeat(300)).substring(0, Api.MAX_SHOWN), m.args().get(0));
	}

	@Test
	void aLastResultWithAForeignKeyIsIgnored() throws Exception {
		Path cloud = dir.resolve("cloud");
		CloudConfig c = new CloudConfig();
		c.token = Api.newToken();
		c.account = "acc1";
		c.label = "A";
		c.save(cloud);
		SyncState s = SyncState.load(cloud, String.valueOf(Api.parseServer(c.server)), c.account);
		s.lastResult = "cakecloud.sync.done|3|§c1\n|2";
		s.save(cloud);
		CloudService.Message m = service(cloud).lastResult();
		assertEquals("cakecloud.sync.done", m.key());
		assertEquals(List.of("3", "1", "2"), m.args());

		s.lastResult = "chat.type.text|x";
		s.save(cloud);
		assertNull(service(cloud).lastResult(), "only CakeCloud's own lang keys");
	}
}
