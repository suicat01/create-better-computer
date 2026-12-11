# Create: Better Computer (CBTC)

一个基于 NeoForge 1.21.1 的机械动力（Create）附属模组：用积木搭程序的 **CB电脑**，附带拓展模块、外设绑定、无线红石、局域网 / 互联网通信、齿轮箱控制、无线显示、网络音乐与航空学联动。

版本：1.1.4.2-beta（测试版）

## 能做什么

- **积木编程**：事件、控制、数据、运算、机械动力、广播、局域网、互联网、显示、航空学、声音共 11 类积木，支持拖拽拼接、分支、复制粘贴；频道选择器带搜索框，装了 Just Enough Characters 时支持拼音检索。
- **控制机械动力**：CB编程齿轮箱、智能转速控制器、无线红石收发信（发信积木支持强度与持续时间，嵌入 ∞ 表示永久保持）、仓储查询与打包机发货。
- **联网**：局域网内多台电脑通信，全服共享的互联网频道与聊天框收发。
- **扩展外设**：打字机、音响、讲解石、导航台、定位模块、结构图解传感器、信息转发器、枪式遥控器、枪炮手的瞄准组件，以及 **CB屏幕 / 旅行者实时摄像头**。
- **火控单位**：哨戒动力臂与本模组的智能炮座 / 智能固定炮座共用一套火控积木；「火控单位瞄准」只有一个「瞄准目标」凹槽，可嵌入准星处 / 水平垂直角度 / 准星偏移 / 限制瞄准角 / 瞄准火控单位的落点，组装后由红石开火。「瞄准火控单位的落点」会按弹道反解让另一门火炮瞄准这门炮的落点；「预测炮弹落点」按当前装填炮弹的真实弹道在世界里画出落点圆环与入射角度线，落点落在飞艇等物理结构上时会正确贴合并随结构移动。
- **加农炮联动**：智能炮座与智能固定炮座复刻 Create Big Cannons 的火炮底座，改色贴图、无传动轴，可由 CB 电脑瞄准；支持被原版动力臂与瓦列里中士装填，也支持漏斗 / 管道输入弹药。
- **瓦列里中士**：可编程火炮装填动力臂，五行「填充 / 留空」指令自动从下方容器取弹，按程序把弹头与发射药装进装有速射炮闩的火炮，可绑定多门并按分配方法轮换。
- **配套玩法**：捏塑创生之手把生物捏成计算机零件，烈焰蛋糕把烈焰人变成超级烈焰人；大力神引擎由九轮序列组装产出，是瓦列里中士的核心材料。

## 安装

1. 安装 NeoForge 21.1.228+（Minecraft 1.21.1）与 Java 21。
2. 把前置模组放进 `mods/`：**Create 6.0.10**、**Create Aeronautics 1.3.2**、**Sable 2.0.6**。
3. 把 `cbtc-1.1.4.2-beta.jar` 放进 `mods/`。
4. 可选：JEI（查看捏塑与配方）、Curios（磁石挂件放任意饰品槽）、网络音乐机（网络歌曲积木）。

## 文档

完整玩法、方块 / 物品图鉴、全部积木说明、合成与生产链、常见问题：

**[玩家手册](docs/玩家手册.md)**

## 构建

本仓库不附带任何第三方模组文件，`libs/` 默认为空。构建前请按 [libs/README.md](libs/README.md) 的清单，把前置依赖按同名文件放入 `libs/`。

```bash
# Windows
gradlew.bat build

# macOS / Linux
./gradlew build
```

构建产物位于 `build/libs/cbtc-1.1.4.2-beta.jar`。

## 目录结构

```
src/main/java        # 模组源码
src/main/resources   # 资源文件（assets / data）
src/main/templates   # neoforge.mods.toml 模板
docs/                # 玩家手册
libs/                # 构建所需的前置依赖，需自行下载，见 libs/README.md
local-maven/         # DevLaunch 本地仓库
```

## 兼容性声明

**哨戒动力臂属于非官方兼容。** Create: Sentry Mechanical Arm 官方版本目前尚未发布 1.21.1 版本，本模组对该动力臂的接管（瞄准、开火、换弹、弹药读取）是基于社区在 1.21.1 上的非官方移植版本实现的。待上游发布官方 1.21.1 版本后，本模组会跟进适配官方接口；在此之前，这部分功能请以上游社区版本为准。

本模组的智能炮座 / 智能固定炮座依赖 Create Big Cannons，未安装时相关方块与积木不会注册，其余功能照常可用。

## 许可证

MIT

---

# Create: Better Computer (CBTC) — English

A Create add-on for NeoForge 1.21.1: the **CB Computer** is a console you program with stacked blocks, bundled with expander modules, peripheral binding, wireless redstone, LAN / Internet messaging, gearbox control, wireless displays, network music and Aeronautics integration.

Version: 1.1.4.2-beta (Beta)

## What it does

- **Block programming**: 11 categories — Events, Control, Data, Math, Create, Broadcast, LAN, Internet, Display, Aeronautics and Sound — with drag-and-drop stacking, branches and copy/paste. Channel selectors have a search box and support pinyin search when Just Enough Characters is installed.
- **Control Create**: CB Program Gearbox, smart rotation-speed controller, wireless redstone send/receive (signal blocks take a strength and duration, and ∞ holds forever), stockpile queries and packager shipping.
- **Networking**: multiple computers talk over a LAN, plus a server-wide shared Internet channel and chat send/receive.
- **Expandable peripherals**: Typewriter, Speaker, Lecture Stone, Navigation Table, Locator Module, Structure Schematic Sensor, Information Relay, gun-style remote, the gunner's aiming component, and the **CB Screen / Traveler live camera**.
- **Fire-control units**: the Sentry Mechanical Arm shares one fire-control block set with the mod's Smart Cannon Mount / Smart Fixed Cannon Mount. "Fire-control aim" has a single "aim target" socket that accepts crosshair, horizontal/vertical angles, crosshair offset, angle limit and "Aim at a fire control unit's impact point", and the unit fires on redstone after assembly. The impact-point target solves the ballistics so another cannon lands where the chosen cannon lands; "Predict Shell Impact" draws the impact ring and incoming-angle line in the world using the loaded shell's real ballistics, and the marker now sticks to and follows Sable physics structures correctly.
- **Big Cannons integration**: the Smart Cannon Mount / Smart Fixed Cannon Mount recreate the Create Big Cannons cannon mount with recolored textures and no shaft; they can be aimed by the CB Computer and loaded by vanilla Mechanical Arms and Sergeant Valery, or fed by hoppers / pipes.
- **Sergeant Valery**: a programmable cannon-loading arm. Five-row "Fill / Blank" programs pull ammo from the container below and load warheads and propellant into cannons fitted with a quick-firing breech; it can bind multiple cannons and rotate between them using the configured distribution mode.
- **Side content**: the Sculpting Hand of Creation turns mobs into computer parts, Blaze Cake turns blazes into Super Blazes, and the Hercules Engine — the core material of Sergeant Valery — is produced by a nine-round Sequenced Assembly.

## Installation

1. Install NeoForge 21.1.228+ (Minecraft 1.21.1) and Java 21.
2. Put the dependencies into `mods/`: **Create 6.0.10**, **Create Aeronautics 1.3.2**, **Sable 2.0.6**.
3. Put `cbtc-1.1.4.2-beta.jar` into `mods/`.
4. Optional: JEI (sculpting and recipes), Curios (put the lodestone charm in any trinket slot), Net Music (network song blocks).

## Documentation

Full gameplay guide, block / item compendium, every block's description, recipes and production chains, FAQ — available in Chinese and English:

**[Player Manual](docs/玩家手册.md)**

## Building

This repository does not ship any third-party mod files; `libs/` is empty by default. Before building, follow the list in [libs/README.md](libs/README.md) and place the dependencies in `libs/` with the exact same file names.

```bash
# Windows
gradlew.bat build

# macOS / Linux
./gradlew build
```

The output jar is `build/libs/cbtc-1.1.4.2-beta.jar`.

## Repository layout

```
src/main/java        # mod sources
src/main/resources   # assets / data
src/main/templates   # neoforge.mods.toml template
docs/                # player manual (bilingual)
libs/                # build dependencies, download them yourself, see libs/README.md
local-maven/         # DevLaunch local repository
```

## Compatibility notes

**The Sentry Mechanical Arm is an unofficial integration.** No official 1.21.1 build of Create: Sentry Mechanical Arm has been released yet, so this mod's support (aiming, firing, reloading, ammo reading) is implemented against the community's 1.21.1 port. Once upstream publishes an official 1.21.1 build, this mod will switch to the official interfaces; until then, treat the community build as the reference for this feature.

The Smart Cannon Mount / Smart Fixed Cannon Mount depend on Create Big Cannons. Without it, the related blocks and blocks do not get registered and everything else keeps working.

## License

MIT
