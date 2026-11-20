# 拾记 ShiJi

本地优先的 Android 记账应用。可从支付通知、银行短信、支付页面和系统分享中识别交易；不确定的结果进入「待确认」。支付页面不向无障碍接口提供文字时，应用可在本机截图并用随 APK 打包的中文模型识字。截图不保存、不上传；系统保护的页面可能拒绝截图。

## 安装与数据

- Android 8.0 及以上。
- **新安装不含演示流水、待确认记录或订阅。** 首次启动仅创建一个零余额的「默认账户」，可在「资产」里调整或添加账户。
- 升级安装不会清除已有账本。需要清理旧版示例数据时，可先备份，再在应用设置中清空记录并自行调整账户。
- 自动识别需要用户在系统设置中开启通知使用权和「拾记 · 支付识屏」。支付页面识别受 Android 和支付应用限制，真实支付自动入账仍需按「设置 → 识别诊断」核验。
- 识屏已覆盖微信、支付宝、云闪付，以及列入监测的购物、出行和银行应用；后两类目前采用较保守的完成页规则，仍需逐个应用的真实页面验证。各场景的公开样本与待验证范围见 [结果页识别说明](docs/screen-scenes.md)。

## 构建

需要 JDK 17、Android SDK 35。复制 `local.properties.example` 为 `local.properties`，填入本机 SDK 路径：

```shell
./gradlew testDebugUnitTest assembleDebug
```

发布版使用 `app/keystore/shiji-release.jks` 和 `local.properties` 中的 `signing.storePassword`、`signing.keyAlias`、`signing.keyPassword`。这些文件和口令**不要提交到 GitHub**。持有原签名密钥才能构建可覆盖升级的发布包。

```shell
./gradlew assembleRelease
```

通用 APK 默认包含 arm64-v8a、armeabi-v7a、x86 和 x86_64。仅构建指定架构时可传 `-PshijiAbi=arm64-v8a`。

## 隐私与限制

账本保存在应用私有 SQLite 数据库。云端 AI 补全需用户主动配置 API；离线识图不调用云端。识屏仅处理代码列出的支付类应用，在锁屏和息屏时不读取。后台服务受 Android 和厂商省电策略限制，无法保证持续运行。
