# VMCT Localization Patches

部分 Minecraft 模组对国际化（i18n）的支持有限，界面、提示和仪表上仍有文字写死在代码或贴图里。VM汉化组维护这个模组，为这些文字补上语言支持，让它们能随游戏语言切换。

## 安装

从 [GitHub Releases](https://github.com/VM-Chinese-translate-group/VMCT-I18n/releases) 下载入口 JAR，放进 Forge 实例的 `mods` 文件夹。当前支持 Minecraft 1.20.1、Forge 47.4.10。进入游戏后，补丁随 Minecraft 的语言设置生效。

入口会根据已安装模组及版本选择补丁。首次下载或安装更新时，客户端会显示下载进度，补丁在当次启动生效。已有可用补丁时，当前实例每天只在首次启动检查更新，复用本地文件时静默启动。下载优先使用 VM汉化组的 ESA 镜像，失败时使用 GitHub。离线时仍可使用已经下载并校验通过的兼容补丁。

各补丁以入口专用 ZIP 独立发布和下载。在游戏的模组列表中选择 **VMCT Localization Patches**，详情会列出本次加载的补丁、对应的目标模组版本及补丁版本。

## 支持的模组

| 模组 | 版本 | 本地化范围 |
| --- | --- | --- |
| 沉浸载具（Immersive Vehicles） | 25.0.0 | 设置与载具面板、摄像机读数、瞄具和仪表 |
| The One Probe | 10.0.5 | 设置界面和探针提示 |
| Open Parties and Claims | 0.33.0 | 领地切换提示、部分界面和命令反馈 |

专用服务器安装同一个入口 JAR，只下载适用于服务端的补丁，下载进度写入启动日志。补丁清单标明每个补丁适用客户端、服务端或双端。由服务器生成的消息在服务端安装补丁后，可向客户端发送语言键。

## 参与维护

请在反馈中附上 Minecraft、Forge 和目标模组版本，以及重现步骤。各补丁的英文来源和译文在 [补丁仓库](https://github.com/VM-Chinese-translate-group/VMCT-I18n-Patches) 对应分支维护。兼容版本和制品信息在 [元数据仓库](https://github.com/VM-Chinese-translate-group/VMCT-I18n-Metadata) 维护。

作者 Maxing

维护 VM汉化组

## 早期启动窗口

DeceasedCraft 的 Super Early 1.1.0 可使用[离线启动页补丁](patches/super_early/README.md)。此补丁需要在启动前应用一次。
