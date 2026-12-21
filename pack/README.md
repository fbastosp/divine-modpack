# pack/

The modpack itself - the only source of truth for what ships (CLAUDE.md rule 1).
A packwiz pack (D-003): `pack.toml`, `index.toml`, `mods/*.pw.toml` (one small file per mod: its exact file, hash and source; no jar is kept here), `config/`, `kubejs/`, `defaultconfigs/`.

- Every operation goes through `tools\pw.ps1` (add, remove, update, refresh, export). A mod enters only with a row in `docs/modlist.md` and the owner's approval, by its exact reviewed version (`tools\pw.ps1 modrinth add --project-id <id> --version-id <id> -y`).
- `index.toml` holds the hash of every file in here: after changing or adding a file by hand (a settings file), run `tools\pw.ps1 refresh`.
- The first mods entered on 2026-12-21 (the search work, D-083): Async Locator with its settings (`defaultconfigs/asynclocator-server.toml`), Structure Layout Optimizer with Resourceful Config, ModernFix with FerriteCore. Our own mods are not in here yet: test servers, test clients and the dev client get their jars on top of the pack.
