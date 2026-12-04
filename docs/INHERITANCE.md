# AE2 附属移植 — 代码继承清单

> 基线：GTNH 2.9.0 / MC 1.7.10 / Forge 10.13.4.1614 / `appliedenergistics2-rv3-beta-1095-GTNH`
> 目标：把 1.21.1（AE2 19.x / NeoForge）的 AE2 附属移植进来，**优先继承 AE2 本体，不重写轮子**

---

## 0. 结论先行

AE2 GTNH fork 的扩展面实测：

| 指标 | 数量 |
|---|---|
| 公开接口（含 `appeng.api.*`） | 321 |
| `appeng.api` 包内类 | 343 |
| 可继承抽象基类 | 67 |
| part 实现类（可直接 extends） | 82 |
| `final` 类（不可继承） | 357（多为枚举/内部数据类） |

1.21 附属 jar 实测「类继承链含 AE2 类型」的比例：

| 附属 | 类数 | 直接继承 | 含继承链 | 占比 |
|---|---:|---:|---:|---:|
| MEGA Cells | 86 | 32 | 33 | 38.4% |
| ExtendedAE | 443 | 130 | 178 | 40.2% |
| AppliedFlux | 75 | 14 | 14 | 18.7% |
| AE2WTLib | 85 | 12 | 14 | 16.5% |

余下 60–80% 是注册表、数据定义、资源、配置、配方壳 —— **不含 AE2 逻辑**，属于必须重写的胶水层，不算造轮子。

---

## 1. 可直接继承的 AE2 基类（按能力分类）

### 1.1 Part / 线缆部件

| 能力 | 继承目标 | 说明 |
|---|---|---|
| 任意自定义 part | `appeng.parts.AEBasePart` | 已封装 proxy、NBT、渲染缓存、内存卡、升级槽 |
| 终端类 part | `appeng.parts.reporting.AbstractPartTerminal` | 已带 `ITerminalHost`、view cell、pin、图标 |
| 面板 | `AbstractPartPanel` / `AbstractPartReporting` | 1x1 薄面板 |
| 监控器 | `AbstractPartMonitor` → `PartStorageMonitor` | 存储/转换/吞吐监控 |
| 导入总线 | `appeng.parts.automation.PartBaseImportBus` | 过滤、加速卡、红石模式全带 |
| 导出总线 | `appeng.parts.automation.PartBaseExportBus` | 合成请求 `ICraftingRequester` 已实现 |
| 过滤/升级态 part | `appeng.parts.automation.PartUpgradeable` | 升级槽 + 配置管理 |
| 共享总线逻辑 | `PartSharedItemBus` | 传输节流、堆叠上限 |
| 存储总线 | `appeng.parts.misc.PartStorageBus` / `IStorageBus` | 直接改 `getInventory()` 即可换后端 |
| 接口 | `appeng.parts.misc.PartInterface` | `DualityInterface` 复用 |
| 线缆 | `PartCable` / `PartCableSmart` / `PartDenseCable` | 颜色、连接、渲染全继承 |

### 1.2 Tile / 方块

| 能力 | 继承目标 |
|---|---|
| 网络机器 tile | `appeng.tile.AEBaseTile`（含 grid proxy、power、NBT、同步） |
| 带库存的机器 | `appeng.tile.AEBaseInvTile`（`ISidedInventory` 已实现） |
| 方块 + tile 注册壳 | `appeng.block.AEBaseTileBlock` |
| 物品方块 | `appeng.block.AEBaseItemBlock` / `AEBaseItemBlockChargeable` |
| 多方块 / 大型机器 | `AEBaseTile` + `IGridMultiBlock`（fork 已带） |

### 1.3 GUI / Container

| 能力 | 继承目标 |
|---|---|
| 容器 | `appeng.container.AEBaseContainer` |
| ME 终端容器 | `ContainerMEMonitorable`（搜索/排序/view cell/同步全带） |
| 终端 GUI | `GuiMEMonitorable` |
| 子界面 | `GuiSub` + `ContainerSubGui` + `IGuiSub` |
| GUI 基类 | `AEBaseGui`（NEI 拖拽、tooltip、按钮） |
| GUI 打开通道 | `GuiBridge` + `GuiHostType` |
| 自定义按钮 | `ICustomButtonProvider` / `ICustomButtonSource`（fork 扩展点） |

### 1.4 存储 / Cell

| 能力 | 继承目标 |
|---|---|
| 自定义 cell 库存 | `appeng.me.storage.CellInventory<StackType>`（abstract，泛型） |
| 物品 cell 特化 | `appeng.me.storage.ItemCellInventory` |
| 流体 cell | `FluidCellInventory` |
| cell handler | `CellInventoryHandler` + `ICellHandler` |
| cell 内容监听 | `ItemWatcher` / `ICellCacheRegistry` |
| 外部存储（非 AE 容器） | `IExternalStorageHandler` + `ExternalStorageRegistry` |
| ME 库存包装 | `MEInventoryHandler` / `MEInventoryWrapper` / `MEMonitorIInventory` |
| 存储元件物品 | `IStorageCell` / `IStorageComponent` / `ICellWorkbenchItem` |

### 1.5 网络 / 同步 / 权限

| 能力 | 继承目标 |
|---|---|
| 自定义网络包 | `appeng.core.sync.AppEngPacket`（+ `AppEngPacketHandlerBase`） |
| 频道/节点 | `AENetworkProxy`（`AEBasePart`/`AEBaseTile` 已持有） |
| 安全权限 | `ISecurityRegistry`、`IActionHost`、`PlayerSecurityWrapper` |
| 无线终端注册 | `IWirelessTermRegistry` + `WirelessTerminalGuiObject` |
| 定位器（跨维度终端） | `ILocatableRegistry` |
| 升级卡 | `IUpgradeModule` + `Upgrades` + `IUpgradeableHost` |

### 1.6 配方 / 注册入口

| 能力 | 入口 |
|---|---|
| cell 注册 | `AEApi.instance().registries().cell().addCellHandler(...)` |
| 外部存储注册 | `registries().externalStorage().addExternalStorageInterface(...)` |
| 压印/研磨/切石 | `InscriberRegistry` / `GrinderRecipeManager` |
| P2P 隧道 | `IP2PTunnelRegistry` |
| 接口终端支持 | `IInterfaceTerminalSupport` |
| 物品显示名 | `IItemDisplayRegistry` |

---

## 2. 必须自己写（AE2 里没有对应物）

| 项 | 原因 | 量级 |
|---|---|---|
| 物品/方块/part 注册 | 1.7.10 是 `GameRegistry.register*`，无 Registry 事件 | 每个内容 5–15 行 |
| 贴图 / 图标 | 1.7.10 用 `IIcon` + 图集，1.21 是 JSON 模型 + atlas | 每方块 1 图 |
| 语言文件 | 1.21 `lang/en_us.json` → 1.7.10 `lang/en_US.lang`（key=value） | 机械转换 |
| 配方 | 1.21 datapack JSON → `IRecipe` / NEI handler / GT 配方表 | 中 |
| 数据组件 | 1.21 `DataComponents` → NBT | 中 |
| 配置 | NeoForge `ModConfigSpec` → Forge `Configuration` | 小 |
| 事件 | NeoForge EventBus → FML + AE2 事件 | 小 |
| 网络序列化 | `StreamCodec` → `ByteBuf` 手写 | 中 |

**原则**：这些是平台胶水，不是 AE2 逻辑。AE2 已有的一律不复制。

---

## 3. mixin / AT 的使用边界

允许（且仅允许）以下场景：

1. 只读 AE2 私有状态用于显示/统计（`@Accessor`），如 `CraftingCalculation.tree`。
2. AE2 方法为 `final` 且无扩展点，必须改变行为。
3. 给 AE2 内部集合补注册钩子（无公开 API 时）。

禁止：

- 复制 AE2 的算法/流程再改（等于造轮子）。
- 大面积 `@Overwrite`（升级 fork 即断裂）。

记录方式：每个 mixin 必须在类注释写明「为什么继承/API 做不到」。

---

## 4. 1.21 → 1.7.10 API 映射（移植时逐个替换）

| 1.21.1 / AE2 19.x | GTNH 1.7.10 / AE2 rv3-GTNH |
|---|---|
| `AEKey` / `AEItemKey` / `GenericStack` | `IAEStack<StackType>` / `IAEItemStack` / `IAEFluidStack` |
| `MEStorage` / `IStorageMount` | `IMEInventory` / `IMEInventoryHandler` |
| `BasicCellInventory` / `ICellInventory` | `CellInventory<StackType>` / `ICellInventory` |
| `MenuType` + `AbstractContainerMenu` | `Container` + `GuiBridge` + `IGuiHandler` |
| `BlockEntity` | `TileEntity`（`AEBaseTile`） |
| `PayloadRegistrar` / `StreamCodec` | `AppEngPacket` + `ByteBuf` |
| `DataComponents` | `NBTTagCompound` |
| `RecipeSerializer` / datapack | `IRecipe` + NEI + GT recipe map |
| `ItemStack` 组件查询 | `ItemStack.stackTagCompound` |
| `Direction` / `BlockPos` | `ForgeDirection` / `int x,y,z` |
| NeoForge `@SubscribeEvent` | `@Mod.EventHandler` + `FMLServerHandler` |

注：GTNH fork 已把 `IAEStack` 泛型化、增加 `ICustomButtonProvider` / `IPinsHandler` / `ITerminalPins` 等扩展点，**比 upstream rv3 更接近 1.21 结构**，迁移摩擦小于预期。

---

## 5. 附属落位清单（ATM10 8.3 实测 20+ 个）

难度：**A** = 纯继承 API 可完成；**B** = 需少量 mixin/AT；**C** = 需重写渲染/世界交互；**X** = 前置在 GTNH 不存在

| 附属 | 功能 | 主要继承点 | 难度 |
|---|---|---|---|
| MEGA Cells | 大容量 cell / 大接口 / 大装配室 | `CellInventory`、`PartInterface`、`AEBaseTile` | A/B |
| ExtendedAE | 扩展样板供应器、电路切割、封包机 | `PartBaseExportBus`、`PartInterface`、`AEBaseTile` | A/B |
| ExtendedAE Plus | ExtendedAE 增强 | 同上 | A |
| AE2WTLib | 无线合成/样板/接口终端 | `AbstractPartTerminal`、`WirelessTerminalGuiObject` | B |
| AppliedFlux | FE/RF 能量 cell | `CellInventory`、`ICellHandler` | A |
| AE2 Things | DISK / 无限 cell | 已有 GTNH 版 `AE2Things` | 复用 |
| OMNI Cells | 万能 cell | `CellInventory` | A |
| Modular Cells | 模块化 cell | `CellInventory` + `ICellWorkbenchItem` | B |
| AE2CS 水晶科技 | 机器/工具集 | `AEBaseTile`、`AEBasePart` | B/C |
| AE2LT 闪电科技 | 机器集 | `AEBaseTile` | B/C |
| Merequester | 请求器 | `PartInterface`、`ILevelEmitter` | A/B |
| Import/Export Card | 升级卡 | `IUpgradeModule` | A |
| AE2 Pattern Disk | 样板盘 | `IStorageCell` | A |
| ae2-batchcraft | 批量合成 | `ContainerCraftConfirm` 继承 | B |
| AE2 Network Analyzer | 网络分析仪 | `AEBaseItem` + grid 遍历 | A |
| AE2 JEI Integration | 配方查看 | NEI handler | A |
| ae2helpers | 辅助库 | 视具体 API | A |
| Applied Enhancements | 增强合集 | 混合 | B |
| aewireless / 跨维度无线 | 无线收发 | `IWirelessTermRegistry`、`ILocatableRegistry` | B |
| Wireless Chargers | 无线充能 | `AEBaseTile` | A |
| Crafting on a Stick | 便携合成 | `ContainerMEMonitorable` | A |
| Applied Mekanistics | 化学品存储 | 需 Mekanism | X |
| Applied Pneumatics | 气动 | 需 Create | X |
| Applied AS | Ars Nouveau | 需 Ars | X |
| Integrated Terminals | 终端整合 | 需 Integrated Dynamics | X |

---

## 6. 建议的施工顺序

1. `0.1.x` 骨架 + 继承验证（已完成：可编译 jar）。
2. 选 1 个 **A 类**附属打通全链路（注册 → 继承 → GUI → 配方 → NEI）。
3. 再上 **B 类**，建立 mixin 规范与测试方法。
4. 最后做 **C 类**（渲染/世界交互重）。

---

## 7. 硬性规则（写进代码审查）

1. 能用 `extends appeng.*` / `implements appeng.api.*` 解决的，禁止自己写逻辑。
2. 新增类前先搜 AE2 jar：`unzip -l` 或 `javap` 确认没有现成实现。
3. 每个 mixin 必须注释说明继承为何不可行。
4. 不复制 AE2 源码；只继承、调用、组合。
