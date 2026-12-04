# WCWT 移植（AE2-WCWT 1.21 → GTNH 1.7.10）

源：`https://github.com/lhy512103/AE2-WCWT` v1.3.12（MIT，188 个 Java 类）
目标：GTNH 2.9.0 / MC 1.7.10 / AE2 `rv3-beta-1095-GTNH` / AE2FC `1.5.116-gtnh`

## 1. 基底选择（继承优先）

| 层 | 1.21 原实现 | 1.7.10 继承目标 |
|---|---|---|
| 物品 | `WirelessComprehensiveWorkTerminalItem extends ItemWT`（AE2WTLib） | `com.glodblock.github.common.item.ItemBaseWirelessTerminal`（AE2FC，再上溯 AE2 `ToolWirelessTerminal`） |
| 无线宿主 | `WirelessComprehensiveWorkTerminalMenuHost` | `com.glodblock.github.inventory.item.BaseWirelessInventory`（AE2FC，`MEMonitorHandler` 子类） |
| 容器 | `WirelessComprehensiveWorkTerminalMenu extends CraftingTermMenu` | `ContainerCraftingTerm`（阶段 1）→ `ContainerPatternTermEx`（阶段 2） |
| 界面 | `WirelessComprehensiveWorkTerminalScreen extends CraftingTermScreen` | `GuiCraftingTerm`（阶段 1）→ `GuiPatternTermEx`（阶段 2） |
| 网络 | `PayloadRegistrar` + `StreamCodec` | `AppEngPacket`（AE2 自带） |
| GUI 通道 | `MenuType` 注册 | `IGuiHandler` + `GuiType` 枚举（与 AE2FC 同构） |

**关键点**：AE2FC 本身没有"综合终端"界面，它的无线终端 = AE2FC 无线外壳 + AE2 终端界面。
所以"基底用 AE2FC 的终端"落地为：**AE2FC 物品/库存层 + AE2 容器/界面层**，与 `ItemWirelessUltraTerminal` 完全同构。

## 2. 已完成（阶段 1）

| 内容 | 文件 |
|---|---|
| 终端物品（注册、无线 handler、右键打开） | `item/ItemWcwt.java` |
| 无线宿主（grid、电力、view cell、pins） | `inventory/WcwtInventory.java` |
| GUI 通道（`IGuiHandler` + `GuiType` + `ItemGuiFactory`） | `inventory/gui/*`、`inventory/InventoryHandler.java` |
| 容器（ME 列表 + 3x3 合成 + NEI） | `container/ContainerWcwt.java` |
| 界面（ME 终端 + 合成格） | `client/gui/GuiWcwt.java` |
| 资源 | `assets/gtnhthing/textures/items/wcwt.png`、`lang/{en_US,zh_CN}.lang` |

产物：`build/libs/gtnhthing-0.1.0.jar`（18 KB）。

### 2.1 首次运行前的两处致命问题（已修）

| 问题 | 触发点 | 修法 |
|---|---|---|
| `ContainerCraftingTerm` 构造器里 `(ICraftingTerminal) monitorable` 强转 | 右键打开终端瞬间 → `ClassCastException` | `WcwtInventory implements ICraftingTerminal`，补 9 格合成网格（NBT `crafting`）与 `getInventoryByName` |
| `getViewCellStorage()` 返回 `null` | `ContainerMEMonitorable` 无条件用该库存建 5 个 view cell 槽 → 建槽时 NPE | 改为 AE2 自带的 `WirelessTerminalViewCells`（顺带获得 view cell 支持） |

同时把 `usesMixins` 关掉：当前没有任何 mixin，留着会给 jar 挂上 `MixinTweaker`，纯属给启动加风险。


## 3. 阶段规划

| 阶段 | 内容 | 继承策略 |
|---|---|---|
| 2 | 样板编码（合成/处理模式、编码按钮、样板槽） | 换基底为 `ContainerPatternTermEx` / `GuiPatternTermEx`；`WcwtInventory` 实现 `IPatternTerminal`（可参考 AE2 `WirelessPatternTerminalGuiObject`） |
| 3 | 样板缓存 36 格 + 批量倍增（×2/×3/×5/=1/÷2/÷3/÷5） | 新增 `AppEngInternalInventory` + 按钮；倍增复用 `PatternMultiplierHelper` |
| 4 | 手动工作区（3×3 / 铁砧命名） | 复用合成矩阵逻辑 |
| 5 | 样板供应器管理面板（搜索/上传/高亮/打开目标 UI） | 服务端遍历 `IInterfaceHost`，网络包用 `AppEngPacket` |
| 6 | 收藏夹 / 补货 / 垃圾桶 / 磁吸 | AE2FC `BaseWirelessInventory` 已有 magnet/restock 字段 |

## 4. 运行时依赖

- `appliedenergistics2`（必需）
- `ae2fc`（必需，终端基底）
- `gtnhlib`、`Baubles-Expanded`、`CoFHCore`、`IC2`（AE2 自身签名所需）

## 5. 1.21 → 1.7.10 逐项映射（WCWT 专用）

| 1.21 | 1.7.10 |
|---|---|
| `ItemWT#getMenuType` | `IWirelessTermHandler#openGui` |
| `ItemMenuHostLocator` | 玩家背包槽位（x 坐标传递） |
| `PatternEncodingLogic`（AE2 19） | `appeng.helpers.PatternHelper` / `ContainerPatternTerm` 内部逻辑 |
| `AEKey` / `GenericStack` | `IAEStack<?>` |
| `SlotSemantics` | `StorageName` + `addSlotToContainer` |
| `WcwtPackets`（30+ 包） | 每个包一个 `AppEngPacket` 子类 |
| `DataComponents` | `NBTTagCompound` |
| `assets/ae2/textures/guis/wcwt/*` | `assets/gtnhthing/textures/gui/*`（256×256 图集） |

## 6. 注意

- 1.7.10 无切石机/锻造台样板模式，对应面板直接跳过。
- Curios/CosmeticArmor 面板在 1.7.10 可用 Baubles 面板替代（可选）。
- JEI/EMI 通道由 NEI 覆盖，不单独实现。

## 7. 左侧工具栏：直接复制 1.21 资源（不是自绘）

来源：`wcwt-1.3.11` 运行环境 AE2 **19.2.18** 的 `assets/ae2/textures/guis/states.png`，
几何来自 AE2 1.21.1 的 `VerticalButtonBar` / `IconButton` 源码。

| 元素 | 真实值 |
|---|---|
| 按钮控件 | 16×16（`IconButton` 构造器） |
| 底板 | 18×20，`states.png` 的 (176,128)；hover 用 (212,128)，focus (194,128)，y 都是 128 |
| 底板位置 | `(x-1, y + hoverOffset)`；图标 `(x, y+1+hoverOffset)` |
| 间距 | `VERTICAL_SPACING = 6`，`MARGIN = 2` |
| 列位置 | 右边贴窗口：`x = guiLeft - 2 - 16`，首行 `guiTop + 2` |
| 面板 | `assets/ae2/textures/gui/sprites/vertical_buttons_bg.png`，21×26 九宫格，border 上 2 / 下 4，左右 0 |
| 面板位置 | `(guiLeft-22, guiTop-1)`，宽 21，高 `22n + 6` |

图标坐标表（`appeng.client.gui.Icon`，1.20.1/1.21.1 一致）：
`SORT_BY_NAME(0,64)`、`SORT_BY_AMOUNT(16,64)`、`SORT_BY_MOD(96,64)`、`SORT_BY_INV_TWEAKS(80,64)`、
`ARROW_UP(0,48)`、`ARROW_DOWN(16,48)`、`VIEW_MODE_STORED(0,16)`、`VIEW_MODE_ALL(32,16)`、
`VIEW_MODE_CRAFTING(48,16)`、`SEARCH_*` y=32、`TERMINAL_STYLE_*` y=208。

注意：AE2 19 的图集里这些格子已变成粉色占位（图标美术被拆到独立 sprite），
所以图标贴图取自 **AE2 15.4.10** 的 `states.png`（坐标表相同），底板与面板取自 19.2.18。
资源文件：`states121.png`（19.2.18，底板）、`states120.png`（15.4.10，图标）、`vertical_buttons_bg.png`。

### 7.1 面板贴图的 UV 陷阱（已修）

`vertical_buttons_bg.png` 是 21×26 独立贴图，**不能**用 `drawTexturedModalRect`（UV 分母写死 256）：
u 会被压到原图前 1.7 列，整条面板变成深边色，右边缘白列被拉宽成 8px 白柱，
只在底板之间 2px 的缝隙露出 → "按钮之间一条白"，同时底板深色描边与面板同色 → "没有包边"。
改用 `blit(x,y,u,v,w,h,texW,texH)` 按真实 21/26 归一化即可。

### 7.2 左侧外框：一整条，不与窗口边框共列（已修）

1.21 的按钮栏画在窗口左边**里面**，它的九宫格左边框就是窗口的边框，所以整列只有一圈框。
1.7.10 里按钮栏在窗口外，如果照抄 1.21 坐标，底板最外那道深色框会正好压在窗口自己的左边框列上：
- 窗口的 1px 白色高光被底板盖住，只在最后一个按钮下面才重新出现 → 看起来"包边断成两截"；
- 底板外框和窗口边框落在同一列 → 两个框互相覆盖，宽度也不对。

现在的做法（`GuiWcwt.drawToolbarPanel`）：

| 项 | 值 |
|---|---|
| 栏宽 `PANEL_W` | 22（深 1 + 白 1 + 填充 20） |
| 覆盖窗口左边框列数 `PANEL_OVERLAP` | 2（窗口的深边 + 白高光都被栏的填充盖掉） |
| 栏绘制范围 | `x = guiLeft-22`，宽 24，**高 = ySize-1（整窗）** |
| 底板 | 18×20，落在 `guiLeft-18 .. guiLeft-1`，左右各 2px 缝隙 |

要点：
- 栏必须**后画**（`drawBG` 里在窗口之后），否则窗口的 blit 会把它盖回去；
- 高度取 `ySize-1`：底图最后一行是纯黑，窗口真正的下边框（白 / 135×2 / 深）在它上面一行，
  取 `ySize-1` 才能让栏的下边框和窗口的下边框落在同一行；
- 栏的顶边框（深 / 白）与窗口顶边框同色同高，因此上、下、左三个方向的框都是一条线；
- 不再需要"把窗口第 1 列高光涂成填充色"的补丁——那正是白线突然出现的原因。
