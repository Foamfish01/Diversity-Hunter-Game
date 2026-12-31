# Polaris Manhunt

<img src="resources/assets/diversityhunter/textures/polaris.png" width="96" alt="Polaris Manhunt 北极星与追逐箭头">

**为 Minecraft Java 版打造的高度可自定义猎人游戏。** 你可以让一名逃生者进入下界就获胜，也可以要求半数逃生者抵达末地。每队的装备、效果、生命数和追踪权限由管理员设定，玩家可以保存配置、调整 HUD 布局和阵营配色。

**[下载正式版](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/latest) · [专用服换图指南](server/README.md) · [实测范围](docs/testing.md)**

## Preview 7 语音版 · 0.2.0-preview.7-voice.1+team.3

[下载本次预览版与服务端更新包](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/tag/v0.2.0-preview.7-voice.1%2Bteam.3)。本版支持队伍状态查看、潜行限时显示和赛后自动备份换图。使用 [GitHub Actions 构建](https://github.com/Foamfish01/Diversity-Hunter-Game/actions/workflows/build.yml) 时，选择对应提交的成功运行，在 Artifacts 中下载 Polaris-Manhunt，解压后只安装与游戏版本和加载器匹配的一个 JAR。下方正式版下载表仍指向 0.1.0。

![准备大厅与阵营卡片](docs/buttons-lobby.png)

进入世界按 **H**。点击阵营名称选队，再点一次取消，观战也可以这样切换。点已选阵营的头像可查看本队成员和初始配置。名牌、Tab 和聊天昵称使用阵营颜色，默认猎人红、逃生者蓝、观战白。取消选队后恢复原色。按 Esc 返回上一级，在大厅按 Esc 关闭。

## 比赛中查看队友

正式开局后，猎人和逃生者按 **H → 队友**，可查看本队其他在线玩家。左边显示头像和当前血量 / 最大血量，额外吸收值用加号标出。点击头像或名字切换队友，每页最多五人。右边是护甲、副手、背包和快捷栏，高亮格为主手。物品格只读，叠放数量和耐久条直接显示在格内。

底部显示所选队友当前的效果、等级和剩余时间，超过三项可翻页。打开面板时约每秒更新血量、效果和物品。点「刷新」重新获取名单。观战者和已出局的玩家不能查看。服务端和客户端都更新后可使用图形面板，原版客户端可输入 `/polaris`，点击「队友」后手动刷新。

[比赛入口](docs/teammates3-match.png) · [队友物品栏](docs/teammates3-inventory.png)

## 队内语音与聊天

按 **H → 比赛规则**，管理员可在开局前分别切换「队内文字」和「队内语音」。原版对话框里也有这两个选项，默认均开启。

- 选队后，在聊天框直接发消息只发给本队。用 **`/g 消息`** 或 **`/all 消息`** 发一条全服消息，下一条仍走队内频道。原有 `/polaris all 消息`、`/dhg all 消息` 继续可用。原版私信和系统公告不受影响。
- 猎人、逃生者和旁观者分组。被淘汰的玩家进入观战频道，比赛中途加入的旁观者也在该组。结算后按大厅当前选队恢复。大厅未选队时使用全服文字和常规语音。
- 语音组跟随阵营，无需手动建组。语音开关不改变个人静音状态。未安装语音模组也可使用队内文字。队内消息仍会进入服务器的正常聊天日志。

多人语音需要服务器和参与通话的客户端安装对应版本的 [Simple Voice Chat](https://modrinth.com/plugin/simple-voice-chat/versions) 与 Polaris Manhunt。服主应保持 [分组配置](https://modrepo.de/minecraft/voicechat/wiki/server_config) 中的 `enable_groups=true`，并按 [语音服务器指南](https://modrepo.de/minecraft/voicechat/wiki/server_setup) 配置 UDP 端口。若语音服禁用了分组，队内语音会暂停，避免把队内发言切换到附近语音。

## 界面设置

安装 Fabric 版 [Mod Menu](https://modrinth.com/mod/modmenu) 后，从主菜单或暂停界面打开「模组」，搜索 Polaris，选择「Polaris Manhunt · 猎人游戏」，点击右上角的[配置按钮](docs/buttons-menu.png)。进入安装了对应版本 Polaris Manhunt 的世界后，还能从这里打开比赛面板。比赛规则由房主或服务器保存，权限检查与 H 面板一致。

在「编辑布局」里直接拖动罗盘和玩家标记。滚轮、右下角手柄或加减键调整大小。标记默认跟随罗盘，单独拖走后可独立缩放。Tab 切换选中项，方向键微调，Shift 加速，按住 Alt 拖动可暂时关闭居中吸附。Enter 保存，Esc 放弃并返回。[查看布局编辑器](docs/buttons-layout.png)

在「外观」里调整界面大小，范围为 [50%](docs/buttons-min.png) 至 120%，每次调整 5%。点击百分数恢复[默认 80%](docs/buttons-default.png)。罗盘大小单独调整。液态与磨砂玻璃各有浅色和深色，使用小米 [MiSans](https://hyperos.mi.com/font/zh/download/)。简约模式采用方形边框和 Minecraft 原生像素字。主题色和两队配色可以分别调整。

在「外观」页点击「配置文件夹」，可打开当前实例的 `config/polaris-manhunt/`。首次启动时会生成 `client.json`，自动导入原来的 `config/diversityhunter-hud.properties` 并保留原件。已有 JSON 时优先使用它。手动编辑前请退出游戏，保存后重新启动。

- `appearance.size` 控制面板大小。配色使用六位十六进制字符串，例如 `"2855BF"`。
- `compass` 保存罗盘、标记和自定义布局。`xaero.opponents` 控制地图对手显示。
- JSON 无法解析时，会在同目录备份为 `client-invalid-*.json` 再恢复默认设置。遇到不支持的配置版本会保留原文件并暂停写入。

点「胜利目标」选择条件，再设定人数或百分比。点「保存目标」后生效，返回会放弃本次修改。原生对话框同样支持输入 `2` 或 `50%`。新版目标与选队逻辑需要房主或服务端也安装本次预览版。

[简约大厅](docs/simple.png) · [界面设置](docs/buttons-default.png) · [深色液态](docs/buttons-dark.png) · [浅色磨砂](docs/frost-light.png) · [深色磨砂](docs/frost.png) · [胜利目标](docs/goals.png) · [效果配置](docs/effects.png)

## 三步开局

1. 在服务器的 `mods` 文件夹放入与游戏版本、加载器匹配的 **一个** JAR。使用 Java 25，Fabric 版无需额外安装 Fabric API。单人存档或局域网世界由房主安装。
2. 客户端也装上对应 JAR 后，进入世界按 **H** 打开可点击 HUD。只装服务端时，玩家可以输入 **`/polaris`** 用原生对话框操作。旧指令 `/dhg` 和 `/dhg hud` 仍可用。`/polaris hud` 会请求 HUD，在未安装客户端模组时回退到原生界面。
3. 玩家选择猎人或逃生者后点击「准备」。观战和未选队者无需准备。两队各至少有一名在线玩家。全员准备后由管理员点击「开始比赛」并确认，屏幕中央出现 5 秒倒计时和提示音。显示「开始！」时才发放装备、应用效果并启动比赛计时。

### 准备与阵营预览

点击「预览」查看本队装备、效果和队友。装备和队友可分别翻页。只有管理员能修改配置。

![逃生者装备、效果与同阵营成员](docs/buttons-team.png)

普通玩家选队后点击右下角「准备」，再点同一位置可取消准备。点击「在线名单」可查看准备状态。参赛的管理员也需要准备。换队、退队、断线或比赛结束会清除准备状态。

管理员可点击「强制开始」并再次确认，跳过准备检查。双方人数、达标要求、重生和背包检查仍然生效，倒计时仍为 5 秒。倒计时中按 H 或输入 `/polaris` 可以取消准备，管理员也可取消倒计时。参赛者取消准备或离线会中止倒计时，需要管理员重新发起。观战者离线不影响开局。

**权限**由服务端检查。具有 `COMMANDS_GAMEMASTER` 权限的玩家可以管理比赛，原版默认对应 OP 2 级及以上。普通玩家可选队、查看规则和名单、使用获准的追踪功能。比赛中锁定队伍与配置，管理员可以手动结束，回到大厅修改。

## 版本下载

下表链接指向 0.1.0 对应的单个模组文件。三个加载器各用自己的包，请勿混装。每个包限定一个正式游戏版本。

| Minecraft | Fabric | Forge | NeoForge |
| --- | --- | --- | --- |
| 26.4.1 | [Fabric](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.4.1-fabric.jar) | [Forge](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.4.1-forge.jar) | [NeoForge](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.4.1-neoforge.jar) |
| 26.4 | [Fabric](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.4-fabric.jar) | [Forge](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.4-forge.jar) | [NeoForge](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.4-neoforge.jar) |
| 26.3 | [Fabric](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.3-fabric.jar) | [Forge](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.3-forge.jar) | [NeoForge](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.3-neoforge.jar) |
| 26.2 | [Fabric](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.2-fabric.jar) | [Forge](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.2-forge.jar) | [NeoForge](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.2-neoforge.jar) |
| 26.1.2 | [Fabric](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.1.2-fabric.jar) | [Forge](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.1.2-forge.jar) | [NeoForge](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.1.2-neoforge.jar) |
| 26.1.1 | [Fabric](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.1.1-fabric.jar) | [Forge](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.1.1-forge.jar) | [NeoForge](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.1.1-neoforge.jar) |
| 26.1 | [Fabric](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.1-fabric.jar) | [Forge](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.1-forge.jar) | [NeoForge](https://github.com/Foamfish01/Diversity-Hunter-Game/releases/download/v0.1.0/DiversityHunterGame-0.1.0-mc26.1-neoforge.jar) |

后续正式版需重新编译和验证。此版不声明对快照、预发布版和未来版本的兼容性。

## 配置比赛

| 设置 | 行为 |
| --- | --- |
| 穿过任意传送门 | 逃生者实际通过传送门跨越维度时计入。普通跨维度指令不计为穿门。 |
| 进入下界或末地 | 两个独立选项。开局后进入目标维度时计入，管理员跨维度传送也会生效。 |
| 击杀末影龙 | 默认目标。龙死亡时，在末地存活的逃生者需达到所设门槛。允许用床等方式屠龙，不限制最后一击。 |
| 达标条件 | 1 至 1000 人，或 1% 至 100%。按开局时在线逃生者总数向上取整并锁定，3 人的 50% 为 2 人。穿越和抵达目标按不同玩家累计。 |
| 生命与重连 | 默认猎人无限生命，逃生者 1 条命。两队分别可设 0 至 100，0 为无限。离线默认保留 90 秒，可设 0 至 3600 秒，超时出局。 |
| 时限 | 默认不限时，可设 1 至 1440 分钟。超时猎人胜。 |
| 装备与效果 | 两队独立设置，支持图标选择、手动输入、自定义是否在重生时再次发放。 |
| 追踪 | 可选双方追踪、仅猎人或关闭。附近提示的半径默认 64 格，可设 1 至 4096 格。 |
| 赛后重启 | 默认关闭。启用后先宣布胜方，等最后一人离开再计时。连续空服默认 15 秒，可设 5 至 300 秒。有人回来就重新等。 |

逃生者全部出局或已无法凑齐达标人数时猎人胜。猎人全部出局时逃生者胜。未选队者和中途加入者观战。开局时参赛者切换到生存模式，结算时恢复原游戏模式。顶部进度条展示计时、目标和剩余人数。

逃生者默认一条命。耗尽生命且对局仍在进行时自动重生为旁观者，白色昵称后有红色 ✖。主动观战没有叉。按住 Tab 临时收起罗盘、标记与比赛条，名单最多显示 100 名在线玩家。结算清除出局标记。[查看名单与聊天](docs/tab-eliminated.png)

### 物资与效果

![两队独立的开局配置](docs/kit.png)

管理员在阵营卡片下方打开「装备与效果」。用名称或 ID 搜索，滚轮在所在区域翻页。左键单击取一个，按住 Shift 取一组，按住左键拖到右侧指定格子即可放下。物品按实际堆叠上限取用。右侧格子可拖动交换或合并，右键移除。点击效果可编辑等级与时长，最长 432000 秒。拖出格子松手或按 Esc 取消拖动。

进入「我的预设」，输入名称并点击「保存当前配置」。[预设页](docs/loadouts.png)同时保存当前阵营的物品、数量、位置和状态效果。载入后可继续编辑，点「保存配置」才会应用到比赛。猎人和逃生者可使用同名预设，保存在当前实例的 `config/diversityhunter-presets.properties`。预设中的位置只用于编辑器排布，开局仍按顺序发放。

原生对话框保留「常用物品」「常用效果」和文本输入。

- 物品示例为 `stone_sword*1,bread*8`。每一项的数量不能超过该物品的单组上限，最多 24 项。
- 效果示例为 `speed*1*30,haste*2*60`，数字依次为等级和秒数。每队最多 12 项。省略等级和时间时默认 I 级、60 秒。
- 两栏都支持完整命名空间、中文逗号和留空。仅在点击「保存配置」后生效。每栏上限为 400 字符。

**建议使用独立比赛世界。** 开局保留原背包并追加物资。结算会清理在线玩家背包中的追踪指南针，不回滚物品、药水或地形变化。反复在同一张地图开局时，请留意物品累积。关闭重生补给可减少与死亡掉落规则叠加的影响。

### 顶部罗盘

选队后关闭面板，顶部显示朝向和同维度的队友。对手标记在开局后按管理员选择的「双方追踪」「仅猎人追踪」或「关闭追踪」显示。阵营颜色与昵称设置一致。玩家集中在同一方向时，优先分两行显示较近的玩家，其余保留方位点。按 Tab 或 F1 暂时隐藏罗盘。

按 **H → 齿轮 → 罗盘**。罗盘和玩家标签自动沿用「外观」中的材质、明暗、字体与不透明度。拖动滑条把罗盘单独缩放至 60% 至 160%，也可用滚轮或加减按钮微调，点百分比恢复 100%。预览用自己的头像。队友、对手、头像、昵称和距离可分别开关。[罗盘设置](docs/buttons-compass.png) · [多人标记示意](docs/compass.png)

### Xaero 地图联动

在客户端安装 [Xaero’s Minimap](https://modrinth.com/mod/xaeros-minimap) 或 [Xaero’s World Map](https://modrinth.com/mod/xaeros-world-map) 及对应依赖后，罗盘设置会出现「Xaero 地图对手」。此开关独立于顶部罗盘。Xaero 的原生追踪玩家显示也要开启，具体头像样式、标签和世界内标记由地图模组控制。

要使用潜行限时显示，房主或服务器与客户端需同时更新到本版。比赛开始后，允许追踪的玩家会收到同维度存活对手的方块坐标。Xaero 按玩家 UUID 显示头像，联动不创建永久路标。客户端关闭显示只影响本机绘制，要停止分发位置，请由管理员在比赛规则中关闭追踪。潜行后立即隐藏。连续潜行 **30 秒** 后，罗盘、追踪指南针和 Xaero 地图显示该玩家 **3 秒**，持续潜行到第 60、90 秒时重复。站起即恢复正常显示，再蹲下重新计时。隐身、跨维度、阵营和追踪权限限制仍有效。客户端对兼容的 Xaero 小地图附近实体雷达也做隐藏处理。其他模组独立提供的坐标或手工路标不受此规则控制。[潜行中](docs/sneak-hidden.png) · [短暂显示](docs/sneak-visible.png) · [再次隐藏](docs/sneak-after.png)

[小地图](docs/xaero-mini.png) · [世界地图](docs/xaero-world.png)（单人客户端的模拟对手）

### 指南针

持有追踪指南针时，指针默认指向同维度最近的存活对手。手持时可见名字、距离、附近人数，右键空处可以打开按距离排序的分页名单。点击名字锁定，或切换为自动追踪。锁定对象离开当前维度时暂时追踪最近对手，同维度无对手时停止指向。丢失指南针后会在有背包空位时补发。

<details>
<summary>查看原生对话框实机截图</summary>

![输入 /polaris 打开的原生对话框](docs/dialog.png)

</details>

## 服务端与开发

- 追踪计算按维度进行。顶部罗盘、地图位置和物品指南针共用一次计算，玩家位置、可见性和规则未变时复用上次结果。只有打开目标名单才按距离排序。详见[升级说明](server/README.md)和[测试条件](docs/testing.md)。
- 独立服设置保存在 `config/diversityhunter.properties`，单人和局域网设置保存在世界目录内。重新开服保留设置，正在进行的比赛不会续局。
- **赛后备份并换种子**。使用更新后的 [arena.py](server/arena.py)，在原 Java 启动命令前加 `python arena.py --reset-world --`。决出胜负并连续空服后，正常停服，压缩旧世界到 `backups/`，校验通过后更换种子重新开服。想保留原世界重启时改用 `--keep-world`。见[专用服指南](server/README.md)。
- 构建需要 JDK 25 和 Python 3.12+。设置 `JAVA_HOME` 后在仓库根目录执行下面的命令。第一次构建需要联网下载官方游戏文件与编译依赖。

```sh
python build.py
python tests/check.py
```

单版本构建可用 `python build.py 26.4.1`。完整包校验需先构建全部版本。输出目录为 `dist/`。构建器根据 `versions.json` 校验下载文件，按游戏版本选择 API 分支。分发包包含模组类、元数据和界面资源，不含游戏文件、用户存档或服务器地址。

本项目为非官方 Minecraft 模组，与 Mojang 或 Microsoft 无隶属、授权或认可关系。
