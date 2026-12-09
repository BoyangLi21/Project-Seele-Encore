# 游戏内指令

全部指令都在 `/seele` 下，只由 `src/main/java/com/projectseele/visual/SeeleCommands.java` 注册一次。根节点不设权限，每个一级子指令各自设权限：

- **玩家指令**：不需要 OP。处理器仍按原规则检查 NERV 通行证、机体归属、所在位置等。
- **管理员指令**：需要 OP（权限等级 2）。
- **开发指令**：需要 OP，而且只在开发构建里存在（JVM 参数 `-Dprojectseele.developerCommands=true`，或任意 `-PregionalBuild`）。

机体编号：NERV 机体写 `0|1|2`（零号机、初号机、二号机），`/seele eva` 还接受 `unit00`、`rei`、`all` 这类写法；UN 机体写 `un0|un1`。

新指令不要再单独注册 `seele` 根：在所属的类里写一个返回 `LiteralArgumentBuilder` 的方法，再挂到 `SeeleCommands`，权限写在挂接处。

## 玩家

| 指令 | 作用 |
|---|---|
| `/seele call [联络人]` | 接通指挥通信，默认美里；可写美里、律子、冬月、摩耶或 misato、ritsuko、fuyutsuki、maya。条件与 O 键相同 |
| `/seele route <目的地>` | 在总部公共通道里步行引导；`/seele route stop` 停止 |
| `/seele sortie status` | 当前作战简报 |
| `/seele sortie select <sachiel\|shamshel\|ramiel\|gaghiel>` | 选择作战 |
| `/seele sortie begin` | 开始已选的作战 |
| `/seele sortie retry` | 作战失败、机体和装备回收后，用同一批机体重试 |
| `/seele sortie cancel` | 结束作战并回收机体 |
| `/seele sortie support <0-4> <player\|npc>` | 追加支援机体：0–2 为零号机、初号机、二号机，3–4 为 UN-00、UN-01 |
| `/seele sortie collect <0\|1>` | 空手站在已回库的机体旁，领取待归还的装备 |
| `/seele cannon raise` | 升起屋岛固定炮 |
| `/seele cannon release` | 解除自己驾驶的机体对固定炮位的占用 |
| `/seele synch start\|abort` | 坐进实验栓后，请本槽技师开始或中止同步测量 |
| `/seele hangar door open\|close\|status <0\|1\|2>` | 机库后门应急开、关和查看状态 |
| `/seele recover <0\|1\|2>` | 本次出动的操作员申请地下回收 |
| `/seele crew [status]` | NERV 六个岗位的认领情况 |
| `/seele crew claim <岗位>` | 认领岗位：commander、operations、magi、unit00、unit01、unit02 |
| `/seele crew ready\|standby` | 把自己的岗位设为就绪或待命 |
| `/seele crew release` | 释放自己的岗位 |
| `/seele crew clear <岗位>` | 清除失效的岗位认领（需 OP） |
| `/seele un phone` | 打开联合国战略运输通信界面 |
| `/seele un status` | 两台 UN 机体和运输机的状态 |
| `/seele un deliver <un0\|un1> <x> <z>` | 呼叫运输机把机体投放到 X、Z 附近可承载的地面 |
| `/seele un recover <un0\|un1>` | 回收机体：已在库外接应平台就直接入库，否则呼叫运输机送回 |
| `/seele un dock <un0\|un1>` | 机体在库外接应平台时，由地面载台送回库位 |
| `/seele un cancel <un0\|un1>` | 取消运输；已起飞的机体先安全返回基地 |
| `/seele un board <un0\|un1>` | 走到机体附近后接入它的插入栓 |
| `/seele un hangar status\|drain\|door\|fill <un0\|un1>` | UN 试验舱状态、排液、舱门、注液，与墙上按钮同一套联锁 |

`/seele un` 整组需要 UN 卫星电话、正在驾驶 UN 机体或 OP。界面按钮仍由 UN 通信界面处理；输入的指令在聊天栏回复。

## 管理员（需 OP）

| 指令 | 作用 |
|---|---|
| `/seele tp [地点]` | 不带参数列出已安装的到达点（可点击），带参数传送过去 |
| `/seele enter` | 传送到 NERV 地面入口 |
| `/seele eva status [机体]` | 三台机体的后勤状态 |
| `/seele eva prepare <机体> [geofront\|surface\|hakone]` | 整备，可指定出口 |
| `/seele eva cancel\|launch\|recover <机体>` | 取消后续操作、发射、回收 |
| `/seele eva reset <机体>` | 抢救用：把机体、插入栓、驾驶员复位到机库 |
| `/seele motion` | 查看 EVA 的移动模型和步态档 |
| `/seele motion legacy\|planted` | 切换移动模型：`legacy` 是 R63 及以前的，`planted` 是 R64 的落脚模型（脚落地不滑，暂时只有初号机）。写进服务器的 `[eva_motion]` 配置，全服生效 |
| `/seele motion jump <0-120>` | 落脚模型的跳跃高度（格，从地面到最高点；机体高 60 格）。默认 90；`0` 用回 R63 的跳（26 格）。写进服务器的 `[eva_motion] jumpHeight` |
| `/seele motion tier A\|B\|C` | 落脚模型的步态档（初号机速度 / 步频）：A 走 32 / 1.35、跑 66 / 2.0；B 走 43 / 1.78、跑 88 / 2.68；C 走 22.6 / 1.25、跑 41.9 / 1.75 |
| `/seele combat` | 查看 EVA 的战斗核心和顿帧方式 |
| `/seele combat legacy\|frames` | 切换战斗核心：`legacy` 是 R63 及以前的，`frames` 是 R64 的帧表核心（每一招一条帧数据，输入有缓冲；暂时只有初号机徒手和持刀）。写进服务器的 `[eva_combat] model`，对全服生效。使徒跟着这个开关：`frames` 下萨基尔缓步走向机体、站定凝视、然后突然出光枪和掌击，会抓住打空的招；拉米尔开火前光聚在朝向目标的一面；身体撞墙砸地有烟尘和声音（不改方块） |
| `/seele combat hitstop tiered\|flat` | 帧表核心下命中时的停顿：`tiered` 按招的轻重分档，`flat` 同 R63 |
| `/seele combat flow on\|off` | 帧表核心下出招的时序和画法：`off` 同原来（客户端追服务器每刻发来的进度，命中时姿态整体定住）；`on` 打开下面除 `kick` 以外的七项。写进服务器的 `[eva_combat] flow` |
| `/seele combat flow clock\|stop\|curve\|fade\|stand\|kick\|step\|body` | 单独开关其中一项：`clock` 客户端按自己的帧时间播招（起手不晚、任何帧率都匀）；`stop` 命中时改成短暂慢放、不丢动作，定格缩短为轻 1、中 2、重 3、终结 4 刻；`curve` 起手、判定、收招之间速度连续，收招不快过采集速度的 1.15 倍；`fade` 招接招时上一招继续走、几刻内淡入下一招（要先开 `clock`）；`stand` 靠近使徒时不摆守势，和平时一样站着（持刀也是站着拿刀），出招从站姿起、收回站姿，被迈步或闪避打断的招用 6 刻过渡到后面的动作（进出站姿和过渡要先开 `clock`）；`step` 踢腿是原来那一脚硬踹，重排了节奏并接上站姿：从站姿换脚（右脚向前、左脚向后），身体压过右脚向前送，左腿从身后带上来踹到头的高度，落在前方，右脚跟上回到站姿；支撑脚落地后不再滑动；目标远时换脚那一步向前带，最多约 15 格，起手按比例最多加 3 刻（7 → 10），取消和闪避窗口顺延；出招时离地的脚从原来踩的位置平滑离开；驾驶者自己的客户端按招式时钟提前一刻移动机体，身体和腿对得上（要先开 `curve` 和 `clock`）；`kick` 不在 `on` 里，要单独点名：把硬踹换成 R64 新做的正蹬（站姿起、提膝、蹬出、收膝、落回原地，支撑脚不动；和 `step` 一起时是先迈一步约 10 格再蹬），留作对照（要先开 `curve`）；`body` 徒手换成初号机自己的打法：轻键是扑击 → 膝撞 → 双拳砸（原来是刺拳 → 直拳 → 刺拳 → 双拳砸），跑动中按轻键是用肩膀冲撞；蹲着和趴着的出拳不变（要先开 `stand`、`curve`、`clock`、`step`） |
| `/seele armament deploy\|recall [rifle\|sword]` | 升起或收回武器井（零号机的盾井 R66 起填平作直升机坪，盾只在屋岛山顶的盾架领取）；不写类型时操作 128 格内最近的一座。有备用武器楼的世界里，`rifle` 是离下令的人最近的一栋楼；城市正在升降时请求会记下，停稳后展开（见 `docs/ARMAMENT_TOWERS_R64.zh.md`） |
| `/seele armament status` | 最近兵装升降站或备用武器楼的状态 |
| `/seele city status` | 第三新东京市升降状态 |
| `/seele city raise` | 楼群升回地表（原 `tokyo3 restore`） |
| `/seele city lower` | 楼群降入地下（原 `tokyo3 retract`） |
| `/seele city recover` | 升降被中断（崩溃、断电）后停在故障状态时，从中断的那一步重做 |
| `/seele lilith spear` | 终极教条里朗基努斯之枪现在的显示方式 |
| `/seele lilith spear auto\|present\|removed` | `auto`（默认）按剧情：战役完成第 22 集"鸟天使"之前插在莉莉丝胸口，之后取走；`present`、`removed` 固定显示或取走，审查和自制地图用。写进莉莉丝实体的存档，要先到终极教条附近、区块已加载 |
| `/seele cartrain status` | 车载列车（第 1 集，地面站 ↔ GeoFront 站）的路线文件、平台位置、状态和乘客数。路线文件是世界根目录的 `car_train_r66.json`，没有这个文件功能就关闭 |
| `/seele cartrain go [surface\|geofront]` | 不带参数：等同按下平台所在站的按钮，5 秒警示后开往另一站；带站名：等同按下那一站的按钮（平台在那一站就出发，在另一站就开过来，同样先警示 5 秒）。运行中或警示中忽略 |
| `/seele cartrain reset` | 抢救用：重读路线文件并发给所有客户端，已加载的平台把乘客原地放下后移除，在地面站重新放一台空闲平台 |
| `/seele un reset <un0\|un1>` | UN 机体维护复位：回到库位，机体和插入栓复位；驾驶员在舱内时拒绝 |
| `/seele un defense\|power` | 切换 UN 基地防御系统、防御能源网 |
| `/seele admin server [status]` | 服务器、地图接入、驾驶舱画面和岗位概况 |
| `/seele admin server audit` | 出击前的有界检查，不重建地图 |
| `/seele admin alarm [status]\|on\|off` | 使徒警报的状态；手动拉响或解除警报（警报声、红屏、指挥室的警报灯和警报屏一起），检查指挥室用。手动警报一直保持到 `off`，不受使徒和作战任务影响；服务器配置 `ramiel.alarmEnabled = false` 时拉不响 |
| `/seele admin transport status\|force_recover` | NERV 运输状态；强制回收卡住的运输任务 |
| `/seele admin npc reset <all\|名字>` | 恢复已登记 NPC 的生命和岗位 |
| `/seele admin transit status\|resume` | 地表列车状态；让空线路恢复发车 |
| `/seele admin install <存档内相对路径>` | 安装地图凭证（原 `/nerv r52 install`） |
| `/seele admin install_cancel` | 暂停待推进的地图安装 |
| `/seele admin equipment_update <目录>` | 原设备元数据更新 |

## 开发（需 OP，仅开发构建）

| 指令 | 作用 |
|---|---|
| `/seele dev pilot sync [set <0-100>]` | 查看或设置自己的同步率 |
| `/seele dev eva dummy start\|stop <机体>` | 训练驾驶员登机、离栓 |
| `/seele dev eva dummy status` | 训练驾驶员的阶段、路径和最近故障 |
| `/seele dev traversal [status\|normal\|strict\|bypass]` | 当前维度的穿行检查模式，重启恢复 normal |
| `/seele dev sortie` | 出击阶段与等待条件 |
| `/seele dev city setup\|audit\|overview` | 旧迎击战场搭建、审计、俯瞰 |
| `/seele dev city lower_now\|raise_now` | 维护用强制升降（原 `tokyo3 retract_now\|restore_now`） |
| `/seele dev city ramiel [start\|status\|abort]` | 拉米尔测试战 |
| `/seele dev siege status\|abort` | 使徒围城状态、中止 |
| `/seele dev geofront <子指令>` | 旧 GeoFront 搭建、审计与传送：setup、rebuild、enter、link、sortie_audit、surface、exit、audit、operations、dogma、overview、coastal entrance\|lake\|dock |
| `/seele dev facility_v2 <子指令>` | FacilitySchema v2 预检和历史建造：bootstrap、status、visit、programme、fabric、build |
| `/seele dev silo setup\|board\|status\|audit` | 发射井测试场 |
| `/seele dev motionlab setup\|reset\|enter\|weapon\|demo\|camera` | 动作实验室 |
| `/seele dev firstbattle begin\|cancel\|status` | 初战的独立回放（正式流程已由作战系统接管） |
| `/seele dev armament spawn_here\|remove` | 放置或删除兵装升降站；备用武器楼的站由世界记录，不能用它删 |
| `/seele dev visit <地点>` | port、un_base、un0_hangar、un0_gantry、un1_control、un1_gantry；随 UN 基地和港口的存档偏移移动 |
| `/seele dev seedscout <数量>\|seed <种子>\|fine <种子>\|anchor <种子>` | 海岸种子扫描（原 `/seele_coastal_seed_scout`） |

## 旧写法对照（R63 起已删除）

下列旧写法在 R62 还能用，R63 起已删除，输入会提示未知指令，请改用右边的新写法。机体参数只接受 `un0`、`un1`，旧的 `00`、`01` 也不再接受。

| 旧写法 | 新写法 |
|---|---|
| `/nerv` | `/seele crew` |
| `/nerv contact [联络人]` | `/seele call [联络人]` |
| `/nerv route <目的地>` | `/seele route <目的地>` |
| `/nerv crew ...` | `/seele crew ...` |
| `/nerv synch start\|abort` | `/seele synch start\|abort` |
| `/nerv hangar emergency open\|close\|status <0-2>` | `/seele hangar door open\|close\|status <0-2>` |
| `/nerv underground recover <0-2>` | `/seele recover <0-2>` |
| `/nerv server [status]\|audit` | `/seele admin server [status]\|audit`（`status` 现在也需要 OP） |
| `/nerv transport status\|force_recover` | `/seele admin transport status\|force_recover` |
| `/nerv npc reset <目标>` | `/seele admin npc reset <目标>` |
| `/nerv transit status\|resume` | `/seele admin transit status\|resume` |
| `/nerv r52 install\|install_cancel\|equipment_update` | `/seele admin install\|install_cancel\|equipment_update` |
| `/nerv debug sortie\|traversal ...`（仅开发构建） | `/seele dev sortie\|traversal ...` |
| `/un phone\|status` | `/seele un phone\|status` |
| `/un deliver 00\|01 <x> <z>` | `/seele un deliver un0\|un1 <x> <z>` |
| `/un recover\|dock\|cancel\|board 00\|01` | `/seele un recover\|dock\|cancel\|board un0\|un1` |
| `/un drain\|door\|fill 00\|01` | `/seele un hangar drain\|door\|fill un0\|un1` |
| `/seele tv status\|begin\|select\|retry\|cancel\|support ...` | `/seele sortie status\|begin\|select\|retry\|cancel\|support ...` |
| `/seele tv collect_equipment <0\|1>` | `/seele sortie collect <0\|1>` |
| `/seele tv raise_cannon\|leave_cannon` | `/seele cannon raise\|release` |
| `/seele tokyo3 status\|retract\|restore` | `/seele city status\|lower\|raise` |
| `/seele military status\|drain\|door\|fill` | `/seele un hangar status\|drain\|door\|fill un0` |
| `/seele military un01 status\|drain\|door\|fill` | `/seele un hangar status\|drain\|door\|fill un1` |
| `/seele military defense\|power` | `/seele un defense\|power` |
| `/seele military recover\|reset 00\|01` | `/seele un recover\|reset un0\|un1` |

已删除，没有旧写法：

- `/seele reset <机体>`：用 `/seele eva reset <机体>`。
- `/seele server`：用 `/seele admin server`。
- `/seele military un00|un01 recover|reset`：用 `/seele un recover|reset un0|un1`。
- `/nerv talk`：右键工作人员现在只打招呼，这条指令已没有入口；联络工作人员用 O 键或 `/seele call`。
- 原先直接挂在 `/seele` 下的开发指令（pilot、eva dummy、geofront、facility_v2、silo、motionlab、firstbattle、armament spawn_here|remove、tokyo3 的开发分支、siege、military visit、military un01 visit）和 `/seele_coastal_seed_scout`：都移到 `/seele dev`，见上表。
