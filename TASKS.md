# TASKS.md

The active task list for this repo lives in the consolidated workspace
doc at [`../claude-workdir/TASKS.md`](../claude-workdir/TASKS.md), which
covers Trove alongside Allay and the consumer mods so cross-repo
sequencing stays coherent in one place.

## Trove status snapshot (2026-05-12)

- **Phases 0–4 complete** (`[x]`) on the Fabric + NeoForge axis as of
  2026-05-07. v5.0.0 is candidate-ready pending the new T2–T4 tasks
  driven by Allay's library-DSL redesign:
  - **T1** Trove modules use `api(project(...))` for inter-module deps —
    already shipped as part of Phase 3 cross-cutting wiring.
  - **T2** POM hygiene smoke test in Trove root build — DONE 2026-05-12
    (`e5a2dad`); `checkPomHygiene` task locks Allay A6's compileOnly +
    test-scope contract for Trove. 12 subprojects checked, zero leaks.
  - **T3** `me.roundaround:trove-bom` POM-only publication — DONE
    2026-05-12 (`76e05d2`); root build now applies `java-platform` +
    `maven-publish` and publishes the BOM at
    `me.roundaround:trove-bom:{mod_version}+{minecraft_version}` with
    all 12 `(loader, module)` artifacts pinned via
    `<dependencyManagement>`.
  - **T4** `publishAll` aggregator includes the BOM — DONE 2026-05-12
    (`7e31ba8`); 12 → 13 artifacts; pre-existing publish-task-name
    typo fixed in passing.
- Six modules (`observables`, `core`, `network`, `gui`, `config`,
  `config-gui`) ported with zero `net.fabricmc.*` / `net.neoforged.*`
  imports under `me.roundaround.trove.*` (SPEC §2.1 lint:
  **414/414** classes clean).
- End-to-end consumer validation done on both Fabric
  (`../allay/examples/trove-bundle-test/`) and NeoForge
  (`../examplemod/neoforge/`). Coexistence (SPEC §6.5) verified
  statically; runtime smoke is OpenGL-gated and lives in
  `scripts/maintainer-smoke.md`.

## Out of scope for v5.0.0

Per SPEC §9: Quilt or other third-loader support, cross-loader
integration testing in CI, RoundaLib → Trove migration guide for
consumers, ABI-stability commitment across v5.x patch releases.
