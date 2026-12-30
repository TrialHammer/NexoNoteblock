# NexoNoteblock

`NexoNoteblock` 是面向 Paper / Folia 与 Nexo 自定义方块的独立音符盒兼容与修复插件。插件在**完全不改变普通音符盒方块状态、不刷新任何 Nexo 自定义方块模型**的前提下，完整恢复红石音乐、侦测器脉冲、QC/BUD 活塞、顶部生物/玩家头颅音效以及活塞-侦测器自激型 TNT 复制机等全部原版音符盒特性。

## 工作原理

Nexo 的 `NOTEBLOCK` 自定义方块直接复用原版音符盒的 `(instrument, note, powered)` 方块状态组合，不含额外区分标签。若开启 Paper 原版音符盒状态更新（`disable-noteblock-updates: false`），普通音符盒在底座方块变化、右键调音或红石充能时会切入 Nexo 已注册的 `custom_variation` 状态，导致客户端闪烁/变成 Nexo 方块且挖掘时掉落 Nexo 物品。

推荐在 Paper 的 `config/paper-global.yml` 中启用：

```yaml
block-updates:
  disable-noteblock-updates: true
```

在此状态隔离模式下：

1. **零 Nexo 状态重叠**：所有普通音符盒的底层 `BlockState` 永久固定为 `instrument=harp,note=0,powered=false`（变体 `0`），客户端与服务端均不会进入任何 Nexo 自定义方块状态。
2. **区块 PDC 状态持久化**：复用 Nexo 的 `CustomBlockData` 按方块坐标存储 `nexo:note`（`0..24`）、`nexo:powered` 与 `nexo:instrument`（默认值自动清理键位）；活塞推动或方块破坏时自动迁移或清理。
3. **免 `BARRIER` 原生邻居更新**：通过缓存的 `MethodHandle` 直接调用 Paper NMS 的 `BlockState#updateNeighbourShapes` 与 `LevelAccessor#updateNeighborsAt`（含坐标级重入保护），在不改动方块状态、不发送多余方块更新包的前提下，精确触发相邻侦测器（`ObserverBlock`）与 QC/BUD 活塞。
4. **完整支持自激型 TNT 复制机与红石音乐**：同时追踪红石充能升降沿与上下方有效乐器变化（如活塞往复推拉下方 `TNT <-> OBSERVER`），以原版 `SoundCategory.RECORDS` 与 `3.0` 音量（48 格传播半径）播放全部 27 种乐器（含 26.3 铜号角、顶部生物头颅、自定义命名空间音效玩家头颅及 Nexo 自定义底座乐器）。
5. **历史状态自动迁移与热重载联动**：对曾开启原版更新遗留的非默认原版音符盒（或 `legacy-locations` 指定坐标），在交互、物理更新或区块加载时自动将音高与充能迁入 PDC 并归零外观状态；监听 `NexoMechanicsRegisteredEvent`，执行 `/nexo reload` 后自动重挂载。
6. **普通音符盒的斧头挖掘速度**：仅在隔离模式下，当主手斧头的 `minecraft:mineable/axe` 规则因缺少音符盒而回退到默认速度 1 时，按该规则的速度和玩家的 `MINING_EFFICIENCY` 临时补偿 `BLOCK_BREAK_SPEED`。不修改全服标签、工具或 Nexo 自定义方块的硬度。工具已有匹配音符盒的速度规则或自定义默认速度时跳过补偿。挖掘结束、中止、换手、切换目标、退出或重载时移除本插件的修正。

若服务端未开启 `disable-noteblock-updates: true`，插件会自动进入降级防护模式并输出告警，过滤红石电路与复制机周边的 Nexo 物理/活塞拦截，同时阻止玩家右键调音落入已注册的 Nexo 变体。

## 配置说明

配置文件位于 `plugins/NexoNoteblock/config.yml`：

| 配置项 | 默认值 | 说明 |
| --- | --- | --- |
| `enabled` | `true` | 是否启用音符盒兼容层 |
| `sound-volume` | `3.0` | `RECORDS` 声道播放音量（原版默认 `3.0`，即 48 格可听距离） |
| `legacy-locations` | `[]` | 可选历史红石机器音符盒坐标列表（`{world: world, x: 0, y: 64, z: 0}`），区块加载时自动将历史异常状态还原为 `harp/0/false` |
| `fallback.automatic-redstone` | `true` | 仅在 `disable-noteblock-updates: false` 降级模式下生效的红石电路自动识别开关 |

## 命令与权限

| 命令 | 权限 | 说明 |
| --- | --- | --- |
| `/nexonoteblock status`（别名 `/nnb status`） | `nexonoteblock.admin`（默认 OP） | 查看当前运行模式、Paper 配置状态、NMS 桥接状态与历史坐标数 |
| `/nexonoteblock reload`（别名 `/nnb reload`） | `nexonoteblock.admin`（默认 OP） | 重载 `config.yml` 并重新绑定 Nexo 音符盒钩子 |

## 构建与测试

使用 JDK 25 和仓库内的 Gradle 9.5 包装器（编译目标 Java 21），在 `libs/` 放入 Nexo 1.30 JAR（或由本地 Paper 服务端目录解析编译依赖）：

```bash
PAPER_API_VERSION=26.3 bash scripts/build.sh
PAPER_API_VERSION=26.4.1 bash scripts/build.sh
PAPER_API_VERSION=1.21.11 bash scripts/build.sh
```

构建产物输出至 `dist/NexoNoteblock-1.0.0-<version>.jar`。
