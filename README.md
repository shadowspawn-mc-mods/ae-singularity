# MC Singularity

An Applied Energistics 2 addon for **NeoForge 1.21.1**. Teleporter pads linked by entangled singularity pairs. A pair works whenever both pads are on the same ME network, including across Quantum Network Bridges. Pads stay aligned when Create or Create Aeronautics moves them.

Work in progress. See [PLAN.md](PLAN.md).

## Layout

A pnpm workspace on [cpdevtools/git-flow](https://github.com/cpdevtools/git-flow/wiki). The mod is a Gradle project in [packages/mcsingularity](packages/mcsingularity).

## Building

```
pnpm install                       # git-flow tooling
cd packages/mcsingularity
./gradlew build                    # jar in build/libs
./gradlew runClient                # dev client with AE2
```

Requires JDK 21. Gradle downloads a toolchain if one is missing.

## Testing

```
./gradlew test runGameTestServer               # JUnit rules + in-game GameTests (also run in CI)
./gradlew runClient -PquickPlay="New World"    # dev client straight into the dev world
```

In the dev client, a set of test rigs is built into the overworld on load, in lanes from x 16, z 16 (signs say what each tests). `/mcsdev testbed tp` goes there; `/mcsdev testbed rebuild [name]` resets rigs. Dev environment only.

## Releasing

Releases follow the git-flow model:

- Versions live in `.publish/versions.yml` (`0.0.0-MAIN`). Change them with `pnpm gitflow version`.
- Every push refreshes a draft PR from `<branch>` into `release/<branch>`.
- Merging that PR builds the jar and publishes a GitHub Release with it attached.
- Branches whose name contains `/` (for example `feature/x`) only ever publish pre-releases.
