package com.harvey.shiji.data

import org.json.JSONObject
import java.util.UUID

enum class TxnAction(val label: String) {
    CREATED("录入"), EDITED("手动修改"), EDITED_CONFIRMED("修改并确认入账"), CONFIRMED("确认入账"), IGNORED("忽略"),
    DELETED("删除"), AI_FILLED("AI 补全"), LEGACY("旧记录基线"), IMPORTED("从旧备份导入")
}

data class TxnHistory(
    val action: TxnAction,
    val at: Long,
    val snapshot: JSONObject,
    val key: String = UUID.randomUUID().toString()
) {
    fun toJson() = JSONObject().put("action", action.name).put("at", at)
        .put("key", key).put("snapshot", snapshot)

    companion object {
        fun fromJson(json: JSONObject) = TxnHistory(
            action = TxnAction.valueOf(json.getString("action")),
            at = json.getLong("at"),
            snapshot = json.getJSONObject("snapshot"),
            key = json.getString("key")
        )
    }
}
