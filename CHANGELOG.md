# 更新日志

## 1.1.4.2-beta

> 测试版（Beta）：修复传送后服务端卡死，以及默念浮字的镜像与遮挡问题。

### 修复

- **传送后服务端卡死**：电脑的无线红石链接在区块卸载期间仍会被机械动力网络回调，回调中访问世界会把区块重新加载回来，形成「卸载—加载」死循环，表现为传送后服务端长时间零输出、退出时连保存世界都写不出来，只能强杀进程。现在方块实体卸载时先停止响应网络回调，区块重新加载后再恢复订阅。
- **默念浮字镜像**：文字朝向改用与相机一致的旋转矩阵，不再水平镜像。此前缩放把 X 轴也取了负值，导致所有默念文字都是反的。
- **默念浮字被遮挡**：文字不再参与深度测试，贴近方块时不会被上方的方块或结构挡掉。

---

## 1.1.4.2-beta (English)

> Beta release: fixes the server freeze after teleporting, and mirrored / occluded murmur text.

### Fixed

- **Server freeze after teleporting**: a computer's redstone-link endpoints were still called by Create's network while their chunk was unloading, and touching the world during those callbacks reloaded the chunk, creating an unload–load loop that hung the server thread after a teleport (no output for a long time, and not even the world save could be written on shutdown, so the process had to be killed). Endpoints now stop answering network callbacks while their block entity is unloaded and resubscribe once the chunk is loaded again.
- **Mirrored murmur text**: the text now uses the camera's rotation matrix, so it is no longer horizontally mirrored. The old scale negated the X axis as well, which rendered every murmur text backwards.
- **Occluded murmur text**: the text no longer takes part in the depth test, so it is not hidden by blocks or structures above it when you stand close.

---

## 1.1.4.1

> 修复版（Patch）：修复 CB屏幕 视频放置后卡在第一帧、保存到硬盘过慢，以及首次播放黑屏等待。

### 修复

- **CB屏幕视频卡在第一帧**：放置的视频没有自动播放（`playing` 一直为 false，服务端进度不推进），屏幕只显示第一帧。现在新放置的视频会从 0 秒自动播放；旧存档里停在 0 秒、未播完的视频在重新放置时也会自动开始。
- **保存到硬盘过慢**：视频上传从每刻 2 片 × 24 KB 提升到 8 片 × 64 KB（约 1 MB/s → 约 10 MB/s），几十 MB 的视频保存从二十多秒缩短到几秒。

### 优化

- **首次播放不再黑屏等待**：客户端启动时在后台预解压约 100 MB 的 FFmpeg 原生库，首次在屏幕播放视频即可立即出画面。
- 新增 `[CB屏幕] 首帧已解码` 日志，方便确认屏幕是否真正出画。

---

## 1.1.4.1 (English)

> Patch release: fixes CB Screen videos stuck on the first frame, slow saving to the hard drive, and the black-screen wait on first playback.

### Fixed

- **CB Screen video stuck on the first frame**: a placed video never auto-played (`playing` stayed false, so server-side progress never advanced) and the screen showed only frame 0. Newly placed videos now start playing from 0s; videos saved in older worlds that are paused at 0s and not finished also start when placed again.
- **Slow saving to the hard drive**: the upload rate went from 2 × 24 KB to 8 × 64 KB per tick (about 1 MB/s → about 10 MB/s), cutting the save of a tens-of-MB video from 20+ seconds to a few seconds.

### Improved

- **No more black-screen wait on first playback**: the client pre-extracts the ~100 MB FFmpeg native libraries in the background at startup, so the first video on a screen shows immediately.
- Added a `[CB屏幕] 首帧已解码` log line to confirm the screen actually renders.

---

## 1.1.4

> 正式版（Release）：新增 CB屏幕 与 旅行者实时摄像头、重启 / 关机积木与信号强度积木，配套思索教程与物品简介；硬盘新增视频库；补齐两件方块的配方。

### 新增

- **CB屏幕**：朝向相同的屏幕并排摆放会自动拼成一整面屏幕墙，由电脑的「CB屏幕控制」积木播放视频、图片与文字，并同步播放视频声音；拆掉任意一格会清空整组媒体。请确保屏幕组是一个长方形或正方形。
- **旅行者**：可装在地面、墙面或天花板的实时摄像头；扳手每 45° 调向，滚动滚轮调整 30°~110° 视场角；用外设绑定模块卡绑定命名后，可作为 CB屏幕 的实时画面来源，装在物理结构上时画面会跟随结构移动与倾斜。
- **重启与关机积木**：新增「关机此电脑」「重启此电脑」两个控制积木；「关机此电脑」在本刻结束后关闭电脑并停止程序与屏幕媒体，「重启此电脑」清空执行流并从头重新运行程序。
- **信号强度**：新增「频道信号的信号强度」「线缆信号的信号强度」积木，可直接读取当前强度；「收到频道信号且强度满足」支持比较强度，填入 `<= 0` 即可检测信号断开。
- **硬盘视频库**：在电脑界面点「媒体」即可从本机导入视频（单文件最大 100 MB），视频绑定硬盘 ID，换电脑仍可播放，并可在「CB屏幕控制」中选用。
- **思索与简介**：为旅行者、CB屏幕新增思索教程与物品简介；硬盘的思索与简介更新为变量、硬盘数列与视频的完整说明；CB屏幕 的简介与思索加入「屏幕组必须是长方形或正方形」的提醒。
- **配方**：旅行者改为序列组装（黄铜锭 → 集成电路 → 遮光玻璃 → 集成电路 → 发信线圈 → 烈焰人计算芯片 → 黄铜锭，100%）；CB屏幕为有序合成，一次产出 3 个。

---

## 1.1.4 (English)

> Release: adds the CB Screen and the Traveler live camera, restart / shutdown blocks and signal-strength blocks, with Ponder tutorials and item descriptions; a Hard Drive video library; and recipes for both blocks.

### Added

- **CB Screen**: screens with the same facing join into one wall and show videos, images and text driven by the computer's "CB Screen Control" block, with the video's audio in sync; breaking any single screen clears the whole group's media. Keep the screen group a rectangle or a square.
- **Traveler**: a live camera for the floor, a wall or the ceiling; wrench to rotate in 45° steps, scroll to set a 30°–110° field of view; once bound and named with the Peripheral Bind Module it can be the live source of a CB Screen, and mounted on a physics structure its view follows the structure's movement and tilt.
- **Restart and shutdown blocks**: new "Shut Down This Computer" and "Restart This Computer" control blocks; shutdown powers the computer off at the end of the current tick and stops the program and screen media, while restart clears the execution flow and runs the program from the start again.
- **Signal strength**: new "Channel Signal Strength" and "Cable Signal Strength" blocks read the current strength directly; "Channel Signal Received With Strength" can compare it, so `<= 0` detects that the signal is gone.
- **Hard Drive video library**: click Media in the computer screen to import videos from your PC (up to 100 MB each); videos are bound to the drive ID, follow the card to other computers and can be picked in CB Screen Control.
- **Ponder and descriptions**: new Ponder tutorials and item descriptions for the Traveler and CB Screen; the Hard Drive's Ponder and description now cover variables, drive sequences and videos; the CB Screen tooltip and Ponder remind you to keep the screen group a rectangle or a square.
- **Recipes**: the Traveler is now a Sequenced Assembly (Brass Ingot → Integrated Circuit → Tinted Glass → Integrated Circuit → Transmitter → Blaze Compute Chip → Brass Ingot, 100%); the CB Screen is a shaped recipe producing 3 per craft.

---

## 1.1.3.4-beta

> 测试版（Beta）：新增「瞄准火控单位的落点」瞄准子积木，落点预测可正确附着物理结构；发信积木合并持续时间，并修复多频道串扰、多组开关互顶与信号无法被覆盖；编程界面叠加层层级修正。

### 新增

- **瞄准火控单位的落点**：新增瞄准目标子积木，让一门火炮直接瞄准另一门火炮当前炮弹的预测落点。服务端用与落点预测相同的弹道模型反解炮管方向，两门炮使用相同炮弹与装药时落点一致；只对 CBC 智能炮座 / 智能固定炮座有效，两门炮需在同一维度。
- **发信持续时间**：「发送频道信号」「发送线缆信号」新增「持续时间」参数，信号在指定刻数后自动归零；不填或填 0 按 1 刻处理，嵌入 ∞ 则永久保持。信号写入后即使电脑关机也会继续计时保持，直到到期或被覆盖。

### 改进

- **发信积木合并**：原「无线红石开关 / 线缆开关」并入「发送频道信号 / 发送线缆信号」，统一按「强度 + 持续时间」写入并保持；同一频道以最后一台电脑的写入为准，其他电脑的保持会自动让出。旧存档中的开关积木仍可正常执行（按永久保持迁移），但不再出现在积木栏。
- **编程界面叠加层**：操作菜单、频道 / 物品选择器、拨盘与 Esc 保存确认框改为独立层级绘制，修复底部积木文字、频道块渲染穿透到上层的问题。

### 修复

- **多频道事件互相串扰**：旧版把所有频道收到的信号合成一个「最强值」再投递事件，多个频道同时有信号时只按最强值触发，较弱频道的变化会被吞掉；现在按频道分别记录强度，只向真正变化的频道投递，「当收到频道信号」可以各自独立触发。
- **多组无线开关互相顶掉**：旧版一台电脑只保存一组无线开关状态，设置第二组会覆盖第一组；现在按频道分别保持，多组开关 / 发信可以同时生效。
- **别的电脑覆盖不了信号**：旧版开关只写本机状态，同频道的另一台电脑写入后仍会被旧电脑每刻压回去；现在同一频道以最后一次写入为准，其他电脑的保持会自动让出，写入强度 0 也能真正关掉。
- **预测落点无法贴合物理结构**：弹道模拟之前只做世界坐标射线，射不中存放在独立存储区的结构方块；现在逐段把线段变换到结构局部空间检测，并按结构客户端渲染姿态插值，落点圆环与角度线会正确贴在飞艇等物理结构上并随其移动、倾斜。

---

## 1.1.3.4-beta (English)

> Beta: adds the "Aim at a fire control unit's impact point" aim sub-block, fixes impact prediction on physics structures, merges the signal blocks with a duration parameter and fixes cross-channel crosstalk, switch blocks overriding each other and signals that could not be overwritten, and corrects overlay layering in the programming screen.

### Added

- **Aim at a fire control unit's impact point**: a new aim-target sub-block that lets one cannon aim at the predicted impact point of another cannon's loaded shell. The server solves the barrel direction with the same ballistic model used for impact prediction, so two cannons with the same shell and charge land at the same point. Only CBC Smart Cannon Mount / Smart Fixed Cannon Mount are supported, and both cannons must be in the same dimension.
- **Signal duration**: "Send channel signal" and "Send cable signal" gain a Duration parameter; the signal returns to 0 after the given ticks. Blank or 0 means 1 tick, and an embedded ∞ holds it forever. Once written, the signal keeps counting down even if the computer is switched off, until it expires or is overwritten.

### Improved

- **Merged signal blocks**: the old "Wireless Redstone Switch / Cable Switch" are merged into "Send channel signal / Send cable signal", which now write with strength + duration and hold the value. The last computer to write a channel wins and other computers yield their hold. Old saves keep working (migrated to a permanent hold), but the switch blocks no longer appear in the palette.
- **Programming-screen overlays**: the operation menu, channel / item pickers, dial and Esc save prompt are now drawn on their own layers, fixing block text and channel widgets from the lower canvas bleeding through.

### Fixed

- **Cross-channel crosstalk**: the old code merged every received channel into a single "strongest value" and dispatched events from that value, so when several channels were active the weaker channels' changes were swallowed; each channel now keeps its own strength and only channels that actually change are dispatched, so "When channel signal is received" triggers independently per channel.
- **Multiple wireless switches overriding each other**: a computer used to store only one wireless switch state, so setting a second switch overwrote the first; holds are now kept per channel, and multiple switches / sends can be active at the same time.
- **Signals could not be overwritten by another computer**: a switch only wrote local state, so another computer on the same channel was immediately pushed back by the old holder every tick; the last write to a channel now wins, other computers yield their hold, and writing strength 0 really turns it off.
- **Impact prediction not sticking to physics structures**: the ballistic simulation only ray-traced world coordinates, so it passed straight through structure blocks stored in the separate storage area. Each segment is now transformed into the structure's local space for the trace, and the marker is interpolated with the client render pose, so the ring and angle line sit correctly on airships and other physics contraptions and move/tilt with them.

---

## 1.1.3.3-beta

> 测试版（Beta）：新增编程界面一键整理与 Esc 保存确认，估读积木可选择取整方式，智能转速控制器支持竖直摆放。

### 新增

- **一键整理**：编程界面顶栏（帮助按钮左侧）新增「整理」按钮，一键把当前所有积木按当前视野从上到下、从左到右重新堆放；单列超过视野高度时自动换到下一列，嵌套积木与连线保持不变。
- **Esc 保存确认**：在编程界面按 Esc 不再直接关闭并丢弃修改，而是弹出确认框，可选「不保存并退出」「保存并退出」「不退出」；参数、名称等编辑状态下第一次按 Esc 仍先取消编辑。

### 改进

- **估读积木**：由固定四舍五入改为可选「四舍五入 / 向上取整 / 向下取整」，默认仍为四舍五入，旧存档自动兼容；负数按数学取整（向上取整 = 向正无穷，向下取整 = 向负无穷）。
- **智能转速控制器**：支持竖直（Y 轴）摆放，对着顶面或底面放置即可竖装；传动轴、碰撞箱与拉条显示面都会随轴向自动适配。

---

## 1.1.3.3-beta (English)

> Beta: adds one-click tidy and an Esc save prompt to the programming screen, a selectable rounding mode for the Round block, and vertical placement for the Smart Speed Controller.

### Added

- **One-click tidy**: a new "Tidy" button in the programming screen's top bar (left of the help button) re-stacks all blocks from the top-left of the current view, top to bottom and left to right. When a column gets taller than the view it wraps to the next column, and nested blocks and wires stay intact.
- **Esc save prompt**: pressing Esc in the programming screen no longer closes it and discards changes. A prompt now appears with Exit Without Saving / Save and Exit / Cancel. While editing a parameter or the computer name, the first Esc still cancels that edit.

### Improved

- **Round block**: the fixed round-half-up behaviour is now selectable: round to nearest / round up / round down. Nearest stays the default and old saves remain compatible. Negative numbers follow mathematical rounding (up = toward positive infinity, down = toward negative infinity).
- **Smart Speed Controller**: can now be placed vertically (Y axis) by placing it against the top or bottom face. The shaft, collision shape and slider faces all adapt to the axis automatically.

---

## 1.1.3.2-beta

> 测试版（Beta）：修复网络歌曲的传播距离、离开范围后音乐丢失、音响被拆后残留声音，并兼容 IMBlocker 中文输入。

### 修复

- **网络歌曲传播范围**：客户端音乐实例默认使用线性衰减，引擎把可听距离硬编码在 16 格内，积木里填 80 也只能听到约 16 格。现在关闭引擎衰减，改由客户端按积木配置的范围逐刻计算距离淡出，范围填 80 就真的能传到 80 格。
- **离开范围后音乐丢失**：走出可听范围时不再销毁播放实例，只把音量降到 0；回到范围内音量按距离恢复，歌曲进度不会从头开始（服务端只在开播时下发一次，实例销毁后无法重新接上）。
- **拆掉音响后仍有声音**：电脑每半秒校验一次当前歌曲的发声外设是否还在，外设被拆掉或解绑时立即下发停止指令；「播放声音」「播放网络歌曲」在指定外设不存在时也不再退回电脑本体发声。
- **IMBlocker 兼容**：安装 IMBlocker 后界面无法输入中文。原因是输入框在可见 / 注册之前就请求焦点，且没有同步屏幕级焦点，IMBlocker 会把这类请求当作无效请求丢弃。现在所有输入框统一改为先可见、再加入控件、再聚焦，并同步 `Screen` 焦点，可正常输入中文。

---

## 1.1.3.2-beta (English)

> Beta: fixes the network music hearing range, music being lost after leaving the range, leftover audio after the speaker is removed, and makes Chinese input work with IMBlocker.

### Fixed

- **Network music range**: the client music instance used linear attenuation, and the engine hard-codes the audible distance to 16 blocks, so a range of 80 was still only audible at about 16 blocks. The engine attenuation is now disabled and the client fades the volume by distance according to the range configured in the block, so a range of 80 really reaches 80 blocks.
- **Music lost after leaving the range**: walking out of range no longer destroys the sound instance; it only mutes the volume to 0. Walking back in restores the volume by distance and the song keeps its progress (the server only sends the track once when playback starts, so a destroyed instance could never reconnect).
- **Sound still playing after the speaker is removed**: the computer now checks every half second whether the source peripheral of the current track still exists, and sends a stop as soon as it is broken or unbound. "Play Sound" and "Play Network Song" also no longer fall back to the computer itself when the selected peripheral is gone.
- **IMBlocker compatibility**: with IMBlocker installed, text fields could not accept Chinese. The cause was that the text fields requested focus before they were visible / registered and the screen-level focus was never synced, so IMBlocker discarded the focus request as invalid. All text fields now become visible and are added to the screen before focusing, and the `Screen` focus is kept in sync, so Chinese input works.

---

## 1.1.3.1-beta

> 测试版（Beta）：新增「预测炮弹落点」积木，落点直接在世界里显示；建议先在备份存档中验证。

### 新增

- **预测炮弹落点积木**：读取指定火控单位（CBC 智能炮座 / 智能固定炮座）当前装填炮弹的真实初速、重力、阻力与炮口朝向，在客户端本地模拟弹道并在世界里绘制落点：
  - 地面或墙面落点画一圈琥珀色圆环，圆环平面跟随命中面的法线；
  - 从落点沿炮弹入射方向画一条直线，直观显示落弹角度；
  - 落点在飞艇等航空学物理结构上时按结构姿态插值，标记会随结构移动与倾斜；
  - 服务端每刻同步发射参数，客户端本地计算并逐帧渲染，降低延迟；
  - 标记只保留 1 秒，积木需要放进「重复执行」持续刷新；
  - 需要同时安装 Create Big Cannons 与 Create: Radars，且火炮已组装并装填大口径炮弹。

### 改进

- **瞄准组件中键锁定**：改为「精确命中 + 基准线圆柱」两段判定，准星对齐即可锁定；索敌距离提升到 96 格（服务端校验上限 128 格），隔墙、隔玻璃也能锁定。
- **锁定半径随距离自适应**：近距离收紧到 0.6 格，远距离按约 1.5° 放宽，减少误锁。

### 修复

- 修复落点判定跳过前 2 tick 导致瞄准近处墙体 / 地板时射线穿透、圆环竖立的问题。
- 修复客户端模拟使用 CBC 流体阻力时报 `LoadedFluidDrag$Unavailable`、落点完全不显示的问题；客户端改用简化阻力积分。
- 修复落点标记在飞艇等物理结构上无法附着、弹道线方向错误的问题；客户端不再依赖结构地块的包围盒，改为检查结构存储区附近的真实方块。

---

## 1.1.3.1-beta (English)

> Beta: adds a "Predict Shell Impact" block that renders the impact point directly in the world. Please validate in a backup world first.

### Added

- **Predict Shell Impact block**: reads the loaded shell's real muzzle velocity, gravity, drag and barrel direction from the selected fire-control unit (CBC Smart Cannon Mount / Smart Fixed Cannon Mount), simulates the trajectory locally on the client, and renders the impact point in the world:
  - draws an amber ring on the ground or wall, aligned to the hit surface normal;
  - draws a line from the impact point along the shell's incoming direction to show the impact angle;
  - attaches the marker to Sable / Aeronautics physics structures with an interpolated pose, so it moves and tilts with the vehicle;
  - the server syncs firing parameters every tick, and the client predicts and renders per frame to keep latency low;
  - the marker lasts 1 second, so the block must run inside a repeat loop;
  - requires both Create Big Cannons and Create: Radars, with an assembled cannon and a loaded big-cannon shell.

### Improved

- **Gunner sight middle-click locking**: now uses a precise hit plus an alignment cylinder, so the crosshair only needs to line up. Lock range increased to 96 blocks (server validation up to 128), and it works through walls and glass.
- **Distance-adaptive locking radius**: 0.6 blocks up close, widening to roughly 1.5° at range, reducing accidental locks.

### Fixed

- Fixed impact detection skipping the first 2 ticks, which caused nearby walls / floors to be missed and produced a vertical ring.
- Fixed client-side simulation throwing `LoadedFluidDrag$Unavailable` (CBC fluid drag is server-side), which made the marker never appear; the client now uses simplified drag integration.
- Fixed the impact marker failing to attach to physical structures such as airships and the trajectory line pointing incorrectly; the client no longer relies on the plot bounding box and instead checks for real blocks near the local impact position.

---

## 1.1.3

> 正式版：新增瓦列里中士、大力神引擎与相关合成，并补齐智能炮座系列与动力臂的联动。

### 新增

- **瓦列里中士**：可编程火炮装填动力臂，外观、传动与动画一比一复刻机械动力动力臂。
  - 右键打开五行指令界面，每行可设为「填充」或「留空」，留空即终止序列；
  - 填充物品种类自动读取 CBC 的弹药与发射药标签（含发射药包、药筒）；
  - 沿用动力臂的交互点绑定：手持中士右键火炮底座选点，放下方块即绑定，蹲下 + 扳手可重绑；
  - 从中士正下方容器取弹，只对装有速射炮闩的火炮装填；
  - 支持连续装填多段发射药，上限为炮管物理容量；
  - 炮闩开合动画与音效随手臂动作同步，弹药在关闩的一瞬间进膛；
  - 可同时绑定多门火炮，遵循动力臂的分配方法：优先第一个 / 轮流 / 强制轮流；
  - 应力影响为 256x RPM，物品提示、护目镜、思索动画与 7 种语言全部就绪。
- **大力神引擎**：序列组装新产物。工业铁块 → 辊压 → 安装大齿轮 → 安装小齿轮 → 安装蒸汽引擎 → 安装超级烈焰棒 → 安装下界合金锭 → 安装辊压机，重复 9 次；产出概率 60% 大力神引擎、20% 工业铁块、20% 下界合金块。
- **瓦列里中士工作台配方**：有序合成，安山合金 ×3 + 下界合金锭 ×1 + 大力神引擎 ×1 + 工业铁块 ×1。

### 兼容与联动

- 智能炮座、智能固定炮座现在可以被原版动力臂与瓦列里中士识别为装填目标。
- 智能炮座系列支持漏斗、管道等物品传输方式输入弹药。

---

## 1.1.3 (English)

> Release: adds Sergeant Valery, the Hercules Engine, their recipes, and full Mechanical Arm integration for the smart cannon mounts.

### Added

- **Sergeant Valery**: a programmable cannon-loading arm that faithfully recreates the Create Mechanical Arm in appearance, kinetics and animation.
  - Right-click to open a five-row program UI: each row can be set to "Fill" or "Blank"; a blank row terminates the sequence;
  - Filler items are read directly from CBC's projectile and propellant tags (including powder charges and cartridges);
  - Uses the Mechanical Arm's interaction-point binding: right-click a cannon mount while holding it to select the point, then place the block to bind; crouch + wrench to rebind;
  - Pulls ammo from the container directly beneath it, and only loads cannons fitted with a quick-firing breech;
  - Supports loading multiple propellant charges up to the physical capacity of the barrel;
  - Breech open/close animation and sounds are synced with the arm's motion; ammunition enters at the instant the breech closes;
  - Multiple cannon mounts can be bound at once and are served following Create's distribution modes: Prefer First / Round Robin / Forced Round Robin;
  - Stress impact is 256x RPM, with item tooltip, goggles overlay, ponder scene and 7 languages included.
- **Hercules Engine**: a new Sequenced Assembly product. Industrial Iron Block → Pressing → Deploy Large Cogwheel → Deploy Cogwheel → Deploy Steam Engine → Deploy Super Blaze Rod → Deploy Netherite Ingot → Deploy Mechanical Press, looped 9 times; results are 60% Hercules Engine, 20% Industrial Iron Block and 20% Netherite Block.
- **Sergeant Valery crafting recipe**: shaped crafting with 3× Andesite Alloy, 1× Netherite Ingot, 1× Hercules Engine and 1× Industrial Iron Block.

### Compatibility & Integration

- Smart Cannon Mount and Smart Fixed Cannon Mount are now recognized as loading targets by both the vanilla Mechanical Arm and Sergeant Valery.
- Smart Cannon Mounts now accept ammo from hoppers and other item transport.

---

## 1.1.2.2-beta

> 测试版（Beta）：建议先在备份存档中验证后再用于正式存档。
> 改进：瞄准积木改成「瞄准目标」凹槽、新增无线红石 / 线缆开关、C 型积木恢复每刻重判。

### 新增

- **瞄准目标凹槽**：「火控单位瞄准」不再自带准星开关，改为一个「瞄准目标」端口，可嵌入三种瞄准目标积木：
  - **准星处**：取瞄准组件佩戴者的准星位置，隔玻璃、隔方块都不再丢目标，第三人称同样跟随；
  - **水平垂直角度**：直接写角度（水平正南 0°、向西为正，±180°；垂直抬头为正，±90°），两槽可填可嵌，空槽按 0°；
  - **准星偏移角度**：在准星位置基础上叠加水平 / 垂直偏移，适合做提前量或固定偏置。
- **无线红石开关 / 线缆开关**：把一组频道或一个线缆序列号**持续**置为开 / 关，执行一次后由电脑每刻保持，直到同一条积木关掉或关机；与一次性的「发送频道信号 / 发送线缆信号」区分开。
- **频道选择器搜索框**：红石频道选择器顶部可输入物品 ID 或名称过滤；装了 Just Enough Characters 时支持拼音（`hsf`、`hongshifen` 都能搜到「红石粉」）。

### 修复

- **隔墙无法瞄准**：旧逻辑会对方块做射线检测，隔着玻璃或方块时拿不到准星点；现在直接取准星位置，不再受方块阻挡。
- **自己发的无线红石收不到**：Create 6 的 `updateNetworkOf` 会跳过发信方自身，本机订阅的接收端因此收不到自己发的信号；现在发信后由电脑自己补一次接收。
- **发送顶掉接收频道**：发信与接收共用频道时互相覆盖；现在按每个频道（红蓝频率对）分别记录强度，发信不再取消接收订阅。
- **事件积木开 / 关各触发一次**：「当收到频道信号」原本信号熄灭也会触发；现在没有强度条件的事件只响应有信号的上升沿，带强度条件的仍可判断 `强度 <= 0` 检测断开。
- **C 型积木只跑一次**：「如果…那么 / 如果…否则」接在入口后跑完就结束；现在没接 `done` 时会在原地每刻重判，分支跑完也回到条件积木，可以反复使用。
- **旧存档积木变成未知类型**：旧版 `signal_switch` 载入时自动拆成「无线红石开关 / 线缆开关」并搬移连线。
- **FTB 侧栏按钮压在编程界面上**：装了 FTB 任务 / 地图 / 队伍时，把编程界面加入 FTB Library 侧栏黑名单。
- **材料区重名**：「如果…否则」「当收到广播」「收到广播（条件）」与其他积木重名，已改成互不相同的名字。

### 措辞统一

- 全部「频率」改为「频道」，角度轴统一为「垂直」；无线红石仍严格遵循 #1 红 / #2 蓝。

### 兼容性

- 旧存档的瞄准积木自动迁移成「火控单位瞄准 + 准星处」，旧 `signal_switch` 自动拆分。
- 参数与存档结构未变，可直接覆盖升级。

---

## 1.1.2.2-beta (English)

> Beta release: please validate in a backed-up world before using it on a main save.
> Changes: aiming is now driven by an "aim target" socket, wireless redstone / cable switch blocks were added, and C-shaped blocks re-evaluate every tick again.

### Added

- **Aim target socket**: "Fire control aim" no longer carries its own crosshair toggle. It exposes a single "aim target" port that accepts three target blocks:
  - **Crosshair**: uses the sighting component wearer's crosshair position; it no longer loses the target through glass or blocks and works in third person as well;
  - **Yaw / pitch angles**: write angles directly (yaw follows Minecraft, south = 0°, west positive, ±180°; pitch positive up, ±90°). Both sockets accept typed numbers or blocks, empty means 0°;
  - **Crosshair offset angles**: adds a yaw / pitch offset on top of the crosshair position, handy for lead or a fixed bias.
- **Wireless redstone switch / cable switch**: hold a channel pair or a cable serial **continuously** on or off. Execute once and the computer keeps it until the same block turns it off or the computer shuts down, distinct from the one-shot "send channel signal / send cable signal".
- **Channel picker search**: the wireless channel picker has a search box for item IDs or names, with pinyin support when Just Enough Characters is installed (`hsf` and `hongshifen` both find Redstone Dust).

### Fixed

- **Aiming blocked by walls**: the old path ray-traced blocks and found no crosshair point behind glass or blocks; it now reads the crosshair position directly.
- **Not receiving your own wireless redstone**: Create 6's `updateNetworkOf` skips the sender, so a locally subscribed receiver never saw its own signal; the computer now mirrors the send into its own receive path.
- **Sending cancelling the receive channel**: sending and receiving on the same channel overwrote each other; strengths are now tracked per frequency pair, so sending no longer drops the receive subscription.
- **Event blocks firing on both edges**: "when a channel signal is received" used to fire on signal loss too; blocks without a strength condition now only fire on the rising edge, while strength-conditioned ones can still test `strength <= 0`.
- **C-shaped blocks running only once**: "if / if-else" ended after a single pass; without a `done` connection they now re-evaluate in place every tick, including after a branch finishes, so they can be reused.
- **Legacy blocks becoming unknown types**: old `signal_switch` blocks are converted into "wireless redstone switch / cable switch" on load, with their wires moved over.
- **FTB sidebar buttons covering the programming screen**: the screen is now registered in FTB Library's sidebar blacklist.
- **Duplicate names in the palette**: "if-else", "when broadcast received" and "broadcast received (condition)" no longer share names with other blocks.

### Wording

- All player-facing "frequency" wording is now "channel", and angle axes are consistently "vertical"; wireless redstone still follows the native #1 red / #2 blue rule.

### Compatibility

- Existing aim blocks migrate to "fire control aim + crosshair", and legacy `signal_switch` blocks are split automatically.
- No parameter or save-format changes; drop-in upgrade.

---

## 1.1.2.1-beta

> 测试版（Beta）：建议先在备份存档中验证后再用于正式存档。
> 改进：外设绑定改为识别方块自身的持久身份，物理结构组装 / 拆卸 / 移动后不必重新绑定。

### 改进

- **外设绑定改为方块身份 UUID**：CB编程齿轮箱、智能转速控制器、CB音响、讲解石、CB打字机、信息转发器、结构图解传感器会把自己的持久 UUID 存进方块实体，外设绑定模块卡记的是这个身份而不是坐标。物理结构组装、拆卸、被推着飞走再落地后，绑定始终指向同一台方块；随方块物品拆下再放回也会保留身份
- **丢失的绑定自行修复**：身份索引命中时直接把绑定校正到方块此刻的位置；只有命中失败才回落到坐标去找，找到后先核对候选方块的身份，避免「就近找回」把绑定指到旁边另一台同型号外设上

### 兼容性

- 旧存档的绑定无需重绑：第一次读取时会把方块自己的 UUID 自动补写进绑定记录
- 其它模组的外设（导航台、哨戒动力臂、CBC 智能炮座、应力 / 转速表、雷达网络控制器）没有地方保存 UUID，仍按坐标定位
- 不涉及存档结构变动，可直接覆盖升级

---

## 1.1.2.1-beta (English)

> Beta release: please validate in a backed-up world before using it on a main save.
> Improvement: peripheral bindings are now keyed by each block's persistent identity, so nothing needs to be rebound after a physics structure is assembled, disassembled or moved.

### Improvements

- **Peripheral bindings keyed by block UUID**: the CB gearbox, smart speed controller, CB speaker, lecture stone, CB typewriter, info transmitter and diagram sensor now persist their own UUID inside the block entity, and the peripheral card stores that identity instead of a coordinate. Bindings keep pointing at the same block through physics-structure assembly, disassembly, and being carried away and landed; picking a device up as an item and placing it back preserves its identity as well
- **Lost bindings heal themselves**: when the identity index hits, the binding is corrected to the block's current position directly; only when that fails does it fall back to coordinates, and any candidate found that way is checked against the recorded identity first, so a "repair" can no longer silently latch onto an identical device placed next door

### Compatibility

- Existing bindings need no rebinding: the block's own UUID is written into the record automatically on its first read
- Peripherals from other mods (nav tables, sentry arms, CBC smart mounts, stress / speed gauges, radar network controllers) have nowhere to store a UUID and stay coordinate-based
- No save-format changes; drop-in upgrade

---

## 1.1.2

> 修复：导航台/准星连线角的方位角算错、齿轮箱跟随越转越偏、偶尔卡住不转；「旋转至」跟随更跟手。

### 修复

- **导航台连线角首值错误**：物理结构刚组装完、投影还没算好时，导航台返回的自身坐标是结构存储区坐标（上千万量级），被当成世界坐标参与计算，第一条指令直接算歪；现在这类值一律作废，改按结构内坐标投影到世界后再算
- **齿轮箱越转越偏**：闭环此前假定「账面角增大 = 平台方位角增大」，遇到齿轮组反向装配的装置会变成正反馈，偏差每轮翻倍、平台绕着整圈乱转；现在用上一次的账面角变化与实际方位角变化实测判断同向/反向，换装置也不会反
- **偶尔卡住不转**：输入轴转速为 0 时发起角度指令，原版按时长折算会除零溢出成负数，序列永远跑不完，之后所有指令都被「还没跑完」挡掉；现在轴不转时不发起指令，并加入 40 刻看门狗强制复位，已卡住的存档也能自行恢复
- **外设绑定塌到同一坐标**：物理结构组装/拆卸后多台外设可能被就近找回成同一块方块；现在定位会排除已被占用的坐标，必要时扩大搜索半径
- **无效角度驱动齿轮箱**：外设未加载或连线两点重合时算出的角度不再下发，齿轮箱不会追着无效值乱转

### 改进

- **「旋转至」改为连续跟随**：不再把一次转向切成一段一段（每段结束轴都要停一下再接下一段，动作会断成一节一节），改成轴持续转动、每刻只决定换不换向和何时停，动作连贯，同时能及时跟上准星与移动目标
- **准星连线角的外设选择**：前、后两个槽都可选任意已绑定外设（含导航台、目标定位模块），不再被误排除
- **方向参数显示**：统一存英文稳定值并本地化显示，旧存档里的「前/后」值继续可用

### 说明

- 不涉及存档结构变动，可直接覆盖升级；已卡住的齿轮箱无需拆除重放

---

## 1.1.2 (English)

> Fixes wrong nav-table / sight-line bearings, runaway gearbox tracking and occasional stalls; "rotate to" now follows moving targets more closely.

### Fixes

- **Wrong first bearing for nav-table lines**: right after a physics structure is assembled, the projected position is not ready yet and the nav table reports its storage-area coordinate (tens of millions of blocks away), which was used as a world coordinate and produced a bogus first command. Such values are now discarded and the position is re-projected from the in-structure coordinate
- **Gearbox drifting away from the target**: the control loop assumed "larger book angle = larger platform bearing". With a reversed gear train this turns into positive feedback, doubling the error every step and spinning the platform in full circles. The mod now derives the direction empirically from the previous book-angle change versus the measured bearing change, so it stays correct on any assembly
- **Occasional freeze**: starting an angle command while the input shaft is stopped makes vanilla divide by zero, overflow the instruction duration into a negative number, so the sequence never finishes and every later command is rejected as "still busy". Commands are no longer started without rotation input, and a 40-tick watchdog force-resets a stalled sequence, so already-stuck worlds recover on their own
- **Device bindings collapsing onto the same block**: after assembling or disassembling a physics structure, several devices could be resolved to one block. Bindings now exclude already-claimed coordinates and widen the search radius when needed
- **Invalid angles no longer drive the gearbox**: when a peripheral is unloaded or the two line points coincide, no command is sent

### Improvements

- **"Rotate to" is now continuous tracking**: a turn is no longer split into segments (each segment had to finish and idle the shaft before the next one started, which made the motion stutter). The shaft keeps rotating and every tick only decides whether to reverse and when to stop, so the motion stays smooth while still following a crosshair or a moving target closely
- **Peripheral selection for sight-line angles**: both the front and back slots now accept any bound peripheral, including nav tables and target locators
- **Direction parameter display**: stored with stable English keys and localized on screen, while legacy Chinese values in old saves keep working

### Notes

- No save-format changes; drop-in upgrade. Gearboxes that are already stuck do not need to be broken and replaced

---

## 1.1.1

> 紧急修复：智能炮座装在物理结构上（飞行器、移动平台等）时无法正常瞄准。

### 修复

- **物理结构上无法瞄准**：智能炮座被组装进物理结构后，方块实体坐标位于结构存储区，而前方目标坐标属于世界坐标系，两者直接相减得到的方向完全错误；现在会先把目标点换算到结构自身坐标系，再计算偏航与俯仰，炮管可正常指向目标
- **智能固定炮座**：同样按结构坐标系计算偏航/俯仰，滚轮角度不再随结构移动而偏移
- **火控击杀的可达判定**：距离与视线检测改用投影后的世界坐标计算起点，物理结构上的火控单位不再误判目标不可达而一直等待

### 说明

- 只影响物理结构上的炮座与火控单位，普通方块上的瞄准行为与之前完全一致
- 不涉及存档结构变动，可直接覆盖升级

---

## 1.1.0

> 大更新：新增「火控单位」外设体系与两张智能炮座方块，把哨戒动力臂完整接入 CB 电脑，并加入枪式遥控器、瞄准组件与色彩修复附魔。

### 兼容性声明

**哨戒动力臂属于非官方兼容。** Create: Sentry Mechanical Arm 官方版本目前尚未发布 1.21.1 版本，本模组对该动力臂的接管（瞄准、开火、换弹、弹药读取）基于社区在 1.21.1 上的非官方移植版本实现。待上游发布官方 1.21.1 版本后，本模组会跟进适配官方接口；在官方版本发布前，这部分功能请以上游社区版本为准。

### 新增

- **智能炮座 / 智能固定炮座**：复刻 Create Big Cannons 的火炮底座，一比一沿用其组装、红石开火、俯仰范围与固定炮座滚轮设定；使用改色贴图，底座没有传动轴，底面为完整平面
- **火控单位**：哨戒动力臂与两张智能炮座统一为「火控单位」外设，可被外设绑定模块卡绑定
- **火控积木**：火控单位瞄准、火控单位可用弹药；瞄准与弹药读取同时兼容哨戒动力臂和炮座
- **哨戒动力臂接管**：瞄准射击、换弹、可用弹药、弹匣弹量四组积木，绑定后动力臂停止自动索敌
- **枪式遥控器**：手持右键进入控制模式，鼠标左右键像键盘一样供积木读取，Esc 或切换物品退出；工作台绑定，5×5 动力合成
- **全能枪式遥控器**：沿用枪式遥控器的外观，控制模式下鼠标左右键、两个侧键与整个键盘都可作为按键；序列组装配方（枪式遥控器 → 烈焰人计算芯片 → CB打字机 → 集成电路 → 辊压），工作台绑定
- **枪炮手的瞄准组件**：取景器式 HUD、缩放、雷达目标框与屏幕外箭头；序列组装配方（目标定位模块 → 集成电路 → 望远镜 → 精密构件 → 皮革 → 黄铜板）
- **瞄准组件锁定**：佩戴瞄准组件时，准星对准生物按鼠标中键即可锁定，并分配递增的锁定序号；雷达投影中，锁定目标的框、名称与血量变为绿色并显示 `#序号`
- **锁定积木**：清除瞄准组件的所有锁定目标、清除瞄准组件的上一个锁定目标、火控单位瞄准并击杀瞄准组件的所有目标（排序方式：锁定先后 / 按名字首字母 / 最高最大血量优先）
- **智能炮座序列组装配方**：CBC 火炮底座 / 固定火炮底座 → 黄铜块 → 切割 → 辊压 → 集成电路 → 烈焰人计算芯片 → 超级烈焰棒 ×2
- **智能炮座思索**：两张智能炮座新增 7 种语言的思索说明
- **色彩修复附魔**：瞄准组件的专属附魔，附魔后取景器保留彩色画面

### 改进

- **设置转速控制器**改为外设专属积木，未绑定外设时不显示
- **锁定优先于手动指令**：火控击杀任务进行期间，同一火控单位的瞄准与开火积木暂时让位；目标无法攻击时保持瞄准等待，锁定目标清空后自动恢复
- 7 种语言的积木名称与提示同步更新

### 说明

- 智能炮座依赖 Create Big Cannons；未安装时相关方块、物品与积木不会注册，其余功能照常可用
- 智能炮座保留红石开火与红石组装；「开火」积木只面向哨戒动力臂
- 瞄准组件的锁定表保存在服务端内存中，世界重启后清空
- 升级可直接覆盖，旧存档与旧绑定记录兼容

---

## 1.0.2

### 新增

- **高级显示链接器**：界面、目标绑定、写入行等行为与机械动力原版显示链接器完全一致，但**每刻自动刷新**，不需要接高频红石信号（无序合成：显示链接器 + 集成电路）
- **「次方根」积木**：给定次数与数值求根，负数只有奇次根有解
- **「书写计时」积木**：单位只有刻 / 秒 / 分，输出「数值 + 单位」的原样时长，不折算成刻
- **「计算」积木新增「取模」**

### 改进

- **带单位的数值**：数值可以携带单位参与运算，乘除会得到复合单位（如 `RPM·s`、`RPM/s`），平方得到 `²`
- **时间 / 角度运算兼容带单位数值**：按写入时的单位回算结果（如 5 游戏分 ÷ 2 = 2.5 游戏分），不会被悄悄换算成刻
- **「等待」「红石发送时长」**：可以直接吃带单位的时长，在接收端再换算成刻
- 玩家手册与 7 种语言的积木帮助文本同步更新

### 说明

- 高级显示链接器的灯泡为模型内的静态贴图，不会像原版那样在每次刷新时闪烁；刷新本身与接高频红石的原版一致
- 升级可直接覆盖，旧存档兼容

---

## 1.0.1

### 新增

- 日语（ja_jp）
- 韩语（ko_kr）
- 俄语（ru_ru）
- 繁体中文 · 台湾（zh_tw）
- 繁体中文 · 香港（zh_hk）

### 说明

本版本只补充本地化，玩法与 1.0.0 完全一致，可直接覆盖升级。

---

## 1.0.0

首个正式版本。

- **CB电脑**：积木编程，共 11 类积木（事件、控制、数据、运算、机械动力、广播、局域网、互联网、显示、航空学、声音）
- **CB拓展器**：6 个模块槽，9 种模块卡与硬盘
- **机械动力联动**：CB编程齿轮箱、智能转速控制器、无线红石收发、仓储查询与打包机发货
- **通信**：本机广播、局域网、全服互联网、聊天框收发
- **显示与声音**：无线显示器、CB音响、讲解石、网络音乐
- **航空学联动**：导航台坐标、距离与方位
- **配套玩法**：捏塑创生之手、超级烈焰人、磁石挂件与绑定指南针
