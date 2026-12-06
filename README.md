# MC Singularity

An Applied Energistics 2 addon for **NeoForge 1.21.1**. Teleporter pads linked by entangled singularity pairs. A pair works whenever both pads are on the same ME network, including across Quantum Network Bridges. Pads stay aligned when Create or Create Aeronautics moves them.

Work in progress. See [PLAN.md](PLAN.md).

## Building

```
./gradlew build        # jar in build/libs
./gradlew runClient    # dev client with AE2
```

Requires JDK 21. Gradle downloads a toolchain if one is missing.
