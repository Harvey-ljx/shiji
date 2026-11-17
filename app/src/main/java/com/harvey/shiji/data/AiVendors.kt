package com.harvey.shiji.data

/** 常见大模型厂商的 OpenAI 兼容端点预设，用户只需选厂商 + 填 Key。 */
data class AiVendor(
    val key: String,
    val name: String,
    val baseUrl: String,
    val model: String,
    val note: String
)

object AiVendors {
    val list = listOf(
        AiVendor("openai", "OpenAI", "https://api.openai.com/v1", "gpt-4o-mini", "官方端点，需可访问的网络"),
        AiVendor("deepseek", "DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat", "国内直连，中文账单理解好"),
        AiVendor("dashscope", "通义千问", "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-plus", "阿里云百炼兼容模式"),
        AiVendor("moonshot", "Kimi", "https://api.moonshot.cn/v1", "moonshot-v1-8k", "月之暗面开放平台"),
        AiVendor("zhipu", "智谱 GLM", "https://open.bigmodel.cn/api/paas/v4", "glm-4-flash", "有免费额度，响应快"),
        AiVendor("siliconflow", "硅基流动", "https://api.siliconflow.cn/v1", "Qwen/Qwen2.5-7B-Instruct", "多模型聚合，按量计费"),
        AiVendor("custom", "自定义", "", "", "手动填写调用地址与模型名")
    )

    fun of(key: String?): AiVendor = list.firstOrNull { it.key == key } ?: list.first()

    /** 反查：地址+模型与某个预设一致时返回该厂商，否则 custom。 */
    fun match(baseUrl: String, model: String): AiVendor =
        list.firstOrNull {
            it.key != "custom" && it.baseUrl.equals(baseUrl.trim(), ignoreCase = true) &&
                it.model.equals(model.trim(), ignoreCase = true)
        } ?: of("custom")
}
