![BioTech 无限演化，铂金捕蝇草构型示意](assets/flytrap.png)

# BioTech · 无限演化

**给旧机器留个位置。** 在 GT New Horizons 里种下第一粒小麦，给用过的筛选机刻上铭牌。等工厂升到 EV，把它装进一株五层高的铂金捕蝇草，让它继续参与生产。

**[下载 0.2.0-preview.4-chapter1.1](https://github.com/skyc10/BioTech/releases/download/v0.2.0-preview.4-chapter1.1/BioTech-0.2.0-preview.4-chapter1.1.zip)**　·　[安装与上手](INSTALL.md)　·　[版本说明与校验值](https://github.com/skyc10/BioTech/releases/tag/v0.2.0-preview.4-chapter1.1)

第一章「万物有种」加入四种野生植物、CropsNH 作物卡和团队图鉴。去湿草地找银丝草、树干找琥珀藤、潮湿洞穴找灯芯苔、海岸沙地找盐生芦。可制作线、藤胶梯、苔灯，并在 LV 阶段提盐。

适用于 GTNH 2.9.3。请用新世界测试，客户端和服务端必须同版。尚未验证游戏内画面、旧档、多人联机及完整生存流程。

适用 **GTNH 2.9.3** 和 **Minecraft 1.7.10**。这是独立开发的非官方附属模组。请用整合包副本和新存档试用，解压后只把 JAR 放进 `mods`。联机双方需要同一版本。

## 拿到主控，先试这四个键

在背包或 NEI 里搜 **双生莲**，把鼠标停在「奇美拉研究院 · 冰火双生莲」上。

| 操作 | 可以看到什么 |
| --- | --- |
| 按住 **Shift** | 结构尺寸、材料和仓口。单方块工位显示放置与操作步骤。 |
| 按住 **Alt** | 运行条件、性能和限制。先松开 Shift。 |
| 松开修饰键，按 **R** | 主控本身怎么做。 |
| 松开修饰键，按 **U** | 有本机图时默认先看「BioTech · 立体装配」。在模型里悬停主控再按一次 U，切到本机工序。 |

**转一转模型**　左键拖动旋转，滚轮缩放，Shift 加滚轮切层，右键复位。「备料」列出图中部件，点部件查配方。在备料列表里直接滚轮切层。

**看到工序却没看到图？** 先确认装的是 `0.2.0-preview.4-chapter1.1`。自定义标签排序可能改变首屏，可手选「BioTech · 立体装配」或点工序页的「3D」。没有本机图的工位会先显示工序。改过键位时，用 NEI 实际绑定的配方键和用途键。

[图解双生莲前排六件与放样步骤](INSTALL.md#双生莲的图怎么读)　·　[从种子开始](INSTALL.md#第一粒种子)　·　[试做一批铂盐](INSTALL.md#第一批铂盐)

## 从哪儿开工？

| 你的工厂 | 先做什么 | 在游戏里查 |
| --- | --- | --- |
| 刚开荒 | 用两粒小麦种子、一本书、一张纸和三块橡木台阶做种子图鉴台。另备两粒，一粒做 LV 培养盆，一粒右键登记后播种。 | `/biobook path` 查团队下一步 |
| 已到 EV | 备齐捕蝇草的框架、玻璃、花茎、主控和五个仓口。在地面标出主控的位置，再逐层搭建。 | `/biobill plan set T02` 查备料，`/biobill run EV` 查第一单 |
| 有 ZPM 蜂群调度器 | 留下调度器和三个仓口，向南扩建 UV 吞噬花。只需添吞噬花、UV 能源仓和一条 LV 输出总线。 | `/biobill plan add swarm` 只算新增件 |

在工序页点「路线」可以沿着原料和产物找下一台设备。工序中的平均产量只供估算，备仓请按最大产量计算。

举个例子，准星指向地板输入 `/biolayout T02 south above`，上方一格就是捕蝇草主控，正面朝南。输入 `/biolayout layer 0` 从底层搭起，`/biolayout next` 查看下一处缺件或错位。输入 `/biolayout off` 收起线框。放样只在本机显示，成型与生产由服务端判定。

## 一片叶能省多少时间？

让捕蝇草保持默认设置，先不装筛选机、不启用天赋。用独立总线供应 CropsNH 的 Platina 叶，**先放叶，再投粉**。

| 同样加工 4 份铂盐粉 | 生产刻 | 20 TPS 下的工时 | 功率 | 批次耗电 |
| --- | ---: | ---: | ---: | ---: |
| 不供叶 | 600 | 30 秒 | 120 EU/t | 72,000 EU |
| 供 1 片叶 | 480 | 24 秒 | 120 EU/t | 57,600 EU |

每批少用 **6 秒和 14,400 EU**。精制铂盐粉沿用原配方的随机判定，供叶不会提高掉率。缺电时保留进度，输出塞满时留住待交付的物品。

## 这个版本可以玩到哪里？

- 设备手册覆盖 ULV 到 MAX 的 15 个阶段。输入 `/biobook` 翻阅，`/biobook path en` 打开英文引导。部分阶段仍在扩充。
- 22 套装配图可在世界中对位，六种扩建支持扣除已有设备。清单按旧厂已搭好来计算，请先核对位置和朝向。
- 可用 115 种建筑方块给厂房配色。装饰定位块不能替代 GT 仓口。
- 部分工位支持短时值守，输入 `/biowatch` 查看。值守补仓后，有些工位仍需用木棍向原机送料。

这是预览版。客户端操作、多人联机、完整生存流程和长期存档兼容性仍待玩家验证。请保留备份，遇到问题可以在 [Issues](https://github.com/skyc10/BioTech/issues) 留下版本、最短复现步骤和已遮住个人信息的截图。

## English

BioTech is an unofficial addon for GT New Horizons 2.9.3 on Minecraft 1.7.10. Catalogue your first crop, put an old sifter back to work and feed Platina leaves to a living platinum recovery line. [Download the player ZIP](https://github.com/skyc10/BioTech/releases/download/v0.2.0-preview.4-chapter1.1/BioTech-0.2.0-preview.4-chapter1.1.zip) and follow the [installation guide](INSTALL.md#quick-install). Use a fresh world and keep your regular saves backed up.

Enter `/biobook path en` to see your team's next goal. Search for **Twin Lotus** in NEI. Hover over the controller and hold **Shift** for setup or **Alt** for operating limits. Release both, then press **R** for crafting or **U** for uses. If a local model is available, look for **BioTech · 3D Assembly**. Drag to rotate, scroll to zoom, Shift-scroll to change layers and right-click to reset. Hover over the controller in the model and press **U** again for operating steps.

The Twin Lotus diagram shows six required front-row blocks and an optional base underneath. Build and power the blast furnace and vacuum freezer separately. In the parts list, click a component for its recipe.

Aim at a floor block and enter `/biolayout T02 south above` to preview a south-facing flytrap. Use `/biolayout off` to hide the overlay.

[同版可构建源码 · Corresponding source ZIP](https://github.com/skyc10/BioTech/releases/download/v0.2.0-preview.4-chapter1.1/BioTech-0.2.0-preview.4-chapter1.1-source.zip)

## 构建 · Build

使用 JDK 25 运行 Gradle。第一次构建需下载工具链和依赖。在根目录执行以下命令，生成 Java 8 字节码。

Use JDK 25 as the Gradle JVM. Allow the wrapper and GTNHGradle to resolve the pinned toolchains and dependencies on first use. Run from this directory. The compiled mod targets Java 8 bytecode.

**Windows PowerShell**

```powershell
$env:VERSION = '0.2.0-preview.4-chapter1.1'
.\gradlew.bat --max-workers=4 build
```

**Linux**

```sh
VERSION=0.2.0-preview.4-chapter1.1 ./gradlew --max-workers=4 build
```

Run `java tools/CoreCheck.java` with JDK 17 or 25 for the included independent batch and geometry tests. Source layout follows `src/main/java/biotech`. Game-independent rules live in `core`, display data in `presentation`, and portable layouts in `content/plan`. GTNH bindings, concrete materials and optional integrations are separate. Default game content is in `src/main/resources`.

## 安装 · Installation

关闭游戏，备份存档和配置。在独立 GTNH 2.9.3 实例的 mods 目录中只装一份 `build/libs/biotech-0.2.0-preview.4-chapter1.1.jar`。多人游戏两端须使用相同版本。建议新建世界。不要装开发包或源码包。

Install only the regular reobfuscated JAR named above in a separate GTNH 2.9.3 instance. Use the same version on both sides. Start with a new world. Obtain Minecraft and the modpack separately.

## 许可 · Licensing

BioTech 自有代码采用 [GPL-3.0-or-later](LICENSE)。构建样板及外部依赖保留各自的许可。详见 [NOTICE](NOTICE)。

BioTech's original code is provided under the GNU GPL version 3 or later, without warranty. See [LICENSE](LICENSE), [NOTICE](NOTICE) and [third-party notices](gradle/credits).
