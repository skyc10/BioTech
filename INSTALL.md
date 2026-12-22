# BioTech · 无限演化　安装与上手

**0.2.0-preview.2** · GTNH 2.9.3 · Minecraft 1.7.10

这是非官方附属模组的公开预览版。请用独立实例和新世界体验。预览期间配方和存档格式可能变化，尚未验证长期存档与真人联机。

## 安装这一个文件

1. 准备 GT New Horizons **2.9.3** 的 Java 17–26 发行版，建议使用 Java 21。先确认原包能正常启动。保留整合包原有模组和配置。
2. 退出游戏并关闭测试服务器。备份原实例和世界，在副本中操作。将副本里其他版本的 BioTech 移到实例外。
3. 解压 `BioTech-0.2.0-preview.2.zip`。只将 `mods/biotech-0.2.0-preview.2.jar` 放入该实例的 `mods` 目录，确保只有一份。不要把整个 ZIP 放进去，也不要再套一层 `mods`。
4. 单人只装在客户端。联机时，服务端与所有客户端各装同一份 JAR。无需额外的界面库、建筑工具或配置文件。
5. 启动后在主菜单的 **Mods** 中确认 BioTech 版本。进入新世界，在聊天栏输入 `/biobook`，用 `/biobook path` 查看团队下一步。输入 `/biobook EV en` 可直接翻到英文 EV 手册。

## 第一粒种子

用生存模式，在 NEI 搜索 **种子图鉴台**，悬停后按默认键 **R** 查看配方。工作台使用普通未改名材料。

| 左 | 中 | 右 |
| --- | --- | --- |
| 空 | 纸 | 空 |
| 小麦种子 | 书 | 小麦种子 |
| 橡木台阶 | 橡木台阶 | 橡木台阶 |

从图鉴台到第一株小麦共备 4 粒种子。图鉴台用掉 2 粒，LV 的 **初始之种培养盆** 用掉 1 粒。拿最后一粒右键图鉴台登记，再用它播种。

在盆正东一格准备耕地，耕地比盆低一格，让植株与盆同高。成熟后留两格背包空间，松开潜行键，空手右键培养盆，亲自捡起掉落的小麦。看到「已记录首次收获」后手动补种。只捡种子或从箱子里拿小麦都不算首收。

## 从方块查产线

- 在 NEI 悬停物品，默认按 **R** 查配方、**U** 查用途。看工序页里的「路线」，可继续查下游设备。工作台合成和工位操作分开列出。
- 输入 `/biobill plan set T02` 查捕蝇草整机用料，`/biobill run EV` 单独查开工原料。若已有蜂群调度器和配套三仓，`/biobill plan add swarm` 只算升级吞噬花的三件新增设备。扩建清单假定原厂已装好，请另行核对现场。
- 准星对准地板输入 `/biolayout T02 south above`，主控放在地板上方一格，朝南，结构向北展开。已有主控时瞄准它输入 `/biolayout T02`。输入 `/biolayout layer 0` 查看底层，逐层搭到第 4 层。输入 `/biolayout next` 定位下一处差异，`/biolayout off` 关闭。放样不会改动世界。

## 第一批铂盐

已有 EV 设备的玩家可以直接体验 **铂金捕蝇草**。输入 `/biobook EV`，点「查看五层装配图」。按俯视图放置 34 个捕蝇草框架、9 块捕蝇草玻璃、4 节捕蝇草花茎和 1 个主控。中间图重复三层，点号处必须留空。

- 使用两台独立的普通 GT 物品输入总线，分别给原料 I 和供叶 L。另装普通物品输出总线 O、能源仓 E、手动维护仓 M 各一个。五个仓口的所有者都要在主控所属团队内。不供叶时也要装好 L。
- 先完成维护，清空并解锁输出。四份粉一批，每批都要给精制铂盐粉预留 **36 份**空间。按能源仓额定电压安全供电。更换低压仓之前先断开电源并调低电压，过压可能炸机。
- 以 EV 能源仓、无天赋、未装器官和稳定供电为例。L 留空，在 I 一次投入 4 份标准铂盐粉，基础工时为 600 刻。等本批结算，取走产物并确认「供叶加速」已开启。先往 L 放 1 片 Platina 叶，再向 I 一次投入 4 份粉，工时降为 480 刻。两批均为 120 EU/t。产物随机，可能为零。

## 常见问题

- **找不到模组**　检查启动器实际打开的实例、JAR 所在层级和重复版本。下载页自动生成的 Source code 压缩包不能安装。
- **打不开手册**　先关闭其他窗口，清空鼠标拖拽物品再试。输入 `/biobook path` 查进度，英文用 `/biobook path en`。
- **装了仓口仍不成型**　核对仓口型号、朝向和净空。建筑用定位块不能替代真实仓口。
- **想退回旧版**　关服并退出客户端，恢复安装前备份。请勿在移除模组后直接加载已有 BioTech 方块的存档。
- **反馈问题**　附整合包与模组版本、单人或联机、最短复现步骤及裁剪后的截图。请遮住个人信息，不要上传整份日志或存档。

## Quick install

Use a fresh GTNH 2.9.3 instance for Minecraft 1.7.10 and back up your worlds. Extract the ZIP and copy only `biotech-0.2.0-preview.2.jar` into `mods`. For multiplayer, install the same JAR on the server and each client. Start a new world and type `/biobook path en` for your next objective or `/biobook EV en` for the flytrap guide. This is an unofficial early preview. Long-term saves and multiplayer have not been verified.

## 源码与许可 · Source and license

BioTech 自有代码采用 GPL-3.0-or-later。许可和声明见 JAR 内的 `META-INF/biotech`。同版源码可在 GitHub 的 skyc10/BioTech 发布页下载。

Corresponding source is available in the same release as `BioTech-0.2.0-preview.2-source.zip`. The game and third-party mods are distributed separately.
