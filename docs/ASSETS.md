# 素材登记簿

> R24 依赖补全：载具手册使用 [Patchouli 1.20.1-85 Forge](https://modrinth.com/mod/patchouli/version/94dtOLgZ)，原作者 VazkiiMods，原项目标示 CC-BY-NC-SA-3.0。只从官方地址下载并校验固定 SHA-512，不把第三方 JAR 改标 MIT 或提交到源码。载具手册文字／图片仍属于 Superb Warfare 原资源；本项目补齐加载依赖和测试，没有宣称重写原手册。

> 合规基线：khara 二创指引（非商业、零官方素材）。本文件登记**所有**非代码资产的来源。
> 任何新素材入库前先在这里登记。

## R48 液压弹射与地表重门实录

R48选用CC0 1.0实录的公开HQ MP3预览，并非原始WAV。没有喷气声层、官方音轨、角色配音或合成振荡器。来源及留存一级网页见`artifacts/rebuild_r48/audio/sources.json`；处理脚本和实际OGG回读见`build_audio_r48.py`及`metrics.json`。

| 新录音 | 实际录音源（均CC0） |
|---|---|
| `r48_hydraulic_charge_recorded.ogg` | kr15h液压泵／阀门：https://freesound.org/people/kr15h/sounds/689263/ |
| `r48_catapult_release_recorded.ogg` | newagesoup钢材撞击：https://freesound.org/people/newagesoup/sounds/337832/ ；Philipp Grzemba／Sheyvan集装箱：https://freesound.org/people/Sheyvan/sounds/569413/ |
| `r48_catapult_acceleration_recorded.ogg` | lolamadeus货梯门：https://freesound.org/people/lolamadeus/sounds/161228/ ；上述kr15h液压泵 |
| `r48_surface_door_slide_heavy_recorded.ogg` | 上述lolamadeus货梯门；heavy层来自同份录音低频结构层，正式地表门只绑定heavy版 |
| `r48_surface_door_endstop_recorded.ogg` | 上述newagesoup钢材撞击与Sheyvan集装箱 |

newagesoup原棚门源EpicWizard https://freesound.org/people/EpicWizard/sounds/264889/ 同为CC0。CC0文本：https://creativecommons.org/publicdomain/zero/1.0/ 。地下18tick TV门不使用这份较长地表门录音。运行接线不代表已完成听觉或原生验收。

## 音效（原创合成与单列的语音生成）

R10 新增的 15 个 `eva_*.ogg` 由 `tools/build_eva_audio_r10.py` 固定种子合成，无录音采样。用途包括落足、落地、关节、挥击、实体命中、刀切、装甲、核心、AT 侵蚀/撕裂、咆哮和驾驶反馈。波形参数、响度与 SHA-256 记录在 `artifacts/first_battle_world_r10/audio/manifest.json`。

R10 机柜、档案柜、监护器、工作椅和战术屏由 `build_room_equipment_r10.py`、`build_briefing_furniture_r10.py` 原创绘制/建模；战术地图使用本机现有道路规划，未使用原片图像。首战动作由 `author_first_battle_r10.py` 编制，不是影视动作数据提取。

R10 负责人授权下载的九份 Battle Orchestra 模型与纹理仅放在 `external-assets/incoming/angels_r10` 和本机资源包中；不提交、不包含在公开构建中。模型获取与实机状态见 [R10 记录](WORLD_MOTION_R10.md) 和 [使徒来源清单](ANGEL_MODEL_ACQUISITION.md)。

| 文件 | 用途 | 来源 |
|---|---|---|
| `sounds/alarm.ogg` | 使徒来袭循环警报 | 原创：`tools/gen_sounds.ps1` 数学合成（正弦+奇次谐波双音） |
| `sounds/beam_charge.ogg` | 光束蓄力 | R63 重做：原创，`tools/build_ramiel_audio_r63.py` 的 `v2_abyss_swell` 数学合成（上行超低频、低沉哼唱和高频微光，合成的大空间混响） |
| `sounds/beam_fire.ogg` | 光束发射 | R63 重做：`tools/build_ramiel_audio_r63.py` 的 `v3_mixed_choir`（按元音共振峰合成的低八度男声合唱叠女声合唱，加 R61 的慢拍频音柱和低频冲击，合成大空间混响） |
| `sounds/cross_explosion.ogg` | 十字爆炸、光束落点爆炸 | R63 重做：同上的 `v2_glass_vast`（R61 玻璃爆炸加 5 秒低频滚动和合成大空间） |
| `sounds/crystal_hit.ogg` | 拉米尔受击 | 同上（高频正弦簇） |
| `sounds/crystal_break.ogg` | 拉米尔死亡 | 同上（下行玻璃音簇+噪声） |
| `sounds/drill.ogg` | 二阶段钻击 | R63 重做：同上的 `v2_rotor_continuous`（55 Hz 奇次谐波、转子起伏和研磨噪声，一整段 4 秒，每次钻击只播一次） |
| `sounds/ramiel_hum.ogg` | 拉米尔环境音 | 同上（110/164.6Hz 拍频） |
| `sounds/ropeway_ride.ogg` | 坐箱根缆车时的车厢声（16 秒循环） | 原创：`tools/build_ropeway_audio_r63.py` 数学合成（电机嗡鸣、钢缆低频、窗外风声、过支架滑轮的咔哒声），无采样 |
| `sounds/elevator_motor.ogg` | 客梯运行时的曳引电机低鸣（8 秒循环） | 原创，由 `tools/build_elevator_motor.py` 合成 |
| `sounds/rifle_fire.ogg` | EVA 帕雷特步枪 | 原创合成：机械枪机、爆音噪声与低频尾响，不含影视或现实枪械采样 |
| `sounds/cannon_visor.ogg` | 阳电子炮瞄准器落下、升起（只在驾驶员耳边） | 原创：`tools/build_cannon_sight_audio_r64.py` 固定种子数学合成（小伺服电机的升速和齿轮噪声，末尾一声卡锁），无采样 |
| `sounds/cannon_sight_tick.ogg` | 瞄准标记收拢时的滴答，越接近重合越快越高 | 原创：`tools/build_cannon_sight_audio_r64.py` 固定种子数学合成（1320 Hz 短音加一点起音噪声），无采样 |
| `sounds/cannon_sight_lock.ogg` | 三个瞄准标记重合的确认音 | 原创：`tools/build_cannon_sight_audio_r64.py` 固定种子数学合成（1568 Hz 和 2093 Hz 的四度双音，带慢颤），无采样、无原作旋律 |
| `sounds/cannon_vent.ogg` | 开火后炮身冷却排气 | 原创：`tools/build_cannon_sight_audio_r64.py` 固定种子数学合成（阀门低频一响，随后是音高和响度一起下降的高频噪声），无采样 |
| `sounds/cannon_fuse.ogg` | 熔断器弹出、推入 | 原创：`tools/build_cannon_sight_audio_r64.py` 固定种子数学合成（相隔 0.09 秒的两下低频撞击，各带一小段金属泛音），无采样 |
| `sounds/cannon_charge.ogg` | 阳电子炮蓄力（手持炮和八岛固定炮位，此前借用拉米尔的 `beam_charge`） | R66 原创：`tools/build_cannon_charge_r66.py` 候选 A `transformer_yard` 固定种子数学合成（负责人 2026-11-30 选定：七组变压器接入、接触器闷响，50 Hz 电网哼声升到 66 Hz 并随铁芯饱和变厚，电弧从零星爆裂长到密集嘶响），无采样、无振铃/拨弦/槌击类音色；3.0 秒，默认 60 tick 蓄力时以原速播放 |
| `sounds/prologue_impact_1.ogg`、`prologue_impact_2.ogg`、`prologue_impact_3.ogg` | 萨基尔联合国军序章：导弹、火箭弹打在 A.T. 力场上炸开（三个种子，游戏随机挑一个） | R66 原创：`tools/build_prologue_audio_r66.py` 固定种子数学合成（短促爆裂、胸腔闷响（85→36 Hz 短扫频）、中频爆体、碎屑噼啪、山谷回声），只用噪声、包络和极短的低频扫频闷响，无采样、无录音、无原作音效和旋律，无振铃/拨弦/槌击类音色 |
| `sounds/prologue_craft_explosion.ogg` | 序章：战斗机、炮艇、炮台被光枪击中爆炸 | R66 原创：`tools/build_prologue_audio_r66.py` 固定种子数学合成（双响爆炸、燃油火球轰鸣、金属碎片的噪声撞击声（无振铃）、低频滚动），只用噪声、包络和极短的低频扫频闷响，无采样、无录音、无原作音效和旋律，无振铃/拨弦/槌击类音色 |
| `sounds/prologue_crash.ogg` | 序章：残骸坠地 | R66 原创：`tools/build_prologue_audio_r66.py` 固定种子数学合成（沉重的地面撞击、碎石、燃烧噼啪），只用噪声、包络和极短的低频扫频闷响，无采样、无录音、无原作音效和旋律，无振铃/拨弦/槌击类音色 |
| `sounds/prologue_n2_blast.ogg` | 序章：N² 地雷（按冲击波到达镜头的时刻播放） | R66 原创：`tools/build_prologue_audio_r66.py` 固定种子数学合成（冲击波前沿、42→18 Hz 的次低频压力、持续轰鸣、群山回荡的滚雷、14 秒低频尾音），只用噪声、包络和极短的低频扫频闷响，无采样、无录音、无原作音效和旋律，无振铃/拨弦/槌击类音色 |
| `sounds/prologue_missile_launch.ogg` | 序章：导弹发射 | R66 原创：`tools/build_prologue_audio_r66.py` 固定种子数学合成（点火爆响、火箭发动机的轰鸣（频带下滑）），只用噪声、包络和极短的低频扫频闷响，无采样、无录音、无原作音效和旋律，无振铃/拨弦/槌击类音色 |
| `sounds/prologue_gun_burst.ogg` | 序章：双联高射炮九发连射 | R66 原创：`tools/build_prologue_audio_r66.py` 固定种子数学合成（每发一个高频爆裂加低频闷响），只用噪声、包络和极短的低频扫频闷响，无采样、无录音、无原作音效和旋律，无振铃/拨弦/槌击类音色 |
| `sounds/prologue_jet_pass.ogg` | 序章：战斗机编队掠过（声源跟着编队移动） | R66 原创：`tools/build_prologue_audio_r66.py` 固定种子数学合成（宽频轰鸣按多普勒下滑，涡轮啸声用窄带噪声而不是正弦），只用噪声、包络和极短的低频扫频闷响，无采样、无录音、无原作音效和旋律，无振铃/拨弦/槌击类音色 |
| `sounds/prologue_light_lance.ogg` | 序章：使徒的光枪 | R66 原创：`tools/build_prologue_audio_r66.py` 固定种子数学合成（上升的充能、放电爆裂、调幅噪声的嗡嗡嘶响（不是音调）），只用噪声、包络和极短的低频扫频闷响，无采样、无录音、无原作音效和旋律，无振铃/拨弦/槌击类音色 |
| `sounds/prologue_step.ogg` | 序章：使徒走路的脚步（客户端按步态落脚时刻播放，镜头越远越轻） | R66 原创：`tools/build_prologue_audio_r66.py` 固定种子数学合成（落脚前的低频压迫、45→20 Hz 短扫频的地面闷响、地壳震颤、路面碎裂的噪声、碎石滚落、山谷回声），只用噪声、包络和极短的低频扫频闷响，无采样、无录音、无原作音效和旋律，无振铃/拨弦/槌击类音色 |
| `sounds/prologue_n2_rumble.ogg` | 序章：N² 地雷的长轰鸣（与冲击波到达时的爆炸声叠放，26 秒） | R66 原创：`tools/build_prologue_audio_r66.py` 固定种子数学合成（次低频压力、慢调幅的低频滚动、群山间一阵阵回荡的闷雷、碎屑落下的噼啪、余波风声（带通噪声）），只用噪声、包络和极短的低频扫频闷响，无采样、无录音、无原作音效和旋律，无振铃/拨弦/槌击类音色 |
| `sounds/first_battle_snap.ogg` | 初战处决：水天使的小臂在初号机手里折断 | R66 原创：`tools/build_first_battle_audio_r66.py` 固定种子数学合成（相隔 50 毫秒的两声干裂、短促的低频闷响、纤维撕裂的噼啪、街道回声），只用噪声、包络和极短的低频扫频闷响，无采样、无录音、无原作音效和旋律，无振铃/拨弦/槌击类音色 |
| `sounds/first_battle_slam.ogg` | 初战处决：六十米的躯体砸在地面上，以及最重的几下打击 | R66 原创：`tools/build_first_battle_audio_r66.py` 固定种子数学合成（58→20 Hz 的地面撞击、重量感的低频、路面碎裂、扬尘、回声），只用噪声、包络和极短的低频扫频闷响，无采样、无录音、无原作音效和旋律，无振铃/拨弦/槌击类音色 |
| `sounds/sachiel_core_surge.ogg` | 初战结尾：水天使抱住初号机后、自爆前三秒体内的搏动和压力（3.3 秒） | R66 原创：`tools/build_first_battle_audio_r66.py` 固定种子数学合成（越来越密的低频搏动、逐渐涨起并开始嗡鸣的噪声带（幅度调制，不是音高）、高频灼烧声，3.1 秒处切断接爆炸），只用噪声、包络和极短的低频滑音，没有录音和采样，没有钟、竖琴、马林巴一类有音高的声音 |
| `sounds/sachiel_cross_finale.ogg` | 初战结尾：水天使自爆，十字光柱冲天，冲击波滚过城市（17 秒）；同一文件也用于拉米尔之死（音效事件 `ramiel_cross_finale`） | R66 原创：`tools/build_first_battle_audio_r66.py` 固定种子数学合成（爆裂前沿、十字升起时向上扫的噪声带（幅度调制的嗡鸣，不是音高）、46→16 Hz 的压力、持续翻滚的轰鸣、城市和群山回荡的滚雷、碎片落地、余风），只用噪声、包络和极短的低频扫频闷响，无采样、无录音、无原作音效和旋律，无振铃/拨弦/槌击类音色 |
| `sounds/eva_last_roar_r66.ogg` | 初战结尾：十字前初号机起身后再咆哮一次（3.4 秒） | R66：`tools/build_first_battle_audio_r66.py` 固定种子生成。人声部分取自本模组已有的 `eva_berserk_performed_r40.ogg`（colorsCrimsonTears 的 CC0 表演呼吸声，见下文 R40 条目），放慢并降低到 0.8 倍，重做两次起伏的包络；胸腔低频、气声、颗粒和山谷回声为噪声合成。无影视录音、无原作音效和旋律，无振铃/拨弦/槌击类音色 |

全部由脚本以固定随机种子生成，可复现；无采样、无原作旋律。许可随仓库 MIT。`tools/gen_sounds.ps1` 已在 c0ffbb9e 清理时移出工作树，取用见 git 历史；上表其余未标 R61 的文件仍由它生成。

R64（2026-11-18）阳电子炮瞄准器的五个提示音（上表 `cannon_*`）：`tools/build_cannon_sight_audio_r64.py` 只用正弦、带通噪声和包络，以固定种子生成，不读取任何录音，不使用原作的音效和旋律。响度按测量调过（各段电平、频谱重心），**听感尚未验收**。

R61（2026-11-09）拉米尔攻击音重做：`tools/build_ramiel_audio_r61.py` 以固定种子生成全部候选（只用加法合成的带限正弦和 FFT 整形噪声），不读取任何录音或官方音频。旧文件和全部候选保留在本机，供负责人试听后选择，默认值按测量（响度对齐现有战斗音、无硬切、窄带尖峰和粗糙度）选出，**听感尚未验收**。同轮把此前无声的 EVA 动作（闪避、翻滚、攀爬、拔收刀、抓取、冲刺起停、侧踢与持刀的挥空、匍匐、阳电子炮蓄力）和部分使徒招式接上了已有音效事件，没有新增音频文件。

R63（2026-11-10）负责人试听后重做蓄力、落点爆炸和钻击：`tools/build_ramiel_audio_r63.py` 沿用 R61 的合成原语，新增合成的大空间混响（噪声尾音和远处回声）和按元音共振峰叠加谐波的合唱；同样以固定种子生成，不读取任何录音或官方音频，不使用原作旋律。光束发射在第三轮选定男声叠女声的合唱版本。

## 贴图（各项来源分别登记）

| 文件 | 规格 | 来源 |
|---|---|---|
| `textures/item/positron_rifle.png` | 32×32 | 原创：`tools/gen_textures.ps1` 程序绘制 |
| `textures/item/core_fragment.png` | 32×32 | 同上 |
| `textures/entity/ramiel.png` | 32×32 | 同上（渐变+棱面纹理） |
| `textures/entity/car_train_r66.png` | 64×32 | 原创：`tools/gen_car_train_texture_r66.py` 用代码逐像素绘制（红色双人字箭头侧板、花纹钢板、白色底、灯罩、黄黑警示条），未使用任何图片素材；R66 车载列车平台用 |
| `textures/entity/umbilical_cable_r66.png` | 1×16 | 原创：`tools/gen_umbilical_cable_texture_r66.py` 用代码逐像素写出（黑色橡胶、一道深色槽和槽后的浅色棱边，沿电缆每 1.5 格重复一次），未使用任何图片素材；R66 脐带电缆用 |
| `textures/entity/launch_surfacing_r66.png` | 128×256 | 原创：`tools/gen_launch_surfacing_texture_r66.py` 用代码逐像素绘制（出地面复原用：路面沥青、红黑警示斜纹、导轨钢板和铆钉、白色发光区、竖排和横排的"CAUTION"字样、红色灯罩；字是脚本里自带的 5×7 点阵），未使用任何外部素材 |
| `textures/entity/command_alarm_r66.png` | 512×1024 | 原创：`tools/gen_command_alarm_texture_r66.py` 绘制（指挥室使徒警报用：主屏两侧的两块警报屏各一层暗面和一层发光面、六角网格、红黑警示斜纹，墙上光带的红色滤光条和光晕，旋转警灯的钢支架、灯罩、光束和眩光）。"警報""第一種戦闘配置""EMERGENCY"几个字用 Noto Serif SC / Noto Sans SC 的 Black 字重渲染成像素后拉伸（SIL Open Font License 1.1，只保留渲染出的像素，不分发字体文件）；其余全部由脚本画出，未使用任何图片素材，未使用原作画面 |
| `textures/gui/magi_glyphs_r66.png`（字形表 `magi_r66/glyphs.json`） | 2048×1024 | 原创：`tools/gen_magi_glyphs_r66.py` 生成（两个指挥室 MAGI 屏上的字）。汉字用 Noto Serif SC 的 Black 字重，英文和数字用 Noto Sans SC 的 Black 字重压窄后渲染成像素（SIL Open Font License 1.1，只保留渲染出的像素，不分发字体文件；样图里的 Bahnschrift 没有用）。圆环、刻度、边框和颜色由 `MagiFaceR66` 在游戏里画出，排版是本项目自己的设计，未使用原作画面 |
| 资源包 `SEELE_GreenGrassSide.zip`：`minecraft:block/grass_block_side_overlay` 及其 `_n`、`_s`（R63r 起，负责人批准） | 128×128，LabPBR 1.3 | 原创：`tools/gen_green_grass_side.py` 程序生成（固定种子的可平铺噪声，亮度按 SEELE 地形包草顶面的平均值对齐，未复制任何像素），不含 Mojang 或其他资源包的贴图；随项目按 MIT 发布 |

欢迎社区高清重绘（资源包可直接覆盖）。

## 本地测试资产（不在仓库内，永不提交）

| 资产 | 来源 | 状态 |
|---|---|---|
| NERV 总部地图（本机源 `external-assets/work/maps/source_nerv_command`，世界名 `Nerv Comand Module`，下载名 `nerv-comand-module`，2025-08-15） | [Evangelion: NERV Headquarters Command Center](https://www.planetminecraft.com/project/evangelion-nerv-headquarters-command-center/)，作者 Audijon2，Planet Minecraft | 本项目已大幅改造。负责人 2026-11-07 决定：发布时署名并附原帖链接，发布前告知作者，并在地图合适位置致敬 |
| GeoFront 改造参考模型（本机 `external-assets/incoming/geofront_polcuenca_20261108`） | [Evangelion Geofront](https://sketchfab.com/3d-models/evangelion-geofront-1fb54331408147c3b9fb502b6c883cb0)，作者 polcuenca，Sketchfab，Creative Commons Attribution | 下一轮 GeoFront 改造的参考，负责人 2026-11-08 下载；用到它的几何或贴图时发布要署名并附链接，见 [改造计划](GEOFRONT_REMODEL_PLAN.zh.md) |
| 早期测试存档（已删除） | 另一个 PMC 项目 `nerv-hq`（`NERV_V_3_-_1.15.zip`，2026-07-06 下载） | 没有用到，2026-11-07 按负责人要求删除了本机存档 |
| SmOd EVA/使徒本地参考包 | SmOd `EVANGELION: END ADDON V1.0`（Planet Minecraft / Bedrock addon），作者 SmOd774YT，未列开放许可证 | 旧版 EVA 转换结果已退出当前机体管线；仍作为使徒和造型参考保留。仅本地测试，**公开使用前必须取得作者许可** |
| 当前 EVA-00/01/02/量产机本机身体资源 | Tigerar1 的四个 Sketchfab 模型（逐项链接见下表），CC BY-SA | `make_tiger_unit01_pack.py` 与 `make_tiger_eva_variants_pack.py` 生成到忽略目录；这是当前测试身体来源，转换美术不属于 MIT 代码许可，正式发行前必须完成完整署名与 ShareAlike 审核 |
| 初号机/零号机通用高振动粒子刀 | [Udon-San `Progressive Knife`](https://sketchfab.com/3d-models/progressive-knife-e104dbec8c904f9b840c29c4a7d5d770)，CC Attribution | 用户下载的 FBX/贴图；3,766 三角面；由 `make_downloaded_eva_accessories_pack.py` 转换到本机包并以反握插槽使用。源文件与转换 mesh 均不入库 |
| 二号机专用粒子刀、双头刃剑与适配插入栓 | [Rainbow_Slakot `EVA-02 (rebuild version, not rigged)`](https://sketchfab.com/3d-models/eva-02-rebuild-version-not-rigged-4d715f56f7aa4f4cbed9703bc02a7171)，CC Attribution | **身体 mesh 明确排除**，只提取 1,032 三角刀、2,224 三角专武和插入栓模块；插入栓被缩放/换轴并补原创舱门以适配 Tiger 背部入口。仅本机评估，公开发行仍需署名及整体 EVA 二创合规复核 |
| Rei Chikita / EUD 本地参考文件 | 用户手动下载 | 已被 `.gitignore` 的 `/*.jar` 规则拦截，永不提交。Rei Chikita 只作为 SmOd 缺失时的本机 fallback/参考；EUD 1.1.0 清单标注 **CC BY-NC 4.0**，含驾驶服、LCL、三枪与 EVA 遗迹结构，但无可驾驶 EVA 模型；公开改用前仍联系作者确认署名方式 |
| 朗基努斯之枪本机附件（`tools/make_downloaded_eva_accessories_pack.py`） | EUD 1.1.0 的 Blockbench 方块模型与贴图 | 转换为 384 三角、独立 `longinus_lance` 附件，初号机/零号机使用双手前后握持；生成到本机资源包。公开发行前确认 EUD 作者署名，并遵守其清单所列 CC BY-NC 4.0。**R66 起不再使用**：同名文件改由莉莉丝身上的枪生成（见下文 Lilith 条目的 R66 一项） |
| 零号机本机头部模型（`tools/make_eud_eva00_pack.py`） | EUD 1.1.0 的 `eva00structure.nbt` 零号机头部雕塑 | 与 Project SEELE 原创可动画身体组合，仅本机测试；公开发行前确认 EUD 作者署名，并遵守 CC BY-NC 4.0 |
| EVA-X / GeoFront 球体世界（用户下载的 `EVA.rar`） | Bilibili 分享存档；当前缺少可核验作者与再发布许可 | `prepare_local_map_assets.py` 只把该存档作为测量参考；新的 `SEELE_TOKYO3_REBUILT` 使用普通噪声地表与原创深埋球体。源文件、转换结构和存档全部 gitignored，作者身份与许可确认前绝不发布 |
| `tokyo-3-type-skyscrapper1-converted.schem` | 用户手动下载的 Tokyo-3 高楼 schematic；作者/许可信息待登记 | 本机在东京-3 战区放置三座实例；结构和拼接存档均不提交。未获得授权时发布版使用原创回退楼群 |

`run/` 已 gitignore，上表资产不会进入版本库与发行物。

## EVA 模型升级候选（2026-07-07 调研，尚未采用）

| 候选 | 技术情况 | 授权/下一步 |
|---|---|---|
| SmOd `EVANGELION: END ADDON V1.0` | Bedrock 1.21 addon，含 Unit-01/02 与动画；Bedrock geometry 可转换为 GeckoLib；目前仅保留为参考，不再覆盖 Tiger 身体 | Planet Minecraft 未列开放许可证；必须先联系 SmOd 获得移植与再发布许可 |
| BROWNCOAT `EVANGELION UNIT ONE` | Sketchfab 25.7k 三角面、未绑定骨骼；细节高但不能直接用作 GeckoLib 方块模型 | 页面标注 CC BY；仍需重新拓扑、绑定和制作 Minecraft 贴图，并登记署名 |
| PurpleGreenCream `EVA 01 (2022)` | 原生 Blockbench 长方体模型，最接近本项目技术路线 | 页面标注 CC BY-NC-SA；需联系作者索取源文件并确认 mod 再发布方式 |
| EUD 1.1.0 Forge 1.20.1 | 已下载官方文件并逐项审计；实际 jar 只有驾驶服、长枪、NPC 与 EVA 遗迹结构，没有页面所称的 EVA 实体模型/动画 | 不作为 EVA 模型来源；文件仅留在 `run/third_party/` |
| Tigerar1 [`Evangelion Unit-00`](https://sketchfab.com/3d-models/evangelion-unit-00-abe48f0c88914d66b7a5c916704767b3) | Sketchfab，3.7k 三角面，适合作为低多边形零号机重拓扑参考 | 已由用户下载并进入本机评估管线；CC BY-SA 4.0，发布时必须完整署名并以兼容方式共享改编模型 |
| Tigerar1 [`Mass Production Evangelion`](https://sketchfab.com/3d-models/mass-production-evangelion-a483209197814af99fc536b396813698) | Sketchfab，约 5k 三角面，比方块回退模型更接近 EoE 轮廓 | 已由用户下载并进入本机评估管线；CC BY-SA 4.0，正式打包仍需完成署名/ShareAlike 审核 |
| solodovnykov [`Sachiel - Evangelion`](https://sketchfab.com/3d-models/sachiel-evangelion-3c212c7ce6ac4284a8b718078bc6fc0f) | Sketchfab，524.7k 三角面/UDIM，细节很高但必须大幅减面 | CC BY 4.0；下载要求登录，作为后续高模烘焙候选，不直接塞入 Minecraft |

SmOd addon 已由用户下载为仓库根目录 `evaaddon1-0.zip`（被 `/*.zip` 忽略）。`tools/make_smod_model_pack.py` 可生成仅限本机测试的 Unit-01/02 GeckoLib 覆盖包；生成物和源素材均不得提交或发布。

## Local Tigerar1 Unit-01 evaluation (2026-07-12)

- Source: [Tigerar1 Evangelion Unit-01](https://sketchfab.com/3d-models/evangelion-unit-01-9fddeb0a7143436598c805dab2f147bf), user-downloaded OBJ and texture.
- Page licence: CC BY-SA; the converted art remains CC BY-SA and is not part of the MIT code licence.
- Local archive: `external-assets/incoming/evangelion-unit-01.zip` (Git-ignored).
- Converter: `tools/make_tiger_unit01_pack.py`; output is written only under the ignored `run/resourcepacks/eva_real_model/` tree.
- Current result: 3,789 source vertices / 4,226 triangles, mapped to 27 runtime mesh parts after the real finger and ankle splits. The `foot_l` / `foot_r` split preserves the source triangle count; non-mesh attachment bones are additional to the body contract. This is a rigid visual prototype, not release-approved art, and the poses still require in-game human review.

## Local Tigerar1 EVA variant evaluation (2026-07-12)

All archives and generated geometry below are Git-ignored. The converter code
may be distributed with Project SEELE, but the converted art remains under its
source licence and is outside the repository's MIT code licence.

| Target | Source and page licence | Local conversion state |
|---|---|---|
| EVA Unit-00 | [Tigerar1 Evangelion Unit-00](https://sketchfab.com/3d-models/evangelion-unit-00-abe48f0c88914d66b7a5c916704767b3), CC BY-SA | Downloaded OBJ; 3,120 vertices / 3,692 triangles; 27-part local pack generated. The finger/ankle splits preserve all triangles and pass offline contract validation; seams and animation feel remain blocked on an in-game visual pass. |
| EVA Unit-02 | [Tigerar1 Evangelion Unit-02](https://sketchfab.com/3d-models/evangelion-unit-02-a8731145a84f4e63b0fbc51f4f5948da), CC BY-SA | Downloaded OBJ; 3,384 vertices / 3,952 triangles; 27-part local pack generated. The finger/ankle splits preserve all triangles and pass offline contract validation; seams and animation feel remain blocked on an in-game visual pass. |
| Mass Production EVA | [Tigerar1 Mass Production Evangelion](https://sketchfab.com/3d-models/mass-production-evangelion-a483209197814af99fc536b396813698), CC BY-SA | Downloaded OBJ; 3,392 body + 1,509 wing triangles imported. The 440-triangle weapon lying at world origin is excluded. A 16-bone local rig carries gameplay `idle_1` / `move` / `attack`, explicit ritual, held Visual-Lab attack and folded revive animations. EUD's local replica lance is now rendered by the offline matrix; the ready pose removed a detected 26-pixel idle penetration. The five-state runtime matrix remains pending. |
| Positron rifle | [Kantrophe Positron Rifle](https://sketchfab.com/3d-models/positron-rifle-neon-genesis-evangelion-523e4d5b344543aa97b21e885f9dc064), CC Attribution | Download contains Blender 3.04 source and 4K PBR textures only. Portable Blender 3.6 exported and decimated 56,614 source triangles to 20,381; the 5,990-triangle ground cradles are excluded, leaving a 14,391-triangle local cannon. The axis/pivot correction passed an in-game Tigerar1 attachment capture; the two-hand support pose remains under Visual Lab review. |
| Pallet Rifle | [Oni Anniversary Edition community conversion](https://wiki.oni2.net/AE_talk%3ANew_weapons), provenance/redistribution permission not yet confirmed | Exact TV-style 167-vertex / 292-triangle OBJ and 1024x512 BMP are installed only under ignored external-assets/. tools/make_downloaded_pallet_rifle_pack.py is fingerprint-locked to that pair and emits a local-only runtime derivative. It must not ship until explicit author/licensor approval is recorded; the original 240-triangle MIT procedural rifle remains the distributable fallback. |
| Ramiel (R53) | [doster114 `RAMIEL`](https://sketchfab.com/3d-models/ramiel-e77106d6ecb34d5bac49582ab969671d), CC Attribution 4.0 (published 2026-08-17; the page describes it as a scrapped game-jam model). Identified 2026-11-05: the user-supplied `ramiel.zip` / `RAMIEL.glb` (SHA-256 `5ad81b03501888165456d25afc7a09e30f180a92dfefc87f002ae74e74c6df1d`) is this download, confirmed by the user and by the page's 8,816-face count | `tools/import_ramiel_source_r53.py` keeps all 8,816 triangles (closed form 1,100, expanded form 7,716, core) in the private optional pack drawn by `RamielSourceModelR53`; the procedural octahedron remains the fallback when the pack is absent. CC BY permits public redistribution, so it may ship once the release credits name doster114 with the link and licence. |
| Sachiel (R58) | [allanromanreyes `Sachiel`](https://sketchfab.com/3d-models/b2b9e4844351447bb267f705de8e3c27), CC Attribution-ShareAlike (page licence). The user supplied it 2026-11-05 as part of the Tigerar1 set (`sachiel.zip`, OBJ SHA-256 `de7f9ba74819f6c73bb852023d9c5323fc703acbba69b96568063467c5302531`, Blender 2.78 export, one 512x512 texture `m01_001.png`); the Sketchfab search shows the same 4,306-face mesh published by allanromanreyes, so credit goes to that page. Its texture/part naming (`m01_001`, `Untitled.NNN`) matches the other files of that set, which may themselves be game extracts; the user accepted that risk for now | `tools/import_sachiel_tigerar1_r58.py` keeps all 87 source pieces and their own proportions, fits the 17-bone Sachiel skeleton to them, swings the forearms forward into the rig's rest pose and binds pieces rigidly (joint-crossing pieces blend; 568 triangles split once at the joints, 6,010 in all). It replaces the Battle Orchestra extract in the private pack, and `angel_grip_r31.json` was re-measured on it. The first-battle wrap cache was built on the old mesh and is now refused by its fingerprint, so the self-destruct cling plays on ordinary skinning. ShareAlike: adapted mesh/texture must be shared under CC BY-SA with credit. |
| Ultraman private avatar (**removed 2026-12-06**) | User-supplied `ultraman-rig-updated.zip`; no licence or author metadata included | **Removed 2026-12-06 on the owner's order ("奥特曼那个彻底移除").** It had been local/private testing only (54-bone Character Creator rig, 20,565 exported triangles, converted by `tools/make_ultraman_avatar_pack.py` into an ignored rigid-bone derivative), yet its texture and model still shipped inside the public R65 pack jar. The avatar entity, Beta Capsule item, J-key transform, its two packets, lang keys and the converter are gone from the mod; no build may carry `ultraman_avatar` assets again. |


## Kiki260100 Lilith (evaluated 2026-07-19, release approved 2026-11-18)

**Release:** the owner approved shipping this model with credit on 2026-11-18
("用 Kiki 署名"). It is CC BY 4.0, so every release that carries it shows the credit
below (release notes and the in-game credits/README of the pack):

> "Lilith - Evangelion" by kiki260100
> (https://sketchfab.com/3d-models/lilith-evangelion-8203459ac3dc48e18bad7b2a6b46995f),
> licensed under CC BY 4.0 (https://creativecommons.org/licenses/by/4.0/).
> Converted into mesh layers for Project SEELE; the cross material was removed
> (Project SEELE uses its own block crucifix).


- Source: [Kiki260100 `Lilith - Evangelion`](https://sketchfab.com/3d-models/lilith-evangelion-8203459ac3dc48e18bad7b2a6b46995f), downloaded manually by the user.
- Local archive: `external-assets/incoming/lilith-kiki260100.zip.zip`; GLB SHA-256 `6693b5ca325d6fa5c355152962e75cf50162266320a4519aab3130c2ecfef06c`.
- The downloaded archive contains only the GLB and two textures. The
  Sketchfab page (checked 2026-11-05 via the public API: 19,754 faces,
  published 2023-10-18) licenses it CC Attribution 4.0, so it may be
  redistributed and adapted with credit to kiki260100, the link and the licence.
- `tools/make_lilith_model_pack.py` converts the GLB into six material layers
  inside the Git-ignored `run/resourcepacks/eva_real_model/` pack: body 11,814,
  eyes 1,540, face 322, mask 1,082, nails 448 and sealing spear 4,524
  triangles. The source cross material is deliberately excluded; Project
  SEELE retains its own pure-red block crucifix.
- Runtime height is 32 blocks and wrist span is approximately 42 blocks. The
  source body's front/side visual audit confirms the cross remains behind the
  body and the sealing spear extends toward the observation gallery.
- Converter, entity integration and clean-room fallback geometry ship as
  code. The generated Kiki mesh/textures ship in the release's private asset
  pack under CC BY with the credit above; they still stay out of Git (size),
  like the other model packs. `lilith-local.json` and the mesh headers carry
  `release_approved: true`, the licence and the attribution line.
- In the formal world (R64) Lilith hangs at (30.5, -1264, 348.5) at containment
  scale 1.95 (render scale 0.82 x 1.95): the nails sit 3 blocks in from the
  ends of the cross arms, which were raised to y -1227..-1222 to meet them.
  The sealing spear follows the story (`/seele lilith spear auto`): shown until
  the campaign completes episode 22 ("arael"), then hidden.
- R66 adds two meshes derived from this model, both under the same CC BY 4.0
  credit, both in the private asset pack only (never in Git; their headers say
  `release_approved: false` until the owner has seen them in game):
  - `mesh/longinus_lance.mesh.json` with `textures/entity/longinus_lance.png`:
    the spear layer laid into the EVA's lance bone and scaled to the length a
    Unit wields it at (68 blocks; Kiki's spear is 100.2 in the formal chamber),
    made by `tools/make_longinus_lance.py <pack assets/projectseele> <output>`,
    which also writes `mesh/lilith_spear_r66.mesh.json`: the spear where it
    stands in Lilith, scaled the same way about its tip (owner 11-29: the spear
    on her is as long as the lance in a Unit's hands). It is
    the lance a Unit draws out of her (`EvaLanceDrawR66`), and it replaces the
    EUD 1.1.0 lance accessory under the same file names (see the table above),
    whose author had not been asked.
  - `mesh/lilith_regrown.mesh.json`: her body with the mass of small legs
    below the waist replaced by one pair of legs, modelled procedurally by
    `tools/make_lilith_regrown.py`; everything above the cut is Kiki's mesh
    vertex for vertex. Shown once the spear has been drawn out of her.

`tools/make_tiger_eva_variants_pack.py` writes each EVA target incrementally
and never clears the active resource pack. During development its `--output`
must point at an ignored staging pack until the matching renderer and Visual
Lab batch have passed. `tools/render_tiger_variant_rig_preview.py` provides
deterministic four-view identity/stress checks without starting Minecraft.

## Misato's car: boitaloran Renault Alpine A310 (added 2026-12-09)

The owner chose this model on 2026-12-09 and asked for it to be painted blue and
driven through Superb Warfare. It is CC BY 4.0, so every release that carries it
shows this credit (release notes and the pack README):

> "Renault Alpine A310" by boitaloran
> (https://sketchfab.com/3d-models/renault-alpine-a310-97d7336f9d9d47b3b4f8d292e23d0d16),
> licensed under CC BY 4.0 (https://creativecommons.org/licenses/by/4.0/).
> Reduced, repainted blue and split into body, glass and wheel for Project SEELE.

- Source: the user's download `renault-alpine-a310.zip` (FBX and textures).
- The converter (kept with the work files on D:, Blender 5.1) drops the indicator,
  window-winder, gear-knob and sill pieces, reduces the rest to 25,107 body and
  633 glass triangles, replaces the tyres with a 932-triangle lathe wheel and bakes
  colours into an 8-pixel palette (`textures/entity/misato_alpine.png`, paint
  RGB 30,62,160). The meshes `mesh/misato_alpine_{body,glass,wheel}.mesh.json`
  ship in the pack jar but stay out of Git (size); without them the car is
  invisible but still drivable.
- The item icon and the Superb Warfare HUD outline are drawn from the same mesh.
- Driving, seats, damage and energy are Superb Warfare's own data vehicle
  (`data/projectseele/sbw/vehicles/misato_alpine.json`); the engine and horn
  sounds are Superb Warfare's pickup sounds, nothing new is added.

## Local Entry Plug evaluation (2026-07-26)

- Exterior: [Crymsin `Entry Plug (Evangelion)`](https://www.thingiverse.com/thing:2501188),
  Thingiverse item 2501188, CC BY. The user-downloaded OBJ has 250,554 source
  triangles and five material groups.
- Cockpit reference: [DONW999 `Neo Genesis Evangelion Entry Plug Pilot Seat -
  The Soul Throne`](https://www.thingiverse.com/thing:4961673), Thingiverse
  item 4961673, CC BY. Its downloaded ZIP contains only `Stand.stl`, decals and
  render images; it does not contain the displayed chair/control meshes.
- `tools/make_entry_plug_model.py` cuts a physical hatch into the Crymsin
  pressure shell, decimates each material independently, then adds an original
  Project SEELE Soul-Throne-style seat, restraints, foot rests and two
  induction levers guided by the bundled DONW999 renders.
- The generated local contract is 14 x 58 x 14 model pixels, 11,670 triangles
  and three animated parts. It is written only to the ignored
  `run/resourcepacks/eva_real_model/` pack. Both source ZIPs and the derivative
  mesh remain local-only until release attribution and the wider EVA
  fan-work compliance review are complete.

## Open humanoid motion sources and animation references (2026-08-24)

| Asset | Licence and source | Project SEELE use |
|---|---|---|
| Quaternius Universal Animation Library Standard | [Official page](https://quaternius.com/packs/universalanimationlibrary.html), bundled `License.txt`: CC0 1.0; downloaded ZIP SHA-256 `CC73FC4E495B82958207316596317A3F40B9FA38065BDE1027937452DA537724` | 43 source actions were inventoried. Idle, walk, formal walk, jog, sprint, crouch, jump, punch, sword and firearm poses are clean-room retarget inputs. The raw ZIP/GLB remains under ignored `external-assets/`; the derived quaternion motion database may ship under the repository licence because the source is dedicated to the public domain. |
| Quaternius Universal Animation Library 2 Standard | [Official itch.io page](https://quaternius.itch.io/universal-animation-library-2), bundled `License.txt`: CC0 1.0; downloaded ZIP SHA-256 `4008EA208A604773A2B2177D965F0F5D3195498B5BF838C3F5785D68E95F2A68` | Adds hook punches, multi-stage sword attacks, dash, slide and ninja-jump references. Raw files remain ignored; selected derived clips are merged into `assets/projectseele/motion/eva_humanoid_v2.json`. |
| CMU Graphics Lab Motion Capture Database, subjects 02, 16, 22, 23, 54, 79, 80, 111, 120, 136 and 144 | [Official database](https://mocap.cs.cmu.edu/). The official FAQ explicitly permits copying, modification and redistribution without permission. ASF SHA-256: subject 02 `C9F5FF45B4437B279F58B95DACF017AFD3135373096274DF69436A9354D796CF`, subject 16 `2323F876564610F84BFBEC9B90B8EBFFB57515673B7F4A45B0FB0849AF465BDB`, subject 111 `8FE67A2163F1F70ED985E34ABE0E3FF4AF7F5DA76F2F3C178D59759CB18BBA16`. Phase-G review BVH SHA-256: `02_08.bvh` `9EB38F57C2D4AEDF00DA5A1700F134423AD5F3EE407E3AE1BDB00060569943D8`, `144_13.bvh` `0CC6D4BD771970FA1A07D33B8BF5E42F12E72E4EE9BD61AFECD53AC09D07CBE3`, `144_20.bvh` `D8E4025891F8FFC94FF53839525B0E71CFACD2CBEC30A181BD738EC8220CBFCE`. Phase-Q paired BVH SHA-256: `22_05.bvh` `742AD9875BFE1E8F192D3841A5F08B01447177B3386777FED0A2263AB08BD58F`, `23_05.bvh` `4E11A31FEFB9FC388231EB5E87BC166AFA99EF48B53CB27F848080821D829674`. | Subject 02 supplies sword/knife and staff-thrust mechanics; Phase G uses trial 08 strike 01/05 only. Subject 22/23 trial 05 supplies the synchronized body-entry, shoulder-control and target-reaction review for Phase Q. Subject 144 trial 13/20 supplies the isolated left/right unarmed candidates. Subject 54 supplies the promoted creature-roar pantomime, subject 120 the gorilla-style berserk run, and subject 136 the crouch walk. Subject 16 supplies locomotion transitions, subject 111 floor-motion references, and subject 80 trial 03 the Pallet Rifle torso/shoulder stance. Subject 79 trial 96 was screened but rejected as a rifle source. Raw ASF/AMC/BVH files remain ignored. |
| Rokoko free superhero and fight mocap packs | [15 free superhero animations](https://www.rokoko.com/resources/rokoko-mocap-15-free-superhero-animations) and [13 free fight animations](https://www.rokoko.com/resources/rokoko-mocap-13-free-fight-animations). Rokoko states that the full-body/finger recordings were captured with its motion-capture tools and may be used from passion projects through commercial projects. ZIP SHA-256: Superhero `B911E7B200C66916D812C2E9C392DF458C5CAE2C093D7D3CE832749D24AAAD72`; Combat `380C9854B4AC21DE8A2EE436AE3D2BBEF9AFDDB6AF3BC97345EEB49B93DE7CF8`. Selected FBX SHA-256: `IronMan_Combat_mixamo.fbx` `B7E47877D89EDCE72EB70C3A71EEC896C4CAE3A5C097E3DE62BFE04F6BD340B7`; `MutantClaws_mixamo.fbx` `10D01206DE575F4005D8BA5411FD70852CF41B377402143C4A7108F6986A7A85`; `KnifeFight_mixamo.fbx` `46E126F8407E84CEA105B05E94AF55BE4CE26073E089FE7C012466AA8FE5C027`. | Phase J tested `IronMan_Combat` frames 177–196, which were human-rejected, and preserved `KnifeFight` frames 464–523 after correcting their label to forward grip. Phase K replaces the ordinary attack with `MutantClaws` frames 778–792 and adds a geometry-solved reverse-grip copy of the knife motion. Raw ZIP/FBX files remain ignored. The derived databases are isolated, not live and not visually approved; promotion also requires a final redistribution/licence check. |
| Rokoko free sports mocap pack | [12 free sports animations](https://www.rokoko.com/resources/rokoko-mocap-12-free-sports-animations), supplied as full-body Mixamo FBX captures for project use. ZIP SHA-256 `536D63D5B11B3A9B6324868FA24960743A1727FF3EC2375BF1738C541C9578B0`; selected `Baseball_Pitcher_mixamo.fbx` SHA-256 `442DECD763BA305CF71DB5086A1E72C0B7C691EC0187AE578802F860BC17F5E9`. | Phase R uses three independent early pitcher takes only for their planted rear-foot, pelvis, thorax and single-arm overhand kinetic chains. Ball/throw semantics are removed; the derivative remains review-only until human inspection confirms it does not read as pitching. Raw ZIP/FBX files remain ignored. |
| G1 Moves MOVIN TRACIN mocap dataset | [Official Hugging Face dataset](https://huggingface.co/datasets/exptech/g1-moves) and [processing repository](https://github.com/experientialtech/g1-moves), CC BY 4.0. The dataset documents 59 MOVIN TRACIN markerless captures plus one separate video-derived clip; Phases T/U use only MOVIN-captured Karate clips. Selected BVH SHA-256: `M_Move11` `583EB124C05C6098187B5A663EFB1CDE5806B42A4296A1CD71EEEEE0F1113079`; `M_Move17` `9844E4BFC2CE05CA37C66BB4F563643B660AFDED1DFB9F4F3E9C46A5417B2628`; `M_ShortMove16` `BDEA1DC9969C20B264B8EAEB26338973B55C6E77AD1FDB2212D64C4EBBD1A14E`; `B_AttackKarate` `B76D5F5B2BA581E28ABC8C6DF620E1BC2011C073280A762A99DA024FD8687A24`; `M_Move10` `FADB13A4A2DCDD1C327E519210EFEE52334D191FCE29A32384BF71799102178E`; `M_Move18` `D5498405E8CD8A81FAD2D3B25826F30D3B203E7A87FB2BAB9888D5C6F888EB3E`; `M_ShortMove13` `AF02568686439170B64D2D0D008423E6F96FE7F8F6FD04FA9B9EF85AEF6604C1`. | Phase T C group was human-selected and promoted to the standing-fists left-click runtime at `1.5×`; A/B/D remain unselected. Phase U K1 side kick was selected and promoted to the standing-fists B-key runtime at `1.5×`; K2/K3 remain review-only. Raw BVH files remain ignored, and both live actions still require in-game visual approval. |
| Rokoko free zombie and Motion Library weapon mocap | [12 free zombie animations](https://www.rokoko.com/resources/rokoko-mocap-12-free-zombie-animations) and [10 free fight/weapon animations](https://www.rokoko.com/resources/motion-library-10-free-fight-and-weapon-animations). Zombie ZIP SHA-256 `1927FED3086ACDA527C7D5D968B2DDC7B388FBD01AB2F60E8A05D277F8280D9B`; `ZombieAttack_Walking_mixamo.fbx` `BAFC35FE2471124DB4ADBD98DAC7C8D743E7BAE79F3410D74D9D79E1D937989D`; `stabTwist_Knife` take 01 `81B8AFF94388353A65A9E67C1294E8F81A17982C2D4D4D73888907C8147CEA6C`; take 02 `CF37B6EE6E2957261321D8D6096E690AD604206F62F6CF9EAE499860B4773C7C`. | Phase L uses only Zombie frames 208–251 for a torso-led two-arm maul and two independent stab-and-twist takes for forward/reverse knife candidates. These replace, rather than repackage, the human-rejected Phase-K motions. Raw files remain ignored; the derived database is review-only and not visually approved. |
| Rapa Motion FREE Mudra anime mocap samples | [Official itch.io download](https://rapamotion.itch.io/mudra-samples), stated free for personal/commercial work with no credit required. ZIP SHA-256 `93FF6A966590975D8FE3A225778A2DAD5BB39C8BC9C84BA78478821BC235D7E7`; selected `AS_Anime_Rasengan_Attack_Ybot.fbx` SHA-256 `3B5C1060D0BF42FCD537DD707494564D20763EB967D1851FEDB903ABCA7386E9`; selected `AS_Anime_Chidori_Attack_02_Ybot.fbx` SHA-256 `4F003CE84948F5B3414ADAF22314AB52902ECA80F05DE2A6724A693D64944B0F`. | Phase M Rasengan and Phase N Chidori ordinary-attack derivatives were both human-rejected. Raw files and isolated negative evidence remain ignored/non-live; neither motion may be repackaged as an accepted attack. |
| Haley Tuffles Premade Mocap Pack | [Creator motion-capture page](https://haleytuffles.com/motioncapture); bundled `ReadME.txt` states free personal/commercial use and no credit requirement. The author records with iPiSoft and cleans in Blender. Selected `ArmsLariat.bvh` SHA-256 `EAE6D32AA4C9FAD0EADA1905182E5B2308FFB46B4C7F9E844048EACE8FA25A77`; `ArmsSlap.bvh` SHA-256 `82CB7AE1C23B4A7783F71CAD79F7F757649D3D957FA08E5913E4C5E2AFFF65CE`; `HurtPunchedStomach.bvh` SHA-256 `4CF814892ADF733300FB57C6DD07512AC9359B502E02A2C00EA100859173699A`; `PushedBackwards.bvh` SHA-256 `122D0C49F0EE5A6C65C36FC1F85E8544A26E918BADA2BD5370FCC75E0706964B`; `ReadME.txt` SHA-256 `0890A5A4F1C1F91732CA960B89758077B6867581762DF9DBECEB728633BC3C51`. | Phase O/P Lariat and slap derivatives were not accepted as ordinary attacks. Phase R uses only the hurt/backward takes as red target hit reactions, triggered on confirmed hits; they do not define the attacker motion. Raw files remain ignored and derivatives are non-live pending human review. |
| ACCAD Open Motion Project, Male-2 General Movements | [Official page](https://accad.osu.edu/research/motion-lab/mocap-system-and-data), CC BY 3.0. | Crouch idle, stand-to-crouch, crouch-to-lie, lie-to-crouch and crawl takes provide the real-human low-posture mechanics. Project SEELE trims, retargets, loop-closes and target-constrains the derivatives; raw BVH files remain ignored. |
| Cologne Motion Capture Database (CMCD), `KingKong2` | [Official licence page](https://mocap.web.th-koeln.de/about.php), CC BY 4.0. | Selected right/left creature swipes and a forward pounce supply the Unit-01 berserk body mechanics. The source remains human performance capture; Project SEELE performs axis normalization, Tiger retargeting and runtime constraint repair. |
| `amc2bvh` 0.1.0 | [Tom Copeland repository](https://github.com/thcopeland/amc2bvh), MIT | Local-only deterministic ASF/AMC to BVH conversion for Blender. The binary/source archive remains ignored; no executable is shipped in the mod. |
| GenoView Inverse Kinematics / Foot Locking | [Daniel Holden source](https://github.com/orangeduck/GenoView-InverseKinematics), MIT; article [Inverse Kinematics and Foot Locking](https://theorangeduck.com/page/inverse-kinematics-foot-locking) | Algorithmic reference for velocity-based contact annotation, shared-pelvis two-leg IK and offline contact locking. Project SEELE's implementation operates on its own EVA skeleton and data. |
| Motion Matching example | [Daniel Holden source](https://github.com/orangeduck/Motion-Matching), MIT | Reference architecture for trajectory features, database search, pose inertialization and contact fix-up. The external checkout is ignored; only independently adapted Project SEELE code may ship. |
| ozz-animation | [Official repository](https://github.com/guillaumeblanc/ozz-animation), MIT | Data-oriented sampling/blending reference. No native ozz binary is currently linked into Forge; the Java renderer follows its phase-synchronised local-pose blending principles. |

`tools/inspect_humanoid_motion_library.py` inventories source skeletons and
actions through the same Blender importer used by production.  The reusable
`tools/build_eva_motion_database.py` collapses the source spine/clavicle chains
onto the EVA hierarchy, calibrates against a standing idle rather than a
T-pose, changes coordinate systems, records 30 Hz normalized quaternions and
annotates left/right foot contact. No Evangelion animation, footage or official
asset is present in this database.

CMU trials are segmented by `analyze_bvh_locomotion.py`,
`analyze_bvh_jump.py` and `segment_bvh_combat_motion.py`.  Retargeted candidates
are built by `build_eva_cmu_motion_candidates.py`, then rejected unless both
`audit_eva_motion_database.py` and the exact-matrix Blender mesh audit are
green.  `refine_eva_motion_database.py` performs velocity-aware contact
annotation, fitted stride extraction, shared-root correction and two-leg IK;
`promote_eva_motion_candidates.py` refuses promotion from a failed audit.


## R04 CRT 工作终端（2026-09-08）

`textures/block/nerv_workstation.png` 为内置 imagegen 生成的原创绿色单色屏幕 UI，搭配项目原创的 CRT 外壳、底座与键盘模型；它是装饰工作终端，不替代已实现的指挥室控制系统，也不显示实时遥测。提示围绕 1990 年代日本机房显示风格、MAGI 三子系统、波形与节点图；未复制官方标志或原画。SHA-256 与完整本机来源记录见 `artifacts/world_motion_r04/asset_manifest.json`。

本轮清理的 NERV 叶片标志及 MoCap Online 持枪动捕重定向结果保留在本机资源目录，不进入仓库或发行物。

2026-09-08 R05：空手站立右键重击使用 [ACCAD Open Motion Project](https://accad.osu.edu/research/motion-lab/mocap-system-and-data) 的 `Male2_E4_CrossRight`，版权归 ACCAD / The Ohio State University，按 [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/) 署名。派生数据经过裁剪、EVA 比例重定向、脚底约束、肘部修正、握拳和时长映射，详见 `motion/eva_heavy_right_cross_r05.json` 的 provenance。MoCap Online Demo `MOB1_CrouchWalk_F` 与相关持枪动捕重定向仍仅用于本机私有资源，未纳入仓库。

## R06 建筑饰面与姿态（2026-09-08）

`tools/build_nerv_architectural_assets.py` 独立绘制七种 128×128 建筑贴图及匹配模型：灰蓝墙板、红线墙板、浅色地板、警戒门槛、嵌入式灯具、导向盲道和警示盲道。矢量源位于 `tools/art/nerv_architecture/`；本轮未把网上原画、照片或剧照变成贴图。原 TV 和现实设施的研究链接见 [R06 记录](WORLD_MOTION_R06.md)。

单膝、扶地与卧姿转换由 `tools/author_eva_rifle_stances_r06.py` 在已测量骨架上编制，使用接触约束和双四元数接缝计算；不称作新下载的真人卧射。组合文件仍包含此前本机 MoCap Online 派生动作，保留在 `run/projectseele-local-maps/eva_body_r06.json`，不随仓库发布。售票机与时钟直接使用已经安装的 MTR 4.0.5 模组方块，没有复制或重发其素材。

## R07 原创试验机与军事港区（2026-09-09）

`eva_prototype` 的 83,432 个三角形、46 个部件和 1024×512 材质由 `tools/build_original_eva_prototype_r07.py` 从放样、装甲面、接缝及关节几何创建，没有复制原有 EVA 网格。复用项目公开的 70 骨接口与公开动画；用户尚未提交的原三机资源保持原样。原创造型草图通过内置 imagegen 生成，提示/方式/本机路径记录在 `artifacts/world_expansion_r07/prototype_design.txt`，草图不是游戏截图。实际网格预览由 Blender 渲染。

港口两艘固定舰体、基地建筑及标线为本项目原创建造；未导入查找过的 Planet Minecraft 舰艇文件。SBW 的坦克、飞机、巡逻艇、舰炮、近防炮与激光塔通过原模组使用，未拆出其保留权利的模型、贴图或音频并入本项目。依赖版本、SHA-512 和官方分发 URL 位于 `tools/r07_vehicle_mods.json`，下载物仅保存在忽略目录。详细来源、能力边界与验收记录见 [R07](WORLD_EXPANSION_R07.md)。

## R08 黑金试验机与历史驱逐舰（2026-09-09）

R07 的两艘简化原创舰体已被本机私有导入替换。实际使用的是 Nekoseal 的 [IJN Destroyer Division 6 (Akatsuki Class Destroyers)](https://www.planetminecraft.com/project/ijn-destroyer-division-6-akatsuki-class-destroyer/) 公开下载世界，ZIP SHA-256 为 `6e3fafaffd9060fec1f962890c7d5102ca65c7d0c63c48a4438dfd03029b2472`。从四艘模型中选择两艘约 238×23 格的舰体，保留作者方块和细节，旋转后按海平面安放；移除了源模型的不可见 barrier，并为本地图另做泊位和登舰桥。作者署名位于登舰点，下载来源及测量记录在忽略的 `artifacts/world_refinement_r08/ships/`。源世界、导入后世界及含其几何的导出图仅供本机使用，不作为 MIT 模组素材再发布。此前未成功下载的 Yukikaze 文件未用于本轮。

试验机保留用户已认可的原创设计图作为造型参考，通过 `tools/build_original_eva_prototype_r08.py` 重新建立黑金装甲轮廓和关节细节。最终模型为 98,722 个三角形、46 个网格部件，沿用公开 70 骨接口；没有从既有 EVA 网格复制顶点。模型、材质与构建脚本是本项目原创资源。材质在同一套资源中更新，运行时模型合同随之更新；三张原机型待提交资源按用户基线保留。离线 Blender 图用于检查几何，原生游戏图用于确认实际加载结果，两者不能混称。

码头桁架、容器端门、基地分隔和维修设施、黑色井筒外罩、机库屋面与平台下部结构均为本项目方块建造。现实参考和 TV 空间关系见 [R08 原作布局核对](TV_LAYOUT_REFERENCE_R08.md)；没有把官方剧照、照片、音频加入发行包。

## R09 金字塔饰面（2026-09-09）

新增金字塔外墙和标识方块的模型由 `tools/build_r09_pyramid_materials.py` 构造，引用原版 black/red concrete 纹理，没有复制原版纹理文件。南面经典 NERV 叶片与字标使用本机已经存在的 `run/projectseele-local-maps/nerv_logo.png` 提取方块遮罩，受限于分辨率省略微小格言；原图、遮罩、含图案的存档及导出图保持本机私有，没有将 NERV 位图加入公开资源包。单向窗渲染与旧存档兼容处理为本项目代码。造型和布局研究见 [R09](WORLD_REFINEMENT_R09.md) 与 [TV 对照](TV_LAYOUT_REFERENCE_R08.md)。


## R11 EVA-UN、工业吊机与识别图样（2026-09-10）

EVA-UN 的分层黑金装甲、单目、真实背部机械及吊机由项目程序构造。原三机的局部背部切孔仅作用于本机私有网格；不把第三方网格加入公开资源。原创试验机的公开模型、70 骨动作接口和新增机械节点继续由项目维护。

UN 徽记的矢量绘图来源为 [Wikimedia Commons / Emblem of the United Nations](https://commons.wikimedia.org/wiki/File:Emblem_of_the_United_Nations.svg)，Joowwww 绘制、Colohisto 清理，来源页为 PD-self。参照 [UN 官方徽记说明](https://www.un.org/en/about-us/un-emblem-and-flag)。该图样用于试验机的几何徽记和本机军事场景标志，来源与派生记录见 `artifacts/world_motion_r11/references/un_asset.json`。

SBW 的七种载具模型覆写保留在 `run/resourcepacks/eva_real_model`。文字在实际装甲、机翼或舱框识别板上随骨架运动。白／黑色块只写入原图集中未被原有 UV 引用的位置，图集尺寸、原多边形和原 UV 引用不变；原模型、贴图及派生覆写不作为本项目 MIT 素材发布。两艘历史驱逐舰继续沿用 R08 私有导入及作者署名。

本轮低姿态爬行属于在既有测量支撑姿态上的原创约束动作，不标为真人动捕原片。受击与机械音效复用项目已有原创合成资源。实际 TV 插入画面和线稿仅用于本机研究，未进入发行包。详见 [R11 记录](WORLD_MOTION_R11.md)。

## R12 动捕改编与吊机细节（2026-09-10）

CMU 18_03、18_05／19_05，Bandai Namco Research dataset-1 的职业演员出拳，以及 Haley Tuffles 的正蹬、跳跃、倒地、落地、受推和跪姿经本地骨架适配与接触修正组成 R12 演出。BNR 数据为 CC BY-NC 4.0，混合派生成品保存在本机 `run/projectseele-local-maps/first_battle_r12.json`，公共资源保留 R10 回退。源文件、许可和哈希索引由 `tools/prepare_human_sources_r12.py` 生成；完整出处、使用范围和真人／人工编排区分见 [R12](WORLD_MOTION_R12.md)。

吊机的倒角铸件、端盖、走台、滑轮、液压支撑和夹爪为本项目原创几何。借助 Konecranes 的公开工业产品资料理解卷扬布局，没有导入其 CAD、图片或商标。电影音轨继续使用项目既有原创合成音效，验收视频的音频是按实机事件时刻混音的独立音轨。

## R13 背部插入口（2026-09-10）

负责人提供的四张 TV 插入栓截图仅作本机造型和动作参考。原三机沿用私有 Tiger 模型的双圆点盖板和贴图，经几何拆分、归属修正、切孔及侧翻铰链适配后仍保存在私有包。UN 的背部服务盖和内部管道来自本项目原创模型；新夹具的齿圈、叉爪、驱动杆及软管为原创程序几何。公开数值接口记录每台机体的测量位置，完整过程及素材边界见 [R13](EVA_DORSAL_TV_R13.md)。

## R15 工作人员与门（2026-09-11）

`staff_misato`、`staff_ritsuko`、`staff_maya` 及六套通用 NERV／UN 制服由 `tools/build_staff_skins_r15.py` 原创绘制。Planet Minecraft 的候选角色皮肤下载未成功，未进入本轮素材。门的分缝、边框、识别条和状态指示为项目原创建模，使用原版白色混凝土纹理进行着色，没有复制该纹理文件。

R15 战斗继续在 R12 私有动捕和角色几何基础上改编；混合派生动作仅保存在本机 `first_battle_r15.json`。录像是实际游戏画面，配原创合成音效离线混音。Distant Horizons、Embeddium、FerriteCore 来自各项目官方 Modrinth 分发，下载脚本固定版本并验证 SHA-512；第三方 JAR 不提交到仓库。详见 [R15](STAFF_WORLD_R15.md)。


## R19 世界修补与 UN-00（2026-09-17）

新的道路灯头、站台／住宅／UN 座椅、发射区管道与支架、NPC 发型附件为项目原创几何；道路半砖引用 Minecraft 自带混凝土材质，未复制原版纹理文件。车站时刻牌读取实际 MTR 预测数据。参考图片及用户 Bilibili 片段仅保存在本机研究目录，不进入公开资源或游戏纹理。

EVA-UN-00 的两次 Lux3D 输出作为原始候选存档，未作为最终公开网格；公开的 139,806 三角形版本由 `build_un00_body_r19.py` 与 `attach_un00_dorsal_r19.py` 构造，沿用本项目原创背部机械。私有动作仍留在 `eva_real_model`，原三台用户机体资源不覆盖。人物恢复本机既有包中的像素皮肤，新增发型为项目原创模型。

依赖新增 Xaero’s Minimap 26.5.0 和 Xaero’s World Map 1.46.0，官方文件及 SHA-512 在 `tools/client_navigation_r19.json`。Acedium 0.2.7-beta 仅供独立试验，不随默认包分发。详情与造型出处见 [R19](WORLD_REPAIR_R19.md)。

## R20 场景与交接（2026-09-17）

斜坡导轨、承重腹板、纵向检修管线为 `build_transfer_mesh_r20.py` 生成的原创工程几何，使用场景固定渲染器，未嵌入参考视频纹理。站台、灯带、操作台和导向标识沿用项目已有原创资源，按实际道路和 MTR 几何布置。参考来源见 [R20 记录](WORLD_REBUILD_R20.md)。

负责人要求暂停 UN 模型制作；本轮私有 `eva_real_model` 资源包与冷备份逐文件相同。Pro 参考包以明确文件清单收录概念图、用户参考、Lux3D 原始候选及 R19 兼容模型／骨架／机械接口，不含账户凭据或本轮未采用的实验候选。该包保留在本机，未纳入公开仓库。

R20 视频取自实际 Minecraft 帧缓冲，按原时间剪辑，无生成或补间的运动画面。视频不带音轨；当前运行时原创音效保持。

## R21 机械声、播报与导向牌（2026-09-18）

轨道、液压、锁闭、弹射及固定音高双鸣警报由本项目合成，没有截取 TV 音轨。初版连续滑音警报已按负责人反馈更换为短促的 660 Hz 双鸣，压低峰值和高次谐波。

中文播报为本项目原创文本，使用 Microsoft Xiaoxiao 神经语音生成，不模仿具体配音演员。生成工具为 [edge-tts](https://github.com/rany2/edge-tts)，声线资料见 [Microsoft Speech 语言支持](https://learn.microsoft.com/azure/ai-services/speech-service/language-support?tabs=tts)。语音预先导出为本地 OGG，游戏运行时不联网合成；文本、参数、文件校验值和时长见 `artifacts/world_repair_r21/audio_v2`。重新生成以 `refine_facility_audio_r21.py` 为准，旧的 Huihui 版本仅留作比较备份。（这批中文播报已被 R45／R66 日语设施广播取代，`refine_facility_audio_r21.py` 自 2026-12-04 起拒绝运行，免得把普通话写回。）

12 块设施导向板复用本项目的金属显示板几何与游戏字体，在实际固定墙面上安装，按真实岔路给出目的地和换层方式。它们使用独立的导向数据模式；车站原有时刻板仍读取真实 MTR 运行信息。

使徒来袭的全局警报也引用同一固定双鸣音频，避免旧带颤音的警号继续出现；警报触发、解除和原音量不变。

## R21 UN 双机私有模型

Lux3D 原始网格、本地涂装与蒙皮处理、Pro 原始交付和 Blender 源文件保存在本机 `artifacts/un_models_r21`。实际选用 Lux3D 两个已完成任务的几何，经本地装配、测量与原生驾驶测试后接入独立 UN-00／UN-01 资源；未提交生成网格或参考图到公开仓库。来源、预算、验证与文件边界见 [UN 双机记录](UN_MODELS_R21.md)。

## R23 增量

- `nerv_direction_panel` 为原创紧凑壁牌，复用自有时刻表绘制，避免指路牌占用通道。
- `tools/build_tv_machinery_r16.py` 的常驻运输架上部增加原创检修视口；`refine_carrier_viewport_r23.py` 只重建该部件，未改变其他机械部分或加入原片素材。
- R23 两台 UN 的手部／光学改造与三驾驶员皮肤仅安装在本机私有资源包。完整皮肤来自用户已下载文件，原像素未改；其来源哈希和安装凭据保留于 `artifacts/access_r22/asset_stage.json` 与 `artifacts/facility_r23/asset_install`，公开前仍需各自的再分发许可。

## R24 环境、对白与作战（2026-09-19）

- `mesh/period_details_r24.json` 是 `tools/build_period_props_r24.py` 的原创几何：公共电话、时钟、陈列与茶室设施、监测台、推车、自行车、饮料机和邮筒等。1990 年新宿、1989 年东急档案及 UR 团地照片仅用于观察，来源、改编和 AI 材质提示词见 [美术记录](ART_DIRECTION_R24.md)。
- 侧室工具箱的 `textures/entity/chest/nerv_equipment_r24.png` 由项目原创 SVG 图集栅格化生成，可编辑源为 `art_sources/nerv_equipment_chest_r24.svg`；没有复制原版箱子纹理，库存和方块身份不变。
- `textures/block/period_station_concrete_r24.png` 为内置 image_gen 辅助生成的新地面材质，经技术缩放接入；不是官方场景截图或下载照片。AI 生成来源与原始提示词随项目明确登记。
- `sounds/shamshel_whip_charge.ogg`、`shamshel_whip_crack.ogg`、`period_phone_busy.ogg`、`staff_radio_connect.ogg`、`staff_radio_ack.ogg` 为固定种子原创合成，无录音采样；生成器为 `tools/build_tv_audio_r24.py`，按仓库 MIT 许可。
- `data/projectseele/nerv_dialogue/profiles.json` 为本项目原创对白，不是原剧台词转录。TV 章节目录用于事件顺序，已实现作战和未来章节分别标识。
- 夏姆榭尔新的骨骼轨迹和接触代码为本项目编写；现有本机身体依旧是先前登记的私有研究模型，新增动作不会改变原身体素材的许可状态。
- 开源与视频计划见 [公开准备](OPEN_SOURCE_RELEASE_R24.md) 和 [B 站制作方案](BILIBILI_AND_COMMUNITY_R24.md)。上述文件没有把许可询问信当作已经获得许可。


## R25 通信、步枪与可选写实材质

- `tools/build_radio_audio_r25.py` 生成原创卫星电话物品几何及重型步枪声。枪声由冲击噪声、低频衰减和机械尾音合成，无原剧音频。
- `tools/refine_crouch_support_r25.py` 仅在既有私有动作上调整双腿支撑，私有动作 JSON 留在本地，不加入公开仓库。
- 机库控制架由项目程序模型修改；`tools/refine_plug_frame_r25.py` 与 `audit_plug_machinery_r25.py` 记录三机插入栓扫掠包络。
- 写实基础材质候选为 illystray 的 [rotrBLOCKS](https://modrinth.com/resourcepack/rotrblocks)，V87、128×、2D Foliage。固定版本、官方 CDN 和散列见 `tools/realistic_pack_r25.json`。[作者条款](https://illystray.com/terms/) 允许个人使用、禁止重新分发；其 ZIP 和像素不进入 Git 或共享客户端包，使用官方直连下载。保留作者原档，置于 EVA 专用包下方。

## R29 运输机与核爆声画

- `tools/build_un_transport_r29.py` 生成原创 UN 垂直起降运输机及自行载台，几何接入既有设施网格；没有下载或改编第三方飞机网格。
- `tools/build_finale_audio_r29.py` 以固定种子合成 `angel_nuclear_finale.ogg`，不含电影、动画或现实爆炸录音。烟云和十字架为实时程序几何。
- 可选 [Complementary Unbound r5.3](https://modrinth.com/shader/complementary-unbound) 保留作者原文件，使用 [Oculus](https://modrinth.com/mod/oculus) 加载。固定官方 CDN 与 SHA-512 见 `tools/city_shaders_r29.json`；不将光影 ZIP 放入本仓库或交付压缩包，客户端脚本从作者来源下载。


## R30 设施、广播与 UN 模型

- `nerv_sign_post`、室内灯具细部和机场候机区配置为本项目编写的原创几何与布局；固定灯具和可切换指挥室照明不依靠后期抬亮截图。
- `pa_signal_r30.ogg`、`pa_blue_r30.ogg`、`pa_alert_r30.ogg`：2026-12-04 按负责人"语音一律日语、只改中文字幕"改为日语（「異常反応を探知。」「パターン青、使徒です。」「総員、第一種戦闘配置。」，1.60 / 1.60 / 2.66 s），声音与 R66 设施广播相同：Microsoft Edge 在线 TTS `ja-JP-NanamiNeural`（音高 −2 Hz，语速 −4%，「パターン青」一句为放进 1.68 s 预算用 +0%），经 edge-tts 7.3.1 合成，−18 LUFS、峰值 −2 dBFS，100 Hz–8.5 kHz 带通。原文为本项目自写短句，未使用原剧录音或模仿配音演员；中文字幕未改。R30 版是普通话（Xiaoyi／Xiaoxiao）。这三条事件 e93f851b（2026-09-23）到 2026-12-05 之间没有代码调用；2026-12-05 负责人定为使徒警报开场的设施广播，由 `TvMissionAlertR30` 随前三条报告依次播放（开始后 3.0 / 4.75 / 6.5 s，同一条设施广播路径），此时「総員、第一種戦闘配置」由 `pa_alert_r30` 说，不再接 `pa_combat_r31`；`pa_combat_r31` 只在萨基尔序章之后从第三条报告续播时使用。生成器 `tools/build_mission_audio_r30.py`（只需 numpy 和 soundfile，`--voice mei` 为离线 Open JTalk "Mei"），本机来源、时长和散列在 `artifacts/facility_r30/mission_audio/sources.json`。
- UN 原始网格分别来自本轮既有 Lux3D 任务 `3672326`、`3672329`。本地工具保留比例与原 UV，重新分区、制作独立骨架、关节、手指、光学部件、铭记和背部喷口，并在 Blender 中烘焙新涂装；不是将原始生成结果直接作为成品。原件、编辑模型与检查记录留在本机私有工件目录。
- 材质按 [shaderLABS LabPBR 1.3](https://shaderlabs.org/wiki/LabPBR_Material_Standard) 编码，配有 4K 基色、粗糙度/金属度、LabPBR 和受供电状态控制的发光资源。法线贴图采用平法线，曲面细节由实际几何及顶点法线提供，未把平图宣称为细节烘焙。
- R30 的五个 ZIP 是用户现有文件的私人部署备份。独立材质、光影包内保留已下载的作者原始 ZIP 和说明，不进入 Git，也不作为项目公开开源发布物。

## R31 对白与设施广播

`data/projectseele/nerv_dialogue/profiles.json` 的 253 句为重新编写的项目原创中文对白，人物写法参考 TV 系列官方剧情介绍；具体来源和取舍见 [R31 对白记录](DIALOGUE_AUDIO_R31.md)。没有复制原剧完整台词。人物发言只显示文字。

18 段设施广播由 `tools/build_facility_audio_r31.py` 使用标准 Microsoft Xiaoxiao 神经语音生成，原有事件名保持兼容，新增 `pa_combat_r31.ogg`。没有模仿具体演员、使用克隆音色或截取原剧录音。文本、参数、时长和 SHA-256 记录在本机 `artifacts/dialogue_audio_r31/sources.json`，样音为 `facility_pa_sample.mp3`。角色对白、设施广播和公共交通提示使用独立触发途径；R30 的角色报告语音已停止调用。（这 18 段普通话已被 R45／R66 日语版取代，见下文"R66 设施广播"。）


## R32 gameplay motion (2026-09-23)

- Haley Tuffles: https://haleytuffles.com/motioncapture — author permits any use; credit retained. Selected source actions: StanceBoxer, ArmsJabBoxer, ArmsSinglePunch, ArmsSimpleLariat, ArmsCloseRangePunch, ArmsGrappleKnockdown, LegsStomp, AerialSlapDownwards, LegsDivekickFightingGameInspired and SlapDownwards.
- Quaternius Universal Animation Library, Standard free release: https://quaternius.com/packs/universalanimationlibrary.html — CC0. Uses Jump_Start, Jump_Loop, Jump_Land; the UAL2 free rig reference is decoded for calibration. No paid Source kit was acquired.
- `tools/author_gameplay_motion_r32.py` retargets to five measured local EVA rigs and Sachiel. Generated private runtime profiles retain each selected source path and SHA-256. Source assets and the owner's model pack are not committed with this code update.
- Runtime uses the actual pose for hit sweeps and maintains joint centres through blending. These are adapted motion performances, not animation assets taken from God of War, GTA V or official Evangelion footage.


## R33 grounded combat and machinery (2026-09-24)

ACCAD Open Motion Project, Advanced Computing Center for the Arts and Design / The Ohio State University, [official source](https://accad.osu.edu/research/motion-lab/mocap-system-and-data), [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/). R33 uses Male2 E1 JabLeft, E4 CrossRight, E5 HookLeft, E14 BodyCrossRight, E3 Advance, E5 Retreat, E9 SideStepLeft, E10 SideStepRight, and A1 Stand for calibration. The derivatives are trimmed, retargeted to five EVA rigs and Sachiel, cycle-corrected and constrained at the support toes. Source hashes and exact frame ranges are recorded in the private runtime profiles. Raw recordings are not committed; this attribution must accompany distributed derivatives.

The black carrier truss and twelve-arm maintenance equipment are original procedural geometry by Project SEELE, generated by `tools/build_bay_machinery_r33.py`. No film frame, commercial game model or downloaded texture is embedded in these meshes. Other unchanged motion/asset licenses continue to apply.

## R34/R35 experimental combat foley and launch hydraulics (2026-09-24)

Recorded combat foley derivatives use the following CC0 1.0 recordings: [Punch by qubodup](https://freesound.org/people/qubodup/sounds/482134/), [Whoosh by qubodup](https://freesound.org/people/qubodup/sounds/60013/), [iron hitting concrete by rifualk](https://freesound.org/people/rifualk/sounds/613466/), and [Heavy Metal Impact 2 by magnuswaker](https://freesound.org/s/614063/). Edits comprise excerpting, pitch/speed changes, filtering and layering; no claim of original TV audio is made.

`facility_hydraulic_launch.ogg` is a 3.2-second edited excerpt of **Hydraulic Press** by **Luan-Van-Den-Berg**, [source](https://freesound.org/people/Luan-Van-Den-Berg/sounds/708004/), [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). Changes: start at 1.46 seconds, mono conversion, 45 Hz highpass, 5.5 kHz lowpass, short fade-in/out. This attribution must accompany distributions of the derivative.

The optional local `eva_roar_r34` audition pack is not part of this repository. Its EVA-labelled community upload has no independently verified master-recording provenance or redistribution license; it must not be described as CC0 or verified original TV Japanese audio.

## R36 recorded movement and contact foley (2026-09-24)

R36 revised ground motion (2026-09-25) reuses the permitted Haley Tuffles captures above and adds `ArmsSinglePunch2` for the opposite-side follow-up. `author_combat_performance_r36.py` records the source file and SHA-256 for each derived clip. The earlier R36 wrist-path experiment is retained as a rejected comparison and cannot overwrite the active profiles from its CLI.

The following recordings are licensed CC0 1.0 on their original Freesound pages:

- Philipp Grzemba / Sheyvan: [Metal Impact Container 1 5](https://freesound.org/people/Sheyvan/sounds/569413/).
- newagesoup: [long-metal-hit-01](https://freesound.org/people/newagesoup/sounds/337832/), originally edited from EpicWizard's shed-door recording, as credited on the source page.
- Nox_Sound: [Foley Object Metal Oven Creaks](https://freesound.org/people/Nox_Sound/sounds/585734/), [Strong Stone Impacts with Debris](https://freesound.org/people/Nox_Sound/sounds/554148/), and [Rocks/Stones Impacts](https://freesound.org/people/Nox_Sound/sounds/567701/).
- velcronator: [Whoosh 01](https://freesound.org/people/velcronator/sounds/733888/).
- TRP: [210415 Punching bag, foley, ms](https://freesound.org/people/TRP/sounds/616953/), separately selected body-impact takes.

`tools/build_combat_audio_r36.py` fetches the public HQ preview files and authors mono game cues through excerpt selection, pitch/speed changes, equalization, fades and layering. Generated names end in `r36_<take>`. They are edited recordings, not original Evangelion TV sound effects. Source pages, original hashes and per-output hashes are retained in the local build manifest. The generator does not generate a new roar or sample an anime soundtrack.

## R37 TV jaw and feral action (2026-09-25)

The Unit-01 jaw is a derivative of the existing credited Tigerar1 CC BY-SA model, split at its painted serrated armour seam. The inset red interlocks, continuous mouth lining and edge bevels are original procedural geometry; the TV episode-2 production cel and broadcast frame were visual references only and are not included in the assets. The rejected external white dental arch is not installed or distributed. `tools/build_tv_jaw_r37.py` preserves a local source snapshot and writes an exact mesh/skeleton hash manifest.

The R37 feral clips adapt the already permitted Haley Tuffles recordings `ArmsSlap`, `ArmsLariat`, `ArmsSlapUpwards`, `ArmsSinglePunch2`, and `SlapDownwards`, with retargeting, timing changes, continuous supports and new claw finger poses. SNK's Iori material informed the attack direction only; no SNK model or animation data was imported. Source SHA-256 values remain in each private profile. R37 LabPBR derivatives use the existing credited colour/normal/material maps and generated shallow normal and reflectance channels; no official frame is used as a texture. Existing source-model licenses remain applicable.

## R38 facility shader (2026-09-25)

`ComplementaryUnbound_r5.3_SEELE_R38.zip` derives from the pinned Complementary Unbound 5.3 file and the existing LCL compatibility derivative. It retains the author's archive and license files and adds a spatially blended indirect-light floor in the surveyed facility volumes. The pinned original archive remains unchanged. Source/output SHA-256 and the modified shader path are recorded by `tools/build_facility_shader_r38.py`; no new model, animation recording, or official EVA image/audio was downloaded for R38.

## R40 performed roar and doors (2026-09-26)

`eva_berserk_performed_r40.ogg` adapts [Monster roar by colorsCrimsonTears](https://freesound.org/people/colorsCrimsonTears/sounds/537883/), licensed CC0 1.0. The source is the author's performed inhaled breath, not an anime recording. Changes: 0.88 resample pitch, mono 48 kHz, a 48–7000 Hz passband, mild compression and fades. `tools/build_roar_r40.py` checks the saved source hash; the original page, source and output hashes remain in the local R40 manifest. The conflicting optional R34 audition pack is deselected in the R40 client. Subjective auditory likeness has not been certified by an audio-inspection tool.

[Macaw's Doors](https://modrinth.com/mod/macaws-doors) by Sketch Macaw and Sketch Peachy is pinned to Forge 1.20.1 version 1.1.5 (Modrinth version `n8BlIUm3`). Its distribution metadata declares MIT. `tools/fetch_facility_doors_r40.py` verifies the upstream SHA-512; client and server both need this dependency for the new storefront entrances. Development uses ForgeGradle remapping; the unmodified upstream JAR is the deployment dependency.

## R40 offline deformation workflow

[libigl 2.6.3](https://libigl.github.io/tutorial/#as-rigid-as-possible), distributed under MPL-2.0 for the core functions used here, is an offline authoring dependency. It is installed from the pinned official PyPI wheel into the ignored local geometry runtime. It is not added as a Minecraft runtime dependency. Installation metadata and the wheel hash are retained in the R40 artifact report.

The paired Sachiel surface retains the existing private mesh topology/UVs and their original model licenses. Its authored soft-tissue motion uses ARAP with rigid anatomical attachments, grounded EVA supports and shared optical/socket curves. Original TV episode 02 was viewed for the reach, enclosing silhouette and core contact; no broadcast frame or audio is embedded. The public authoring tools do not contain third-party geometry. The saved `.blend`, private movie JSON, binary surface and native review videos remain local artifacts.

## R42 hands, optics and furniture (2026-09-28)

R42 gameplay/body/paired profiles derive from the previously credited private rigs and motion sources. Changes include an anatomical palm frame, finger articulation, elbow continuity, explicitly authored punch phrases, a non-looping airborne pose and paired timing/support corrections. Existing licenses continue to apply. TV episode-2 footage was viewed as a motion reference only; no footage, frame or soundtrack is included in the release.

The red and dormant-black eye textures are runtime colour derivatives of the existing eye alpha mask. The soft smoke density sprite and three baked seating models are original procedural assets. Wall artwork uses the pre-existing local images through a normal depth-tested block renderer; no new official image is embedded. The [Tokyu 1990 Den-en-chofu station photograph](https://tokyu.shibuyaphotomuseum.jp/detail/1765/) was viewed for entrance and pavement references and is not redistributed.

## R44 residential plaster (2026-10-01)

`assets/projectseele/textures/material_sources/residential_plaster_original_r44.png` is a new original bitmap produced with the built-in image-generation tool, without input images. Its full prompt and SHA-256 are recorded in `artifacts/rebuild_r44/city_expansion/misato_material_root_cause_v1/original_plaster_provenance.json`. The untouched 1254-pixel source is imported as a 512-pixel central sprite with Minecraft's native atlas `unstitch` source. No global quartz texture or PBR map is replaced.

The domestic finish is an original interpretation of pale matte apartment walls. A reproduced TV kitchen frame was viewed only as a material/proportion reference; the exact episode cut remains unconfirmed. That frame is neither embedded nor redistributed. In-game material, tiling and whole-room visual acceptance remain pending until the R44 native review.

## R45 anatomical hand candidate (2026-10-02)

### R45 physical constraint correction (2026-10-04)

`physics/AngularConeConstraintR45.java` adapts the Zlib-licensed [JBullet ConeTwistConstraint](https://github.com/stephengold/jbullet/blob/master/src/com/bulletphysics/dynamics/constraintsolver/ConeTwistConstraint.java). The original licence and authors remain in the source. Changes are explicitly marked: ordinary Java temporaries replace instrumented stack allocations; angular correction is expressed as the radial angular error to the existing ellipse, instead of its dimensionless squared ratio. The distinction follows the angular-error formulation documented by the [current Bullet implementation](https://github.com/bulletphysics/bullet3/blob/master/src/BulletDynamics/ConstraintSolver/btConeTwistConstraint.cpp). This is a local adaptation, not an upstream library upgrade. Native input captures, diagnostic omissions and the before/after root-cause record are in `artifacts/rebuild_r45/motion/physics_replay_v158`; that record does not claim completed visual acceptance.

The isolated hand candidate uses the CC0 MakeHuman base mesh, default skeleton and vertex weights from commit `a8bc2d54ff0ac92e78ff71431b1023eda42bf482` of [makehumancommunity/makehuman](https://github.com/makehumancommunity/makehuman/tree/a8bc2d54ff0ac92e78ff71431b1023eda42bf482). The project's [official asset licence](https://static.makehumancommunity.org/about/license.html) and `LICENSE.ASSETS.md` distinguish graphical assets from application code. No MakeHuman application code is incorporated. The source files, licence copies, immutable download URLs and SHA-256 values are recorded under `artifacts/rebuild_r45/models/hands/makehuman_reference`.

Root-authored processing fits a coherent hand surface to EVA proportions, rebuilds a neutral finger rig and rebinds the skin. TV hand/foot design drawings were viewed as shape references; no reference image is copied into this candidate. Existing private EVA texture licensing remains unchanged. This is a development candidate, not a statement that the hand appearance, weapon contact or release asset admission has passed.

2026-10-23：原零／初／二号机及三号机已安装本项目重新制作的自然拳目标、连续腕口和实体背甲片。自然手面沿用上述 MakeHuman CC0 来源；闭拳造型、甲片和连续UV图表由 `tools/author_natural_fist_r53.py` 制作，三号机适配由 `tools/transfer_unit03_natural_fist_r53.py` 完成。原机身体与私有纹理许可不变；三号机其余3387个源面保留。直拳的拳背朝上约束属于动作层的前臂旋前，并非新下载动作。原生临时姿态画面已查看，正常操纵和武器转换仍单列待完成，不能将该资源接入当作最终动作美术认可。

The [official MakeHuman system poses pack](https://static.makehumancommunity.org/assets/assetpacks/makehuman_system_poses.html) was downloaded for isolated rig diagnostics. Its fight-pose metadata names MakeHuman and CC0. Download URL and ZIP hash are in `artifacts/rebuild_r45/models/hands/makehuman_pose_reference/source.json`; these pose experiments were not promoted. MCO crouch data retains the pre-existing private evaluation restriction. New ordinary-strike candidates use the already credited ACCAD Male2 E1 JabLeft and E6 HookRight captures, with their exact source hashes and selected frames in the candidate authoring receipts; this is not an official EVA animation asset.

R45 pressure-door leaves and hazard stripes are original vector/material work. The TV11 R07 still informed the broad blue-grey leaf, dark centre seal, restrained bevel and red-black fixed frame; no official image pixels are shipped. Door numbering uses the actual game DoorID. Cabinet and mechanical details not visible in the reference are game adaptations. TV22's passenger-cabin wall band and TV12's utility-cabin roof are separate references, not evidence that all NERV doors have the same mechanism.

The private `forward_strikes_v187` study uses the already credited Haley Tuffles `ArmsPunch1` and `ArmsCloseRangePunch`, plus Eyes, JAPAN's `karate-09-punch strong-yokoyama.bvh` (SHA-256 `e4137dc5931cf6f45bcaff9c71557e2a798f8a382e5b14758007e83ebc31c82c`, source frames 400–431). [mocapdata's original free-data terms](https://mocapdata.com/Terms_of_Use) name Eyes, JAPAN Co. Ltd. and contain both BY and BY-SA 2.1 Japan wording; retain the attribution and ShareAlike terms with any distributed derivative rather than treating this data as MIT. The study changes skeleton proportions, hinge frames, support contacts and clip boundaries; sparse source hand markers do not supply finger animation. TV19 cuts 263B/267/274 inform forward pressure as a choreography reference only. This remains an unaccepted development candidate.


## R45 Mesh2Motion 动作族与二号机独立长剑（候选）

- Mesh2Motion 官方站 https://mesh2motion.org/ 与资产仓库 https://github.com/Mesh2Motion/mesh2motion-assets/tree/main/rigs/human ：资产 CC0-1.0；应用 MIT。实际三个 GLB 共178条，完整条目/处置在 `docs/MESH2MOTION_ACTION_PLAN_R45.md`。源 Git blob、SHA-256 和文件长度保存在私有 `motion/mesh2motion_research_v190/download_receipt.json`。主要为手工关键帧，独立 mocap 包单列，不把全部动作称为真人动捕。
- 三包各用自身 REST_BIND 校准；v213/v215 候选保留源全身动作、原机体骨长、独立详细手部坐标系与源根位移。翻滚/倒地使用全身表面承托，来源不是调参生成的腕点轨迹。离线候选不等同正式装入、原生通过或用户认可。
- 新 `eva02_longsword.mesh.json` 从上表 Rainbow_Slakot CC Attribution 双头刃武器的一端改编，延长单刃，重新制作原创直柄、护手、柄帽；保留原模型与高精度粒子刀文件。原作者、原作链接与许可证不变；新增造型和动作是游戏原创推演，不声称 TV 原作二号机曾使用这把长剑。手柄v205、手姿v209独立，未覆盖旧握拳/刀握姿。
- 持盾动作制作依据：TV第六话 289/290/292/297 镜头的举盾、迎击与失衡（https://wiki.evageeks.org/FGC:Episode_06_Scene_08）；采用轮廓/受力关系，研究画面不复制进发行贴图。普通 Mesh2Motion 小盾姿势需要适配巨盾，不能直接当作已复原屋岛。

## R46 既有素材的修复与派生

- 18份机库 PA 混响：从已有本项目广播音源派生，只添加有限室内反射及响度整平。来源与台词许可沿用原音源，处理元数据见 `assets/projectseele/audio/hangar_pa_reverb_r46.json`。角色对白不新增语音。

## R53 发射仓连续装甲饰面

- `tools/gen_launch_armor_r53.py` 程序原创大板拼缝、检修盖、铆钉与粗糙度；门扇、顶部管梁及三色管线由 `LaunchChamberFinishR53` 原创几何生成。参考负责人提供的动画场景与模型照片的色彩和构件关系，不复制原画、摄影图片或其纹理进入资源。
- 实际地图只替换已测量的实墙饰面，保留原机械声明接触、门洞和三条运行通道。私人地图来源许可与原始模型许可不因本批饰面而改变。

## R47 广播、运输机与设施音效

- 机库18段PA沿用已登记的本项目日语设施广播，仅加强早反射和2.6秒室内尾响。清晰直达声保留；角色交谈仍仅文字。
- `transport_engine_r47.ogg` 改编自 [C-V: Jet Engine Start Cart.wav](https://freesound.org/people/C-V/sounds/704945/)，CC0 1.0，原作者实录J79启动设备。处理：截取稳定运转段、单声道48kHz、带通、首尾交叉淡化形成循环；两类运输机共用该实际发动机素材。
- R47液压／弹射素材含 [kr15h: DikaiPumpSystem-2023-06-02a.wav](https://freesound.org/people/kr15h/sounds/689263/)，CC0 1.0，原作者液压泵及阀门实录。轨道、门锁与重载层沿用R36登记CC0钢材／集装箱录音。
- EVA接触音强化沿用原R36石材／土壤／金属录音；短攻击吼截取原R40已登记的CC0呼吸表演，不引入官方音轨或角色配音。
- 生成器 `tools/build_audio_r47.py`；许可页面、原下载地址、处理参数及成品时长保存在 `artifacts/rebuild_r47/audio_staff/audio/manifest.json`。现场听感交由用户验收，不将峰值和时长检查称为听感通过。
- R47 三机站姿右键重击使用 Mesh2Motion `human-base-animations.glb` 的 `Melee_Hook` 与 `Melee_Hook_Rec` 连续动作，替换上一批双拳下砸；零号机持盾使用 `Idle_Shield`、`Shield_OneShot`、`Idle_Shield_Break`，二号机招架取 `Sword_Block` 的挡击姿态，初号机暴走待命使用 `Zombie_Idle`。来源沿用已登记 CC0-1.0，属于作者制作的关键帧，不能标为真人动捕或 TV 原镜头动作。生成器 `tools/prepare_motion_r47.py`，受力与巨人体态的修改属于项目原创。
- R47 零号机与二号机手部适配复用已有 MakeHuman CC0 派生手面，按各自腕部局部坐标同时迁移骨架、逆绑定、蒙皮、手指控制与持握架。没有将初号机角度直接套在不同的手骨上。既有 EVA 机体与纹理许可保持；完整模块接入见 `tools/reuse_hand_module_r47.py`。
- R47 曲面盾牌和同步实验栓支架为本项目原创程序网格及贴图，分别由 `tools/build_yashima_shield_r47.py`、`tools/build_synch_cradle_r47.py` 生成。巨盾造型参考 TV 第六话的比例和受力方式，支架是按现有插入栓接口设计的游戏设施；没有复制原画为纹理。
- 萨基尔原有变形缓存重绑只修正元数据可移植化造成的字节指纹差异。严格证明网格/UV/蒙皮数据与全部变形帧未改变；没有放松运行时指纹验证。

## R53 发射轨道电流与摩擦

- `launch_electric_burst_r53.ogg` 与三段 `launch_rail_friction_r53_*.ogg` 为本项目原创数学合成，没有采样录音、官方音轨或角色配音。生成器为 `tools/build_launch_feedback_r53.py`，使用固定随机种子、带限噪声、低频衰减及有限隧道反射；48 kHz 单声道用于游戏内定位。
- 2026-10-20 音色候选：起射拆为短接触冲击、低频电磁脉冲及逐渐变暗的反射，减少尖锐长嘶声；轨道接触由0.31秒改为0.74秒，适配现有12tick播报间隔，峰值由0.82降至0.34，避免和起射抢占同一响度。仍为上述原创合成，未使用官方声音。生成器现在保留192/128格衰减配置，支持独立候选资源目录。音色是否满意仍需用户试听，不能用解码或播放事件检查代替。
- 2026-10-23 音色调整：电流爆发的高频冲击与重复爆点降低，保留低频电磁冲量；摩擦主噪声上沿3100→1700Hz，时长0.74→0.88秒、间隔12→14tick，长渐入出形成连续摩擦。响度和火花密度随实际速度增加，避免起步就满强度。仅重生成原四个原创声音，未引入新来源。
- 时长和解码测量见 `assets/projectseele/audio/launch_feedback_r53.json`；按用户要求不再生成文件指纹记录。启动电流声只绑定正式发射的首次实际运动提交；摩擦声与火花绑定真实轨道接触点和实际速度。离线解码通过不代表实际场景听感已验收。

## R53 用户提供的托盘步枪

- 2026-10-21 用户提供 `evangelion-pellet-rifle.zip`，SHA-256 `0743aaf30582bce9730b5a4508277bd18712e11ca28e1bb7fe047e0bff9c40c6`。完整9136三角面、2048×2048原底色及AO／法线／粗糙度／金属度来源均为该压缩包。导入、私有交付和实际握持证据见 [本批记录](R53_PELLET_RIFLE_20261021.zh.md)。
- 2026-11-05 来源确认：该压缩包即 [Joshua Burrows `Evangelion - Pellet Rifle`](https://sketchfab.com/3d-models/evangelion-pellet-rifle-d007aecd79824a688c3fc362f6da3936)（Sketchfab 页面许可 CC Attribution 4.0，2021-05-18 发布，作者自述为个人重建作品；页面面数 9,136 与本包一致，用户确认）。CC BY 允许公开再分发和改作，发布时须署名 Joshua Burrows 并附链接与许可。
- 工具仅做坐标转换、原多边形三角化及材质通道转换，不加入官方声音、截图或影像素材。上表 Oni AE 托盘步枪是另一份旧候选，与此无关，仍不可分发。

## R53 用户提供的新转移架

- 用户提供的 `industrial machinery 3d model.zip` / `(1).zip` 分别为同一8727面模型的FBX／OBJ。本批使用完整FBX、原UV／法线及4096×4096底色，仅作有记录的刚性分件和空间适配；后移踏板保持原角度。源文件哈希、导入器、原生检查和剩余工作见 [新转移架记录](R53_CARRIER_FIT_20261021.zh.md)。
- 额外96面伸缩支架为项目程序生成，使用原版铁块材质。用户提供的模型及其底色未确认公开再分发许可，保留在本地私有交付，不提交到公开仓库。

## R53 GeoFront 湖畔宣传图

- 建筑、倒金字塔湖盆、水下灯带、岸边设备、屋顶警示灯及树木均从当前单人存档导出；树木和本次湖盆整理由项目自行生成，没有导入参考图像素或官方资产。
- 离线环境照明沿用 Poly Haven 的 [Kloofendal 48d Partly Cloudy (Pure Sky)](https://polyhaven.com/a/kloofendal_48d_partly_cloudy_puresky)，Greg Zaal 与 Jarod Guest，CC0。Blender Cycles 的水体材质、细草、摄影布光、轻微辉光和金字塔上部青色轮廓线属于宣传处理；青色轮廓线没有宣称已安装到游戏。

- 最新共尖湖面修订保留实测建筑中心、顶点和水下角，摄影网格将原方块台阶重建为连续斜面；水上、水下为同一网格。连续饰面与阴影透射近似属于离线渲染，并非游戏内新光影。远景森林按已安装的 12 种原生树木模板及其实际坐标实例化，没有使用参考图植被或外部树木素材。

- 10 月 18 日参考灯光实装：青蓝冠带、棱角灯点、铺装草坪边灯现已写入当前存档，使用原生海晶灯；水下暖灯使用原生赭黄蛙明灯。离线图沿已安装灯位细化发光外观与倒角，不再把冠带列为仅宣传处理。原 NERV 标志只补齐现有 N 字的七格细笔，未引入新的图像资源。

- 10 月 18 日水下可见度修订：按负责人参考画面的连续棱线要求，宣传水材质改为直线透视透射与 Fresnel 反射分开控制，保留细波反光，将吸收密度降为 0.003、散射密度降为 0.00015；这是有意的美术处理，不宣称严格物理折射。摄影机抬高以避开近岸对真实湖底尖点的遮挡，实际地图和已确认的金字塔几何均未改动。生成器为 tools/render_r53_clear_water_promo.py。

- 同日补齐实际草坪内缘的 378 格青蓝灯；湖底尖点灯圈由 18 格宽扩大到 28 格宽，实际存档与宣传场景同步。水面保留环境与场景倒影以及细波法线，不扭曲水下棱线。按负责人反馈移除额外摄影反射卡，并排除摄影面光源的镜面倒影，避免湖中出现长方形亮斑。没有导入参考图或其他新增图像素材；此摄影反射与透射处理没有作为实时游戏水材质交付。

## R55 箱根高程资源

`data/projectseele/worldgen/hakone_surface.bin.gz` 出典为国土地理院[地理院瓦片](https://maps.gsi.go.jp/development/ichiran.html)和[最适化矢量数据](https://github.com/gsi-cyberjapan/optimal_bvmap)，由本项目加工为 1:4 游戏坐标高程和水面。复用本地缓存，没有嵌入旅游照片或动画图像。42 个局部陆地 DEM 缺值经过邻域补齐；海床和芦之湖水下深度是游戏适配，不是水下测绘。来源、锚点及加工见 HAKONE_GEOGRAPHY_WORK.md。

## R63 外圈海岸线（F1）

`data/projectseele/worldgen/outer_coast.bin.gz` 的海岸位置，在实测矩形以外取自国土地理院[地理院瓦片・標高タイル](https://maps.gsi.go.jp/development/demtile.html)（DEM10B，`https://cyberjapandata.gsi.go.jp/xyz/dem_png/12/{x}/{y}.png`），署名：**出典：国土地理院**。利用規約：[国土地理院コンテンツ利用規約](https://www.gsi.go.jp/kikakuchousei/kikakuchousei40182.html)。

- 2026-11-11 下载，负责人批准范围内：经度 138.8–139.4、纬度 35.0–35.5，z12 共请求 64 块，其中 52 块 PNG 合计 4,966,368 字节，另 12 块为全海（服务器返回 404，没有文件）。
- 加工：只用标高瓦片的无数据值（海）判定海陆，换算到 1:4 游戏坐标，求出每 16 格到海岸线的带符号距离（`tools/plan_outer_boundary.py`）。实测矩形内仍用 `hakone_surface.bin.gz` 自己的海岸，两者 99.84% 一致。下载范围以外的海岸是按公开地名坐标手标的估算线，不是政府数据。
- 原始瓦片只放在本地 `F:/eva/.claude/map-edges-work/f12/gsi-z12/`，不进仓库。这不是国土地理院发布的原始成果。

## R64 箱根外缘地形与林带

R64 试玩地图的外缘山脊、谷地衔接同样使用上文登记的国土地理院 DEM10B 缓存。项目沿用箱根的 1:4 坐标，在 8 格间距采样高程，以存档中的道路、设施和水体为约束加工过渡地形。外缘增植的林带依据存档已有树冠密度推算。出典：国土地理院。[地理院標高タイル](https://maps.gsi.go.jp/development/demtile.html)

## R60 箱根森林分布

地图上森林的位置和类型取自环境省生物多样性センター「現存植生図2024」（[G空間情報センター](https://www.geospatial.jp/ckan/dataset/biodic_veg2024)，公共データ利用規約 第1.0版／PDL 1.0，[规约原文](https://www.digital.go.jp/resources/open_data/public_data_license_v1.0)）的关东、中部区块，2026-11-08 下载。

加工说明：「現存植生図2024」（環境省生物多様性センター）を Project SEELE が加工して作成。由 `tools/plan_forest.py` 把植被图例归为杉桧人工林、松、阔叶、竹、灌木和开阔地，按 1:4 换算到游戏坐标，再在地图上种树。这不是政府发布的原始成果。原始文件 `veg2024bk3.gpkg`、`veg2024bk5.gpkg` 只放在本地 `external-assets/incoming/veg2024_20261108/`，不进仓库，也不随模组分发；树木全部用 Minecraft 原版方块。

## R57 狂奔（左 Alt）

R60：`assets/projectseele/motion/eva_dash_r59.json` 来自 Bandai Namco Research Motiondataset-1 的 `dash_masculinity_001`（Bandai Namco Research Inc.，CC BY-NC 4.0：需署名、不得商用；仓库不含原始文件），由 `tools/finale/run_retarget.py` 重定向到初号机的单圈循环。肢体方向取自动捕，长度和关节用 EVA 自己的；手臂外张减半，脚相对小腿最多转 75°，躯干多前倾 8°，摆臂幅度 ×1.4，摆腿幅度 ×1.3；步幅不压缩，脚落地滑步。负责人 2026-11-07 选定，替换此前的 Mixamo `Fast Run`。署名与修改说明见 [第三方动作声明](THIRD_PARTY_MOTION_NOTICES.md)。

候选私有资源（未经用户验收，不入库）：`eva_body_r44.json` 中三台机体的 `dash_run` 循环改用 Mesh2Motion `human-base-animations.glb` 的 `Sprint`（CC0）。修改：沿用刺拳/直拳同一 Mesh2Motion 管线重定向到 EVA 比例，整段循环统一落地以保留腾空期，再用 `warp_locomotion_r44` 把实测步幅（约 214 格/周期）压到实际移动距离 100 格/周期，运行步幅与动画步幅一致，支撑脚不打滑。生成脚本为本机 `motion-work/toolroot/sprint_dash_r57.py`。

空格攀爬：`eva_gameplay_r44_{0,1,2}.json` 新增 `r32_climb_up`，来源 Mesh2Motion `human-base-animations.glb` 的 `ClimbUp_1m_RM`（CC0），截去源片段末尾的循环复位帧，把源动作的上升与前移从姿态中移出、存为归一化路径 `r57_climb_path`，由服务端按实际坎高和机体宽度移动机体；生成脚本为本机 `motion-work/toolroot/climb_clip_r57.py`。

空手站立右键已直接改用原 B 键侧踹逻辑（代码改动，不涉及动作资源）；此前为右键准备的双臂砸地、ACCAD 上勾拳、Mesh2Motion 前蹬候选均已废弃。

跳跃与空中攻击：`eva_gameplay_r44_{0,1,2}.json` 中替换四段动作，全部来自 Mesh2Motion（CC0），沿用同一重定向管线，生成脚本为本机 `motion-work/toolroot/air_attacks_r57.py`：
- `r32_jump_start`：`human-base-animations.glb` 的 `NinjaJump_Start` 第 0–5 帧（深蹲→蹬伸离地），运行时先从当前姿势沉入深蹲再蹬起，准备 7 tick；
- `r32_jump_flight`：`NinjaJump_Start` 第 5–30 帧（离地→最高点收腿，收腿幅度取源动作的 60%），再从收腿姿势平滑展开到 `Jump_Land` 第 0 帧的伸腿探地姿势；起跳、腾空、落地三段首尾帧相同，连成一个动作（生成脚本本机 `motion-work/toolroot/jump_set_r57b.py`，空中蹬踢的收腿支撑腿同步改为新最高点姿势）；
- R57b 起：起跳、腾空、落地和空中下砸/飞踢的姿势改由代码中手工设定的关键姿势驱动（`EvaJumpChoreographyR57`，项目原创），按下蹲进度、上升时间、离地高度和触地时间连续插值；上述 Mesh2Motion 片段只保留作攻击判定元数据。空格攀爬同样改为手工关键姿势加手脚 IK（`EvaClimbChoreographyR57`，项目原创），`ClimbUp_1m_RM` 只提供服务端移动路径。
- `r32_jump_land`：`human-base-animations.glb` 的 `Jump_Land` 第 0–60 帧（触地→屈膝缓冲→站起），从触地帧开始播放；
- `r32_air_strike`：`human-addon-animations.glb` 的 `Attack_Ground_Pound` 第 0–63 帧（举拳→下砸），去掉根骨骼位移，空中下砸时收腿；
- `r32_air_kick`：`human-mocap-animations.glb` 的 `Kick_Breach` 第 18–81 帧（提膝→蹬出→收回），去掉根骨骼位移，支撑腿换成腾空姿势的屈腿，形成空中蹬踢（参照 TV 第 9 话双机同步飞踢的意象，未使用任何官方素材）。
原先的 Tuffles `AerialSlapDownwards` / `LegsDivekickFightingGameInspired` 空中动作不再使用。

走/跑：曾用步幅变形把原走、跑循环的步子压短以消除滑步（`walk_run_warp_r57.py`），用户验收认为动作变形（小碎步、膝内扣），已撤回，`eva_body_r44.json` 恢复原走、跑循环。

## R60 道路方块（TrafficCraft）

2026-11-08 起，地图道路改用第三方 mod [TrafficCraft](https://modrinth.com/mod/trafficcraft)（作者 MrJulsen，GPL-3.0-or-later，源码 <https://github.com/MisterJulsen/TrafficCraft>）的沥青、标线、路缘和人行道方块。用的是 Forge 1.20.1 正式版 1.1.3（`trafficcraft-forge-1.20.1-1.1.3.jar`，SHA-1 `b5793501c821591019d537f9eb3809227cd7738f`，内嵌 DragonLib 和 Architectury）。jar 不进仓库，本机存放在 `external-assets/incoming/trafficcraft_20261108/`；整合包和服务端包原样附带，并在 `licenses/` 放 GPL-3.0 全文和源码链接。我们的代码不链接它，地图只是放置它的方块。换法见 [道路换用计划](ROAD_TRAFFICCRAFT_PLAN.zh.md)。

## GeoFront 改造的布局来源（polcuenca，CC BY）

GeoFront 倒挂城市的楼群布局，以及后续的湖面和螺旋路线，取自 [Evangelion Geofront](https://sketchfab.com/3d-models/evangelion-geofront-1fb54331408147c3b9fb502b6c883cb0)（作者 polcuenca，Sketchfab，2014-10-18，Creative Commons Attribution）。我们用它的网格位置转成原版方块，没有使用它的贴图。发布时在说明里署名作者并附上述链接。模型文件留在本机 `external-assets/incoming/geofront_polcuenca_20261108/`，不进仓库。做法见 [GeoFront 改造计划](GEOFRONT_REMODEL_PLAN.zh.md)。

## R64 光影包 V2：远景深度测试（2026-11-16）

发布的光影包 `SEELE_Local_Cavern_R53_Review_20261026.zip` 是 Complementary Unbound 的 SEELE 派生包，照 R38 的先例：保留作者的原文件和 `License.txt`，改动都在打包时由 `tools/package_r60.py` 在同名包上可复现地生成，光影 zip 不进仓库。包名不变，所以 `config/oculus.properties` 和同名 `.zip.txt` 的光影设置不用跟着改。

- R63 起（`package_r60.py` 的 `SHADER_PATCHES`）：`shaders/lib/uniforms.glsl`（GeoFront 不算干旱生物群系）、`shaders/lib/seele/cavern.glsl`、`shaders/program/dh_terrain.glsl`、`shaders/program/dh_water.glsl`（附近区块还没建好网格时，远景不提前淡出）。
- R64 起（V2，perf 的修正，主会话批准）：`shaders/program/gbuffers_entities.glsl`、`shaders/program/gbuffers_spidereyes.glsl` 在片元程序开头加一段远景深度测试（`tools/shader_dh_entity_depth_v2.py`，可单独运行，打印前后 SHA-256），实体比同一像素上的远景地形远 1 格以上就丢掉，远处建筑里的机体、发射井里的门不再隔着远景透出来。没有改别的文件，没有加入外来素材。
- R64 起（竖井地面舱门，perf）：`shaders/block.properties` 里草方块那一条（`block.10132=grass_block:snowy=false`）末尾加上 `projectseele:nerv_ground_hatch`（`tools/shader_ground_hatch_material.py`，可单独运行）。舱门关着时那一层是这种盖板方块，顶面画的是草；光影包不认识的方块按默认材质渲染，贴地看会比周围草地暗一块。只改这一行。
- 对 R63r 包的结果：源 sha256 `2d8fe9400ede85903ffe5eaba53caae7911f500b8ff2ff8976a9948c49e811a3`，输出 `c084ade40c989f261ce9e07cda791b290e98fc83d69b36e90d95bc4530188072`；两个着色器文件和 perf 实测用的包逐字节相同。
- R66 起（GeoFront 洞内日照，2026-12-02）：`shaders/lib/lighting/mainLighting.glsl` 在天光阴影回退那段后面加一段（`tools/shader_cavern_sun_r66.py`，可单独运行）。洞内是固定正午，阴影图只覆盖约 147 格（光影设置 shadowDistance 160），里面的地面和湖面照着太阳；阴影图以外原包按天光的 8 次方回退，洞里没有天光，所以 147 格外全暗，玩家身边一圈亮、外面一圈暗。改后，镜头在洞内且洞内远景在用（模组自己的 uniform `seeleCavernOwnsDepth`）时，洞底以上、金字塔和转运大厅这两个室内区域以外的表面在阴影图以外也照太阳；阴影图以内不变。只改这一个文件。对 2026-11-26 装在主客户端的包：源 sha256 `1fab648ff847717fda9ee9672d1bd98a533c918eac9106b552cf01f242d513b5`，输出 `c76cc3d5b2fdf9c64616c9429f64039c515f47eed05b6e47e557cffb89b58ce6`。模组读当前光影包里有没有这段，有就把洞内远景的湖面换成日照下的颜色，没有就照旧。
- R66 起（GeoFront 洞内水面，2026-12-07）：`shaders/lib/lighting/mainLighting.glsl` 在室内补光那段后面再加一段（`tools/shader_cavern_water_r66.py`，可单独运行）。洞内的水原来同时有三种光：阴影图以外照着太阳，灰白；从高处看，阴影图里的水落在洞顶的影子里，深蓝；金字塔室内区域的方框盖到旁边水池的那一块用室内光，也是深蓝，带一条直边。改后，镜头在洞内且洞内远景在用时，水面近处远处用同一种光（洞内的环境光加约三成太阳光）；水纹、水深的透明感和倒影不变，LCL、地表的水和水以外的表面不变。只改这一个文件。源 sha256 `ab95983a9d049180356d84153dd5ef53be9cc35ad0602e2bffc525b08bb64d77`，输出 `04083e8a959c98c5d78c4e09afaa850e4b859534a183e733f80741f6e1e5f75f`。模组读当前光影包里有没有这段，远处湖面按对应的光着色。
- R66 起（地表远近衔接，2026-12-07）：`tools/shader_near_far_r66.py`（可单独运行）改五个文件。`mainLighting.glsl`：阴影图约 147 格以外原来没有影子，树林、街道、山坡在那里突然变亮；改后地表的远处查模组算好的影子图（`FarShadowR66.java`，每像素 4 格，镜头周围 4096 格），真区块和 DH 远景一样，树叶侧面的亮度也接上；旧模组没有这张图，就和以前一样没有远处的影子。`gbuffers_terrain.glsl`、`gbuffers_water.glsl`：真区块在视距最后一段渐隐进 DH，DH 还没画出来的地方不隐。`dh_terrain.glsl`：远处的灯和亮窗不再比近处白、亮。`shaders.properties`：登记影子图。洞内不变。影子图按地面高度 `assets/projectseele/city/far_heights_r66.bin.gz`（每值 4 格，范围 x −4096～6144、z −3072～4608）算，由 `tools/bake_far_heights_r66.py` 从我们自己的世界读出来（Xaero 地图、存档高度图、DH 远景、地形生成数据），没有外来素材；大面积改建筑或山以后要重烘。源 sha256 `04083e8a959c98c5d78c4e09afaa850e4b859534a183e733f80741f6e1e5f75f`，输出 `4584cdc077e2662c5ef13ca7123000213f16069bfd2a790e799c3869b5630b46`（压缩随 Python 版本变，内容不变）。

## R65 原创合成：EVA 脚步、关节负载、AT 力场、警报（2026-11-22）

下列文件全部由 `tools/build_audio_r65.py` 用带种子的数学合成生成：加性和模态音（被敲击的金属、板壳）、按频谱塑形的噪声、颗粒碎响，以及合成的空间混响。不读取任何录音、采样、影视或游戏音频，与 EVA 官方音频无关，也不派生自它们替换掉的 R36/R47 CC0 录音。重新运行脚本得到逐字节相同的波形（ogg 编码器可能有极小差异）。

- `eva_foot_concrete_r65_0..5`、`eva_foot_soil_r65_0..5`：EVA 落脚。低频冲击、脚和地面的低共振、混凝土碎裂或泥土砂石的颗粒声、装甲脚底的短促金属声、腿部作动器的微弱回落声和泄压声，最后加城市回响。替换 `eva_foot_*_r47_*`（混凝土那 6 个文件其实是 3 段，每段用了两次；尾音在 1.07 秒被硬切掉）。
- `eva_joint_load_r65_0..3`：关节受力。作动器的低沉负载声、金属摩擦的吱嘎声和泄压声。替换 `eva_joint_load_r47_*`（三段 98% 相同）。
- `eva_at_tear_r65_0..1`：AT 力场破裂（同批的受击 `eva_at_pressure_r65_0..3` 已在 R66 删除，由 `at_deploy` / `at_heavy_hit` 取代）。破裂是共鸣被向下扯断、碎成碎片，下面压着低沉的塌陷声。替换原来借用的沙袋击打声 `eva_contact_body_r36_*` 和 `eva_at_tear`。
- `facility_alarm_loop_r65`（循环警报）、`facility_siren_r65`（单次）：双转子防空警报经号角扬声器，加全城多处喇叭的迟到回声。循环版 8 秒两次升降，相位连续、回声按循环卷积，接缝无跳变；单次版是同一音色的一次升降，带自然收尾。替换 `facility_siren`（2.6 秒的号声衰减到 −55 dB 后循环，每 2.6 秒跳回满音量）。

被替换的 23 个旧文件（`eva_contact_body_r36_0..5`、`eva_foot_concrete_r47_0..5`、`eva_foot_soil_r47_0..5`、`eva_joint_load_r47_0..2`、`eva_at_tear`、`facility_siren`）已从仓库删除，需要回退时从 git 历史取回并改回 `sounds.json`。改前改后的对照、频谱图和测量见交审说明。

## R65 负责人试玩后的修正：EVA 脚步、分区域防空警报（2026-11-22）

下列文件全部由 `tools/build_audio_r65b.py` 用带种子的数学合成生成（沿用 `build_audio_r65.py` 的合成部件），不读取任何录音、采样、影视或游戏音频。

- `eva_foot_concrete_r65m_0..5`、`eva_foot_soil_r65m_0..5`：EVA 落脚，沉重的机械巨足。脚跟和前掌相隔 55–85 毫秒两次着地；每次都有几毫秒的宽频冲击、随受力下沉的低频冲击、低于 300 Hz 的噪声重量；腿和脚部框架短促的低频金属共鸣（80–450 Hz）、踝部锁扣的短敲击、地面的低频隆隆声。混凝土另加一声干脆的开裂和少量宽频碎屑声，泥土另加一声闷的压实声。替换 `eva_foot_*_r65_*`：负责人试玩时听着像水声。原因是那一版的中频层是 280–2600 Hz 的带通噪声爆发，上面叠了喷溅频段和几百个细小的有音高颗粒，这正是合成溅水声的做法。新版本中频不做带通噪声，也没有颗粒。
- `facility_alarm_dry_r65b`（循环警报，干声）：设施号角扬声器的同一警报，几乎不带空间。所在空间（机库、地下空洞、竖井、房间）的混响由 `VenueReverbR61` 在运行时加上。
- `facility_alarm_city_r65b`（循环警报，城市版）：同一循环、相位对齐，是在第三新东京市露天处听到的样子：最近的喇叭也已经很远（高频变暗），全城其他喇叭在 0.4–5.3 秒后陆续传来、越远越暗，下面是很长的暗色余响。`AlarmSoundInstance` 按听者头顶能否看到天空在两条之间交叉淡化，约一秒。
- 替换 `facility_alarm_loop_r65`（全城回声烤在文件里，在机库里也是城市回声）。

被替换的 13 个 R65 文件（`eva_foot_concrete_r65_0..5`、`eva_foot_soil_r65_0..5`、`facility_alarm_loop_r65`）没有发布过，已从仓库删除。

R65 第二轮试玩（第 13 项，机库里使徒死后警报还在响）：`facility_siren` 改回 R21 的 `facility_siren.ogg`，也就是负责人在 R21 定下的短促 660 Hz 双鸣（本项目合成，见上文 R21 一节）。这个声音也用作机库里笼架、轨道和发射转运时的设备警示，每 4 秒响一次。R65 换成防空警报式的升降警笛 `facility_siren_r65` 以后，使徒死后机体回库的整段转运听起来就像警报没停。`facility_siren_r65` 已删除；现在只有全局使徒警报（`facility_alarm_dry_r65b` / `facility_alarm_city_r65b`）是警笛，它在使徒死亡确认后由服务端停止。

## EVA 墓场残骸

[Evo No Armor as a marble sculpture](https://sketchfab.com/3d-models/evo-no-armor-as-a-marble-sculpture-3139cbd2727b4297b12f8648ec397a86) 由 [SmileyMan10000](https://sketchfab.com/SmileyMan10000) 创作，使用 [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) 许可。墓场使用原 COLLADA 的头、眼球、截断躯干和四肢三角网格，采样作者的反照率与环境遮蔽贴图，调整姿态和浸没深度，并补作肋骨和椎骨。头颈、肩、腰和四肢切口按实际截面补面，肌理、骨皮质和骨髓截面由本项目制作。

芦之湖的三台集光楼使用 K-Kazama（KazamaHikana）的完整 FBX。游戏内分别布置转台、镜面与盘座，保留原作几何，重设朝向与材质色。模型按 CC BY 4.0 使用。[Solar Harvester from Evangelion](https://sketchfab.com/3d-models/solar-harvester-from-evangelion-c52a028006494b278164e5480d66427c) · [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)

二号终端的弧形集光墙和双侧翼取自 polcuenca 的 *Evangelion Geofront*。地图从场景的 Edificis 中分离墙体和基座网格，保留原模型的弯曲轮廓与双翼，以白色石英和混凝土重做外饰。四层环绕玻璃观景廊、带屏幕的指挥席和地面电梯为地图新增。[模型与作者](https://sketchfab.com/3d-models/evangelion-geofront-1fb54331408147c3b9fb502b6c883cb0) · [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)

芦之湖观光船由 Project SEELE 为本地图建模、制图并配置 MTR 的登船口和甲板。船身的金色涂装、木饰客舱与露天观景甲板参考小田急箱根的「クイーン芦ノ湖」。船长按本图 20 格船坞缩放至 19 格。
[小田急箱根官方船舶介绍](https://www.hakonenavi.jp/hakone-kankosen/queen/)

芦之湖三台 K-Kazama 集光楼沿用上列 FBX。此次在湖中转向 180 度，尺寸扩大为上一版的 8/3，并依原三角面生成半格精度的原生碰撞与含水基座。镜面、外壳与支撑采用重新配制的白色和浅灰色。

## R65 列车广播日语语音（Open JTalk，HTS Voice "Mei"，CC BY 3.0）

`src/main/resources/assets/projectseele_rail/sounds/` 下 328 个 OGG（8.7 MB，单声道 Ogg Vorbis）是 R65 列车广播的日语语音：站名、终点、换乘和直通运行的句子片段，由提交 4f867238 加入，游戏里按 `phrases.tsv`、`stations.tsv` 拼接播放。

- 来源：用 Open JTalk 离线合成，声库是 HTS Voice "Mei"（MMDAgent Project Team，名古屋工业大学，2009–2013），语速 1.03，合成后做了响度归一。没有采样录音、官方音轨或角色配音。
- 许可：声库按 CC BY 3.0 发布，署名写在同目录的 `VOICE_CREDITS.txt`（随 jar 发布）。[MMDAgent](https://www.mmdagent.jp/) · [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/)
- 这不是 CC0，也不是本项目的数学合成；按 CC BY 的要求，发行说明里要保留上面的署名。
- R65 的合成脚本没有进仓库；R66 起由 `tools/build_rail_voice_r66.py` 重新生成全部 328 段，见下节。

## R66 列车广播（Microsoft Edge 在线 TTS：Nanami／Xiaoxiao／Jenny）

R66 起列车播报的日语、中文、英文三段都是预先合成的语音片段，由 `tools/build_rail_voice_r66.py` 生成，游戏运行时不联网。

- **声音**：都来自 Microsoft Edge 在线朗读服务的神经语音，经开源客户端 [edge-tts](https://github.com/rany2/edge-tts) 7.3.1 合成后存为本地 OGG。共享运行时里的 7.2.8 被服务拒绝，负责人同意后另下载了 7.3.1。
  - 日语：`ja-JP-NanamiNeural`，与设施广播同一个声音。
  - 中文：`zh-CN-XiaoxiaoNeural`。
  - 英文：`en-US-JennyNeural`。
  - 三个都是女声，语速和音高用默认值，响度统一 −18 LUFS。
  - 声线资料见 [Microsoft Speech 语言支持](https://learn.microsoft.com/azure/ai-services/speech-service/language-support?tabs=tts)。没有采样录音、官方音轨、角色配音或模仿配音演员。
- **日语片段**：`sounds/next`、`sounds/phrases`，共 332 段。片段 ID、`sounds.json` 事件名和 `phrases.tsv`/`stations.tsv` 第一列都沿用 R65，原来的 Open JTalk "Mei" 版已全部替换。
- **中文、英文片段**：新增，在 `sounds/zh`、`sounds/en`，对照表是 `phrases_zh.tsv`、`phrases_en.tsv`。站名和线路名的中英文取自 MTR 数据。客户端把每句播报按日、中、英顺序拼接播放；某种语言拼不出来时（比如以后新增了站名），那一句仍由系统朗读器念。
- **念法**：
  - 线路按对外名称念（「東海道線」「东海道线」「Tokaido Line」），不念「東海道線 早川—小田原 西線」这种内部区段名。三张表都有第三列写这个名称，同一站换乘同一条线路的几个区段时只念一次。
  - 修正了读音：日语的箱根山谷、元箱根港、箱根町港、小涌谷、井細田；英文的 Kowakudani，MTR 数据里拼成了 Kowakidani。
  - 终点站报完后，三种语言各加一句提醒带好随身物品。
  - 飞机、船、缆车、轻轨的"直通/开往"句子也有三语片段，句首用「この便は」「本航班」「This flight」等。
- 每段的原文、念法、声音、时长和 SHA-256 写在本机 `artifacts/rebuild_r66/rail_voice/voice.json`。`--engine mei` 仍可离线生成日语 Mei 版。
- R65 的 Mei 署名文件 `VOICE_CREDITS.txt` 已改为现在的来源说明。

## R66 设施广播（Microsoft Edge 在线 TTS，Nanami）

机库和发射设施的 18 段日语广播（`sounds/pa_*.ogg`，事件名不变）按 TV 版第 1 集的起动流程重写了原文：脐带桥收回、插入栓插入、栓体固定后注入 LCL、机库排出和注入冷却水、拘束具解除、移往射出口、发射，以及使徒接近时的"第一種戦闘配置"。原文是本项目自写的，没有照搬字幕或台词；中文、英文字幕跟着日语原文改。

- 声音：Microsoft Edge 在线朗读服务的日语神经语音 `ja-JP-NanamiNeural`（语速 −4%、音高 −2 Hz，与 R45 相同），通过开源客户端 [edge-tts](https://github.com/rany2/edge-tts) 7.3.1 合成后存为本地 OGG，游戏运行时不联网。共享运行时里的 edge-tts 7.2.8 在 2026-11-29 被微软服务拒绝（403），负责人同意后另下载 7.3.1 到生成会话的临时目录使用。声线资料见 [Microsoft Speech 语言支持](https://learn.microsoft.com/azure/ai-services/speech-service/language-support?tabs=tts)。没有采样录音、官方音轨、角色配音或模仿配音演员。
- 响度统一 −19 LUFS（BS.1770）、峰值 −3 dBFS。
- 机库里播放的带混响版本 `sounds/hangar_pa_*_r46.ogg` 用 R47 的同一个机库房间响应（`tools/build_audio_r47.py` 的早期反射加种子 4705 的扩散尾）重新烘焙。
- 服务端排队用的时长写回 `audio/facility_voice_r45.json` 和 `audio/hangar_pa_reverb_r46.json`。有几段比 R45 长约 1 秒（pa_lock、pa_transfer、pa_ready），发射机械不等广播，广播重叠时后一段会像以前一样被跳过。
- 生成器 `tools/build_facility_voice_r66.py --voice nanami`（环境变量 `EDGE_TTS_PATH` 指向 7.3.1），只依赖 numpy 和 soundfile，不需要 ffmpeg；联网不可用时 `--voice mei` 可用离线 Open JTalk "Mei"（CC BY 3.0）生成同样 18 段。原文、声音、时长、响度和 SHA-256 写在 `audio/facility_voice_r45.json`。
- 2026-12-04 盘点（负责人："所有语音一律日语，只改中文字幕"）：随 mod 发布的人声只有这 18 段设施广播及其 18 段机库混响版、R30 的 3 段任务短句（当日改为日语，见上文 R30 节）和列车广播。前两类全部是日语 Nanami；列车广播按负责人意见作为交通播报保持日、中、英三段不变。角色对白、作战通信只显示文字，没有配音。

## R66 发射与 AT 力场音效（Codex 原创合成，负责人 2026-11-30 选定）

八条音效由 Codex 用数学合成制作（发射试听页、"薰的 AT 力场受击 · 完整回弹"第五版），负责人试听后于 2026-11-30 选定，交接包 `R66_Launch_AT_Audio_Claude_20261130`（`manifest.json` 记录角色、原文件名、SHA-256 和响度）。不含任何录音、采样或官方音频；发射音按负责人要求不含钟、竖琴、马林巴类有音高的鸣响。文件原样入库，没有重新编码或剪辑（SHA-256 与交接清单一致，`LaunchAtAudioAssetsR66Test` 逐个核对）。全部为 48 kHz 单声道 Ogg Vorbis。电平只通过 `sounds.json` 的事件音量和衰减距离调整，次低频保持干声，没有加进 `VenueReverbR61` 的空间混响。

| 事件 | 文件（`sounds/`） | 选定版本 | 时长 | 响度 | 音量 / 衰减距离 | SHA-256 |
|---|---|---|---|---|---|---|
| `launch_catapult` 竖井弹射 | `launch/launch_catapult_b.ogg` | B 井底蓄压 | 3.75 s | −17.05 LUFS，峰值 −6.32 dBTP | 1.0 / 192 | `9334a0b8b345aed6f27b772a96cafa858be71a3b226f8686828e482d19b5326e` |
| `launch_hatch_slide` 路面双扇闸门 | `launch/launch_hatch_slide_c.ogg` | C 短轨粗滑 | 2.85 s | −19.15 LUFS，−7.14 dBTP | 0.85 / 128 | `662ae465d823efd365b996b5ecbea7dd28a1079c6521635bfa590cdbd3e85c3d` |
| `launch_rail_extend` 双导轨伸出 | `launch/launch_rail_extend_c.ogg` | C 伸轨卡位 | 1.35 s | −18.54 LUFS，−4.24 dBTP | 0.8 / 112 | `d3eef3226d24157a2cb0287cdd3f81bb0c23dd6c317ff1ed571c7f30fdd88ee6` |
| `launch_rush` 出井掠过 | `launch/launch_rush_b.ogg` | B 擦身而过 | 1.90 s | −18.65 LUFS，−8.35 dBTP | 0.85 / 128 | `40f811c3f6364f502e45cb123e3ca38fd2f717850dcfb7ddf3b97ae81ef60d8b` |
| `launch_stop` 肩架急停 | `launch/launch_stop_b.ogg` | B 缓冲缸到底 | 2.50 s | −17.88 LUFS，−6.19 dBTP | 1.0 / 192 | `89f020ddc44924cb2235213f11471d7570899df35b4667ab7846beaa60453dd1` |
| `launch_restraint_release` 肩部解锁 | `launch/launch_restraint_release_b.ogg` | B 主副锁扣 | 1.50 s | −18.68 LUFS，−7.02 dBTP | 0.75 / 64 | `dc42cdac6799e40b8b3b90ce05cd570efdea493ac2d729129b509c51b24dc4c7` |
| `at_deploy` AT 力场展开 | `at/eva_at_pressure_v5_c.ogg` | C 余振稍长 | 0.93 s | 最大瞬时 −16.51 LUFS，−5.64 dBTP | 0.85 / 192 | `2185fc603d5b971d8609277e7e291f3b3cc551ee43538746336106dc251f0217` |
| `at_heavy_hit` AT 力场重大受击 | `at/eva_at_pressure_v5_b.ogg` | B 紧凑 | 0.70 s | 最大瞬时 −16.51 LUFS，−5.64 dBTP | 0.85 / 192 | `c0dc044137b4f37821b61385f392232ecd5477ae24f248a73a28b38c665848c4` |

- 发射音由 `world/LaunchAudioR66` 在机构实际动作的时刻各播一次；AT 两条只由 `world/AtFieldAudioR66` 播放，触发规则在 `combat/AtFieldCueRulesR66`。
- 旧的 `eva_at_pressure` 事件和文件（`eva_at_pressure.ogg`、`eva_at_pressure_r65_0..3`）已于 R66 删除。

## R66 朗基努斯之枪的持枪动作（Adobe Mixamo 动捕；重定向结果只在私有资源包）

机体双手持朗基努斯之枪的站姿、行进、突刺和横扫改用真人动捕做底，替换 8 月手工摆的静态姿势。握法是长杆兵器的握法：右手近枪尾（离枪尾 5.5 格），左手在前约 17 格。

- 来源：[Adobe Mixamo](https://www.mixamo.com/) 动作库，下表 5 段。按 Adobe 的 [Mixamo 常见问题](https://helpx.adobe.com/creative-cloud/faq/mixamo-faq.html)，动作可免费用于个人和商业项目，不得把原始动作文件单独再分发。本项目按更保守的做法处理：**原始 FBX 和重定向后的片段都不进仓库**，只放在私有资源包里。
- 取得方式：制作时读的是负责人本机已有的整套 Mixamo 库（只读）；发布前由负责人用自己的 Adobe 账号从 mixamo.com 把下表 5 段重新下载一遍核对（Without Skin，FBX Binary，30 fps）。
- 用法：`tools/motion3/mixamo_fbx_bake.py`（纯 Python 读二进制 FBX，逐帧算出关节世界位置，不需要 Blender）→ `tools/finale/lance_mocap.py`（把演员的躯干倾斜、扭转和四肢方向按 EVA 自己的骨长转到 EVA 骨架上；每帧另存枪所在的直线和演员两只手手背的朝向；演员的手肘位置会让 EVA 的上臂穿进胸口的帧，把手肘绕肩到腕的连线转开）→ 私有文件 `assets/projectseele/motion/eva_lance_hold_r66.json`。游戏里 `EvaBodyPose` 找到这个文件才启用（`EvaLanceHoldR66`），没有它时持枪和 R65 一样。
- 库里没有持长矛行走的片段，行进、奔跑、后退用的是双手持大剑的步态，只取腿、骨盆和躯干，枪和双臂按站姿随胸口带着走。

| 游戏里的片段 | Mixamo 动作名 | 库里的文件 | Mixamo 动作 ID |
|---|---|---|---|
| `lance_stance_r66` 站姿（取第 0 帧）、`lance_thrust_r66` 突刺 | Bayonet Stab（Advancing And Stabbing With Rifle Bayonet Or Spear） | `Bayonet_Stab.fbx` | `c9c6c767-b96c-11e4-a802-0aaa78deedf9` |
| `lance_sweep_r66` 横扫 | Slash Advance（Slashing Forward With A Bayonet） | `Slash_Advance.fbx` | `c9c6c823-b96c-11e4-a802-0aaa78deedf9` |
| `lance_walk_r66` 行进 | Great Sword Walk | `Great_Sword_Walk.fbx` | `c9cc7257-b96c-11e4-a802-0aaa78deedf9` |
| `lance_run_r66` 奔跑 | Great Sword Run | `Great_Sword_Run_2.fbx` | `c9cce2a9-b96c-11e4-a802-0aaa78deedf9` |
| `lance_back_r66` 后退 | Great Sword Walk（Great Sword Backward Walk） | `Great_Sword_Walk_2.fbx` | `c9cc73a7-b96c-11e4-a802-0aaa78deedf9` |

## R66 萨基尔联合国军序章的飞机、炮台与 N² 地雷（原创程序模型）

- `mesh/prologue_un_r66.json`：倾转旋翼炮艇（含旋翼）、战斗机、六联装导弹炮台（底座和发射箱）、双联高射炮（底座和炮塔）、N² 地雷，全部由 `tools/build_prologue_un_r66.py` 用方盒、棱柱和放样截面拼出，造型是本项目自己的设计（联合国灰配蓝色标识），不取自原作的模型、设定图或画面。
- 序章里的火球、烟、蘑菇云、冲击波尘墙和凝结壳都是实时程序几何，烟雾贴图沿用原创的 `FinaleSmokeTextureR42` 密度贴图；音效见上表 `prologue_*`。

## R66 第一指挥室指挥台（原创程序模型、贴图与音效）

- 方块模型 `models/block/deck/*.json`（控制台、转角台、座椅、护栏、栏门、舱盖、后墙设备柜）和贴图 `textures/block/deck/*.png` 全部由 `tools/build_command_deck_r66.py` 生成：外形用方盒拼出，面板、按键、指示灯、小屏幕和标牌文字逐面绘制，标牌用的是脚本里自带的 5×7 点阵字。造型、面板排布和配色是本项目自己的设计，不取自原作的画面、设定图或别人的模型，不含任何官方标志。
- 音效 `deck_key_r66.ogg`（按键）、`deck_guard_r66.ogg`（取消键护盖）、`deck_lever_r66.ogg`（兵装拨杆）由 `tools/gen_deck_sounds_r66.py` 以固定随机种子生成：只有带限白噪声加快速衰减，没有任何有音高的成分（不含钟、竖琴、马林巴类鸣响），不读取任何录音或官方音频。48 kHz 单声道 Ogg Vorbis。
- 第三批的两名操作员三枝遥（通信、探测席）和久我慎（兵装管制席）是本项目自己的人物，名字、长相、发型和配饰都不取自原作任何角色。皮肤 `textures/entity/staff_saegusa.png`、`staff_kuga.png` 由 `tools/build_staff_skins_r66.py` 生成：头部逐像素绘制，身体是 `tools/build_staff_skins_r15.py` 的操作员制服。马尾、短发和单边耳麦是 `NervStaffAccessoryLayer` 里用方盒拼出的纯色模型。本机如果另有 `staff/skins.json` 给操作员换了皮肤，`NervStaffSkins` 在运行时把这两人的头部放到那套制服上，让他们和周围的操作员穿同一套；仓库里不含那套皮肤的任何像素。台词是本项目原创（`nerv_dialogue/profiles.json` 的 `saegusa`、`kuga`）。

## R66 律子播报 MAGI 决议（原创台词，合成语音）

- `magi_report_*.ogg` 共 10 条，由 `tools/build_magi_report_r66.py` 生成：台词是本项目原创，语音是 Microsoft Edge 在线 TTS 的 `ja-JP-NanamiNeural`（经 edge-tts 7.3.1，语速 +2%，音高 -14Hz，和设施广播区分开）。没有官方音轨、剧中台词或声优模仿。
- 播放时机在 `world/MagiServerR66`，排队和让开设施广播在 `world/MagiReportR66`；中英文字幕是 `radio.projectseele.magi.*`。

## R66 城市升降机组声（原创合成）

- `city_lift_loop_r66.ogg`（机组运转，12 秒无缝循环）、`city_lift_unlock_r66.ogg`（大楼解锁）、`city_lift_lock_r66.ogg`（大楼落位）由 `tools/gen_city_lift_audio_r66.py` 以固定随机种子生成：只有带限噪声加包络，没有任何有音高的成分（不含钟、竖琴、马林巴类鸣响），不读取任何录音或官方音频。48 kHz 单声道 Ogg Vorbis。
- 由 `client/CityLiftSoundR66` 按每栋楼的实际位移播放，上升和下降都有。
