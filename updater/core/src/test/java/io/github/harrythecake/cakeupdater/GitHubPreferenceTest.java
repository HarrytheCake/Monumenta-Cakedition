package io.github.harrythecake.cakeupdater;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** packwiz.github: GitHub first (default), last, or never, for the pack.toml addresses and the .mrpack's linked files. */
class GitHubPreferenceTest {
	private static final String GH = Config.Packwiz.CAKEDITION_PACK_URL;
	private static final String GL = Config.Packwiz.CAKEDITION_GITLAB_URL;

	@Test
	void packAddresses() {
		Config.Packwiz p = new Config.Packwiz();
		assertEquals("first", p.githubMode());  // old config files have no "github" key: as before
		assertEquals(List.of(GH, GL), p.packUrls());
		p.github = "last";
		assertEquals(List.of(GL, GH), p.packUrls());
		p.github = "never";
		assertEquals(List.of(GL), p.packUrls());
		assertTrue(p.cakedition());  // still Cakedition's pack: Modrinth first stays on
		assertEquals("Yx4XUCFJ", p.modrinth());
		p.github = "sometimes";
		assertEquals("first", p.githubMode());
		assertEquals(List.of(GH, GL), p.packUrls());
	}

	@Test
	void githubHosts() {
		assertTrue(MrpackPack.isGitHub("https://raw.githubusercontent.com/a/b/c/d"));
		assertTrue(MrpackPack.isGitHub("https://github.com/HarrytheCake/CakeUI/releases/download/v0.4.0/x.jar"));
		assertTrue(MrpackPack.isGitHub("https://objects.githubusercontent.com/x"));
		assertFalse(MrpackPack.isGitHub(GL));
		assertFalse(MrpackPack.isGitHub("https://cdn.modrinth.com/data/x.mrpack"));
		assertFalse(MrpackPack.isGitHub("https://notgithub.com.example.org/x"));
		assertFalse(MrpackPack.isGitHub("not a url"));
	}

	@Test
	void linkedFilesHaveTheirGitLabCopy() {
		String gh = "https://raw.githubusercontent.com/HarrytheCake/Monumenta-Cakedition/0123abc/pack/resourcepacks/Paperbox 1.1.0.zip";
		String gl = "https://gitlab.com/HarrytheCake/Monumenta-Cakedition/-/raw/0123abc/pack/resourcepacks/Paperbox 1.1.0.zip";
		assertEquals(gl, MrpackPack.gitlabCopy(gh));
		assertEquals(List.of(gh, gl), MrpackPack.linkedUrls(gh, "first"));
		assertEquals(List.of(gl, gh), MrpackPack.linkedUrls(gh, "last"));
		assertEquals(List.of(gl), MrpackPack.linkedUrls(gh, "never"));
		// a link elsewhere is used as it is; one on github.com that isn't a raw link has no copy and "never" drops it
		assertNull(MrpackPack.gitlabCopy("https://example.org/a.zip"));
		assertEquals(List.of("https://example.org/a.zip"), MrpackPack.linkedUrls("https://example.org/a.zip", "never"));
		assertEquals(List.of(), MrpackPack.linkedUrls("https://github.com/o/r/raw/main/a.zip", "never"));
	}
}
