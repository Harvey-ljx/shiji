<div align="center">

# 拾记 · ShiJi

**一款以本地账本为主的 Android 记账应用**

从支付通知、结果页和银行短信识别收支。拿不准的交易留在收件箱，由你核对。

[下载正式版](https://github.com/Harvey-ljx/shiji/releases/latest) · [快速上手](#快速上手) · [版本变化](CHANGELOG.md) · [验收记录](docs/verification.md) · [参与贡献](CONTRIBUTING.md)

Android 8.0+　·　Kotlin / Jetpack Compose　·　SQLite　·　[源码公开，限非商业使用](LICENSE)

</div>

| 首页与预算 | 账单明细 | 收支统计 | 账户与负债 |
| :---: | :---: | :---: | :---: |
| ![显示预算、今日收支和待确认入口的首页](docs/images/home.png) | ![区分还款、互转与待确认的明细](docs/images/records.png) | ![收入构成与每日趋势](docs/images/stats.png) | ![现金、储蓄卡和信用账户余额](docs/images/assets.png) |

以上截图来自 Android 模拟器，使用虚构账本。全新安装只有一个零余额的默认账户，没有演示流水、订阅或预设预算。

> **想直接用拾记？** 进入 [Releases](https://github.com/Harvey-ljx/shiji/releases)，选择带 `universal.apk` 的文件。`Source code` 是开发用源码。手动记账可以直接使用，无需账号、云端 AI 或 Shizuku。

## 快速上手

### 安装与升级

1. 支持 Android 8.0 及以上。通用包包含 `arm64-v8a`、`armeabi-v7a`、`x86`、`x86_64`，手机通常直接下载通用 APK 即可。
2. 旧版用户先到 **设置 → 备份为文件（JSON）**，把文件保存到自己能找到的安全位置。使用本项目原签名的版本可以直接覆盖安装。提示签名不一致时，先保留原应用和账本，不要为安装而卸载。
3. 打开 **资产 → 新增账户**，按需添加储蓄卡、微信零钱、支付宝余额或信用账户。点已有账户可调整名称、期初余额或额度。调整期初金额会重新计算余额，已有流水保持原样。
4. 在首页点「餐饮」等分类，输入金额并保存，即可记第一笔。底部「＋」还可录入收入、退款、红包、账户互转及信用卡还款。
5. 想控制每月支出，可在 **设置 → 月度预算** 输入金额。预算按自然月统计，随时可以关闭。

### 让拾记自动识别

在首页点「设置自动记账」中的「去设置」。只开启你想使用的渠道即可。

| 目标 | 开启或执行 | 生效范围 |
| --- | --- | --- |
| 读取支付通知 | 通知使用权 | 读取新到达的通知。允许拾记发送通知是另一项权限，用于显示提醒。 |
| 补记没有金额的通知 | 支付识屏（无障碍）和支付完成自动识屏 | 在支持的应用中检查支付结果页。支付后先在结果页停留几秒。 |
| 读出图片里的金额 | 本机截图识字 | Android 11 及以上可用。结果文字不足时在本机处理截图，可单独关闭。 |
| 识别银行消费短信 | 短信读取 | 接收新到的短信并筛选交易内容，不回扫历史收件箱。 |
| 只记指定的一段文字 | 在其他应用中分享纯文本给拾记 | 即使关闭自动记账总开关，也可主动分享或手动记账。 |

识屏只在解锁状态下处理代码中列出的应用。微信、支付宝、云闪付，以及部分银行、购物和出行应用使用不同的结果页规则。页面布局、应用版本和系统保护都可能影响结果。详见[结果页识别范围](docs/screen-scenes.md)。

### 一笔交易如何进入账本

例如，收银台显示原价 44.60 元、优惠 21.20 元、实付 23.40 元。拾记优先取有明确实付标签的 **23.40 元**，再判断方向、商户、分类与重复记录。

| 处理结果 | 典型情况 | 你可以做什么 |
| --- | --- | --- |
| 已入账 | 金额、方向、商户与分类足够明确 | 在明细里核对、修正账户或查看记录留痕 |
| 待确认 | 金额明确但缺少商户或分类，或还款缺少账户 | 打开首页的「去确认」，点卡片修改后入账，也可直接确认或忽略 |
| 跳过 | 支付失败、仍待付款、验证码、重复提醒、历史详情，或结果区出现相互矛盾的金额 | 在「设置 → 识别诊断」检查原因，必要时手动补记 |

同额的收款和付款可以并存。短时间内同一笔交易的页面、通知和短信会互相核对。连续向同一商户支付相同金额时仍可能漏记，请按实际账单核对。

## 查账和核对

- **明细**可以按月与类型筛选，支持搜索商户、备注和原始账单文字。待确认记录能在「全部」里看到，确认前不计入收支、预算或余额。
- **统计**可切换收入和支出，查看分类占比、每日趋势、渠道分布及上月对比。收红包、退款计入收入，发红包计入支出。给其他人的付款按支出处理。
- **账户互转和还款**需要不同的转出、转入账户。还款的目标为信用账户。两种操作只变更相关余额，不增加当月收支。信用账户出现溢缴时会计入资产。
- **订阅与自动扣款**跟踪识别到的续费记录。预计日期由账单时间和周期推算，未指明周期时按月估算。点订阅可以暂停或恢复本地跟踪。取消真实扣款仍需在原服务办理。
- **记录留痕**保留录入来源、识别依据和后续操作。点账单后进入「记录留痕」，可核对确认、修改、AI 补全等操作。已忽略或删除的流水在「设置 → 记录留痕」中查看。旧版数据从升级时已有的内容开始留痕，无法还原此前的修改。

## 数据、权限和隐私

账本保存在应用私有目录的 SQLite 数据库中。请按自己的需要授权，尤其留意通知、短信和无障碍权限可能接触敏感文字。

| 功能 | 数据如何处理 |
| --- | --- |
| 识屏和识字 | 拾记不保存截图，也不上传截图。支付识别文字可进入账本或诊断记录。中文识字模型随包提供。[ML Kit 隐私说明](https://developers.google.com/ml-kit/terms)列出了 SDK 自身的性能与使用指标以及可能的网络请求。 |
| 云端 AI 语义补全 | 默认关闭。启用并配置后，符合条件的交易文本会发送给你指定的兼容服务。可在「API 配置」中填写地址、模型与密钥并测试连接。脱敏只遮盖部分数字，商户和金额等信息仍可能发出。使用第三方服务可能产生费用。 |
| 识别诊断 | 最多保存最近 80 条捕获尝试。可单独清空诊断，不影响账本。向他人反馈问题前请遮盖姓名、号码、金额及账号等敏感内容。 |
| 备份与设备迁移 | Android 的系统备份规则包含数据库和常规偏好，具体取决于设备设置。应用内 JSON 备份不带 AI 密钥、诊断日志或系统授权。 |
| 后台运行 | 常驻通知、后台运行状态和电池优化设置用于减少漏记。Shizuku 是可选的授权辅助工具。系统仍可能中断服务。 |

### 备份、换机与导出

| 操作 | 保留的内容或影响 |
| --- | --- |
| 备份为文件（JSON） | 账户、流水、各条留痕、订阅与预算。文件为明文，也包含已删除或忽略的记录。请勿公开上传。 |
| 从备份恢复 → 合并导入 | 保留当前账本和预算，按已有事件标识等规则跳过重复内容。旧格式缺少标识，建议导入后核对笔数。 |
| 从备份恢复 → 覆盖恢复 | 使用备份替换当前账本。操作前另存一份当前数据。支持旧版格式 1 和当前格式 2。 |
| 导出 CSV | 用于表格分析，包含已入账、待确认、状态和转入账户等字段。汇总时先按状态筛选。恢复账本请使用 JSON。 |
| 清空全部记录 | 永久移除流水、待确认、留痕和诊断，保留账户与订阅。账户余额按期初金额重新计算。 |

## 常见问题

<details>
<summary>明明支付了，为什么明细中没有记录？</summary>

先查看首页「待确认」和「设置 → 识别诊断」。如果没有捕获尝试，检查自动记账总开关、通知使用权和支付识屏是否已连接。只有「支付凭证」而没有金额的通知可能无法入账。系统禁止截图时，可主动分享交易文字或手动补记。

</details>

<details>
<summary>重启后或锁屏一段时间后容易漏记，怎么办？</summary>

打开「设置 → 后台运行状态」，核对服务连接、常驻通知、自启动和电池优化。系统设置因机型而异。锁屏期间不会进行支付识屏。若最近任务列表中找不到拾记，可在应用设置里关闭「在最近任务中隐藏」。

</details>

<details>
<summary>还款为何提示添加信用账户？</summary>

在「资产」中先添加用于转出的资金账户及要还款的信用账户，再回到待确认卡片选择双方。自动识别到的账户只是推断，有多张银行卡时请核对实际支付账户。

</details>

<details>
<summary>账本会自动同步到另一部手机吗？</summary>

拾记没有自建云账本同步服务。换机前导出 JSON，传到新设备后从备份恢复，并重新检查权限。日常备份建议保留多个日期的副本。

</details>

## 从源码构建

使用 JDK 17、Android SDK 35 和仓库中的 Gradle Wrapper。项目使用 Gradle 8.11.1、Android Gradle Plugin 8.9.2、Kotlin 2.1.0。首次构建需要能够下载依赖。将 `local.properties.example` 复制为 `local.properties`，填入本机的 `sdk.dir`。已有配置时请直接编辑，避免覆盖签名设置。

**Windows PowerShell**

```powershell
git clone https://github.com/Harvey-ljx/shiji.git
Set-Location shiji
if (-not (Test-Path .\local.properties)) { Copy-Item .\local.properties.example .\local.properties }
# 配置本机 sdk.dir 后运行
.\gradlew.bat testDebugUnitTest assembleDebug
```

**macOS / Linux**

```sh
git clone https://github.com/Harvey-ljx/shiji.git
cd shiji
test -f local.properties || cp local.properties.example local.properties
# 配置本机 sdk.dir 后运行
sh ./gradlew testDebugUnitTest assembleDebug
```

调试包位于 `app/build/outputs/apk/debug/app-debug.apk`。调试版与正式版包名相同，签名一般不同。请在独立模拟器上开发，保留日常使用设备上的正式版及账本。

<details>
<summary>构建自己的签名包</summary>

将自己的签名文件放到 `app/keystore/shiji-release.jks`，仅在本机的 `local.properties` 设置 `signing.storePassword`、`signing.keyAlias`、`signing.keyPassword`。项目不会提供原作者的签名私钥。以下命令在项目根目录执行。

```sh
sh ./gradlew testDebugUnitTest testReleaseUnitTest :app:lintVitalRelease assembleRelease
```

Windows 使用 `.\gradlew.bat`。通用包在 `app/build/outputs/apk/release/app-release.apk`。只构建单一架构时可追加 `-PshijiAbi=arm64-v8a`。自签名包无法覆盖原签名版本。

</details>

### 代码导航

| 路径 | 负责的内容 |
| --- | --- |
| [capture](app/src/main/java/com/harvey/shiji/capture) | 通知、短信、无障碍、截图识字、去重、后台服务与 AI 补全 |
| [parse](app/src/main/java/com/harvey/shiji/parse) | 金额与方向判断、结果页筛选、商户词库 |
| [data](app/src/main/java/com/harvey/shiji/data) | SQLite、数据迁移、留痕、备份、偏好设置与金额格式 |
| [ui/screens](app/src/main/java/com/harvey/shiji/ui/screens) | 首页、明细、收件箱、统计、资产、设置与诊断 |
| [单元测试](app/src/test/java/com/harvey/shiji) | 解析规则、重复记录、金额安全、账户与订阅边界 |

## 报告问题与参与开发

请先看[验收记录与已知边界](docs/verification.md)。可以通过 [Issues](https://github.com/Harvey-ljx/shiji/issues) 报告问题，附应用版本、设备系统、识别方式、脱敏后的示例以及期望结果。请勿提交真实账本、完整短信、付款码、API 密钥或签名文件。提交补丁前阅读[贡献说明](CONTRIBUTING.md)。

## 许可

拾记按[拾记非商业源码许可协议第 1 版](LICENSE)公开源码。个人可以免费下载、修改并私下非商业自用。对外分发原版或改版、向他人提供其功能时，须免费公开对应源码、保留署名并沿用相同条款。

**商业使用权由原作者 Harvey-ljx 保留。** 第三方不得销售、换皮收费、投放广告变现、设置付费会员或将本项目及其衍生作品用于商业产品和服务。公开修改源码不产生商用权。第三方依赖按[各自条款](docs/third-party.md)使用。

Source available for non-commercial use. Private non-commercial modifications may stay private. Redistribution or hosted access requires corresponding public source under the same terms, free of charge. Commercial rights are reserved by the original author. The [Chinese license](LICENSE) governs.
