# NexoNoteblock

[简体中文](README.zh-CN.md)

NexoNoteblock lets vanilla note blocks run redstone music, observer pulses, QC/BUD pistons and self-triggering TNT duplicators alongside Nexo blocks on Paper or Folia. It stores pitch and power separately so tuning a vanilla instrument does not switch its model or drops to a Nexo item. It also supports sounds from mob and player heads.

## Isolate vanilla blocks

Nexo `NOTEBLOCK` items reuse vanilla combinations of `instrument`, `note` and `powered` without a separate tag. With vanilla updates, changing the base block, tuning or powering can select a registered `custom_variation`. Set this in Paper’s `config/paper-global.yml`.

```yaml
block-updates:
  disable-noteblock-updates: true
```

Vanilla blocks then stay at `instrument=harp,note=0,powered=false` (variation zero). If updates remain enabled, the plugin warns and uses limited protection. It filters Nexo physics and piston interception near circuits and duplicators and blocks tuning into registered variations.

## Configure and inspect

Edit `plugins/NexoNoteblock/config.yml`. Operators get `nexonoteblock.admin` by default. Run `/nexonoteblock status` or `/nnb status` for the mode, Paper configuration, native bridge and legacy location count. Use `/nexonoteblock reload` or `/nnb reload` to reread the file and reconnect Nexo hooks.

| Key | Default | Purpose |
| --- | --- | --- |
| `enabled` | `true` | Enable compatibility. |
| `sound-volume` | `3` | Use the vanilla records volume and 48-block range. |
| `legacy-locations` | `[]` | Restore known locations such as `{world: world, x: 0, y: 64, z: 0}` on chunk load. |
| `fallback.automatic-redstone` | `true` | Detect circuits when `disable-noteblock-updates: false`. |

## How isolation works

Nexo `CustomBlockData` stores `nexo:note` (0 to 24), `nexo:powered` and `nexo:instrument` by position in chunk persistent data. Default values clear their keys. Pistons move the data and breaking a block removes it. Interaction, physics and chunk loads migrate legacy pitch and power and reset appearance. `NexoMechanicsRegisteredEvent` reconnects hooks after `/nexo reload`.

Cached `MethodHandle` calls to `BlockState#updateNeighbourShapes` and `LevelAccessor#updateNeighborsAt` trigger observers and pistons. Per-position guards prevent reentry without barrier blocks or extra update packets. The plugin tracks both power edges and instrument changes above and below, including alternating TNT and observers. All 27 instruments use `SoundCategory.RECORDS`, including copper horns, head sounds, namespaced player head sounds and custom Nexo bases.

Only in isolation mode, a main-hand axe whose `minecraft:mineable/axe` rule misses note blocks and falls back to speed 1 gets a temporary `BLOCK_BREAK_SPEED` adjustment. It uses the rule speed and `MINING_EFFICIENCY`. Matching rules and custom default speeds skip the adjustment. Global tags, tools and Nexo hardness stay intact. Finishing, canceling, switching hands or targets, quitting and reloading remove it.

## Build

Use a JDK and the Gradle wrapper. Put the Nexo JAR in `libs/` or use the local Paper directory for compile dependencies. Run `bash scripts/build.sh` for tests and packaging. Select another target with `PAPER_API_VERSION` from [the script](scripts/build.sh). Find the plugin in `dist/`.
