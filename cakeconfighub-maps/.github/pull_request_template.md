<!-- Everything here is CC0-1.0: by sending this PR you agree your contribution is CC0-1.0 too. -->
<!-- A maintainer reviews every PR by hand; a green CI run is not enough. See CONTRIBUTING.md. -->

**Mod and versions tested:** <!-- e.g. Entity Culling 1.11.3 on Fabric 1.20.4 -->

**What the map shares, what is device-only, what is left out and why:**

## Checklist

- [ ] One mod per PR (a mod's maps for several versions together is fine).
- [ ] Every new or changed map has a real sample for each version range / file layout it covers, with `_sample.json5`.
- [ ] `file` is under `config/`; no `type: "string"`; no denied keys (or an `allowedKeys` entry with a reason).
- [ ] Video/performance/hardware options are device-only; debug, versions and instance state aren't mapped.
- [ ] `hub: false` (say here if you think the mod belongs on the hub page).
- [ ] Ids meet the same mod's other maps (`shareId` / `rename`), or new single ids are in `singleIds` with a reason.
- [ ] `python tools/schema_check.py` and the validator (`tools/validator/README.md`) pass with no `ERROR`.
- [ ] Nothing personal in the diff (paths, user or player names, UUIDs, server addresses, e-mails, URLs, pack names).
