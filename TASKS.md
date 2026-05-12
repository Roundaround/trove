# TASKS.md

The active task list for this repo lives in the consolidated workspace
doc at [`../claude-workdir/TASKS.md`](../claude-workdir/TASKS.md), which
covers Trove alongside Allay and the consumer mods so cross-repo
sequencing stays coherent in one place.

## Trove status snapshot (2026-05-12)

- **Scope (SPEC §1.1):** Fabric, NeoForge, and Forge are all first-class
  v1 loader targets. v5.0.0 ships when all three axes are complete.
- **Phases 0–4 complete** (`[x]`) on the Fabric + NeoForge axis as of
  2026-05-07. The Forge axis port is the next implementation batch — see
  the workspace [`TASKS.md`](../claude-workdir/TASKS.md) "P5 – Trove
  Forge axis" section.
- T1–T4 (Allay library-DSL redesign follow-on) all landed:
  - **T1** Trove modules use `api(project(...))` for inter-module deps —
    shipped as part of Phase 3 cross-cutting wiring.
  - **T2** POM hygiene smoke test in Trove root build — DONE 2026-05-12
    (`e5a2dad`); `checkPomHygiene` task locks Allay A6's compileOnly +
    test-scope contract for Trove. 12 subprojects checked today (grows
    to 18 when the Forge axis lands), zero leaks.
  - **T3** `me.roundaround:trove-bom` POM-only publication — DONE
    2026-05-12 (`76e05d2`); root build applies `java-platform` +
    `maven-publish` and publishes the BOM at
    `me.roundaround:trove-bom:{mod_version}+{minecraft_version}`. BOM
    currently lists the 12 implemented `(loader, module)` artifacts and
    will grow to 18 when the Forge axis ships.
  - **T4** `publishAll` aggregator includes the BOM — DONE 2026-05-12
    (`7e31ba8`); 12 → 13 publications today, 18 → 19 once Forge lands;
    pre-existing publish-task-name typo fixed in passing.
- Six modules (`observables`, `core`, `network`, `gui`, `config`,
  `config-gui`) ported on Fabric + NeoForge with zero `net.fabricmc.*`
  / `net.neoforged.*` / `net.minecraftforge.*` imports under
  `me.roundaround.trove.*` (SPEC §2.1 lint: **414/414** classes clean).
- End-to-end consumer validation done on Fabric
  (`../allay/examples/trove-bundle-test/`) and NeoForge
  (`../examplemod/neoforge/`). Forge consumer validation is queued for
  after the Trove Forge axis ports + `examplemod/forge` bring-up.
  Coexistence (SPEC §6.5) verified statically; runtime smoke is
  OpenGL-gated and lives in `scripts/maintainer-smoke.md`.

## Out of scope for v5.0.0

Per SPEC §9: Quilt or other beyond-v1 loaders, cross-loader integration
testing in CI, RoundaLib → Trove migration guide for consumers,
ABI-stability commitment across v5.x patch releases. (Forge is NOT in
this list — it's a v1 target alongside Fabric and NeoForge; only loaders
beyond the v1 set of `fabric` / `neoforge` / `forge` are deferred.)
