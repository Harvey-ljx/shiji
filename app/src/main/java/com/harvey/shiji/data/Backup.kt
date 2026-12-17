package com.harvey.shiji.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * 全量备份 / 恢复：JSON 单文件，包含账户、流水、订阅与预算。
 * 恢复时账户 id 会重映射，避免与现有数据冲突；可选择「覆盖」或「合并」。
 */
object Backup {

    const val FORMAT = 2

    data class Summary(
        val format: Int,
        val exportedAt: Long,
        val accounts: Int,
        val txns: Int,
        val subs: Int,
        val budgetCents: Long
    )

    data class Result(
        val accounts: Int,
        val txns: Int,
        val subs: Int,
        val skipped: Int
    )

    fun exportJson(): String = Repo.inTransaction {
        val root = JSONObject()
        root.put("format", FORMAT)
        root.put("exportedAt", System.currentTimeMillis())
        root.put("budgetCents", Settings.budgetCents)
        root.put("budgetOn", Settings.monthlyBudgetOn)

        val accounts = JSONArray()
        Repo.accounts(includeArchived = true).forEach { a ->
            accounts.put(
                JSONObject()
                    .put("id", a.id)
                    .put("name", a.name)
                    .put("type", a.type.name)
                    .put("opening", a.openingCents)
                    .put("limit", a.limitCents)
                    .put("color", a.color)
                    .put("sort", a.sort)
                    .put("archived", a.archived)
            )
        }
        root.put("accounts", accounts)

        val txns = JSONArray()
        Repo.allTxns().forEach { t ->
            txns.put(
                JSONObject()
                    .put("type", t.type.name)
                    .put("amount", t.amountCents)
                    .put("category", t.categoryKey)
                    .put("account", t.accountId)
                    .put("toAccount", t.toAccountId ?: JSONObject.NULL)
                    .put("merchant", t.merchant)
                    .put("note", t.note)
                    .put("ts", t.ts)
                    .put("channel", t.channel)
                    .put("source", t.source)
                    .put("raw", t.rawText)
                    .put("confidence", t.confidence.toDouble())
                    .put("status", t.status)
                    .put("aiFilled", t.aiFilled)
                    .put("externalId", t.externalId ?: JSONObject.NULL)
                    .put("history", JSONArray(Repo.history(t.id).map { it.toJson() }))
            )
        }
        root.put("txns", txns)

        val subs = JSONArray()
        Repo.subs().forEach { s ->
            subs.put(
                JSONObject()
                    .put("name", s.name)
                    .put("amount", s.amountCents)
                    .put("category", s.categoryKey)
                    .put("account", s.accountId)
                    .put("cycleDays", s.cycleDays)
                    .put("nextTs", s.nextTs)
                    .put("active", s.active)
                    .put("note", s.note)
            )
        }
        root.put("subs", subs)
        root.toString()
    }

    /** 在覆盖任何表之前校验结构、引用和留痕，拒绝截断或误选的文件。 */
    private fun validated(json: String): JSONObject {
        val root = JSONObject(json)
        val format = root.getInt("format")
        require(format in 1..FORMAT) { "备份文件版本不支持" }
        if (root.has("budgetCents")) require(root.getLong("budgetCents") >= 0L) { "预算金额无效" }
        if (root.has("budgetOn")) root.getBoolean("budgetOn")
        val accounts = root.getJSONArray("accounts")
        val txns = root.getJSONArray("txns")
        val subs = root.getJSONArray("subs")
        val ids = mutableSetOf<Long>()
        var hasActive = false
        for (i in 0 until accounts.length()) {
            val account = accounts.getJSONObject(i)
            val id = account.getLong("id")
            require(id > 0L && ids.add(id) && account.getString("name").isNotBlank()) { "账户信息无效" }
            AccType.valueOf(account.getString("type"))
            if (!account.optBoolean("archived")) hasActive = true
        }
        require(hasActive) { "备份没有可用账户" }
        val keys = mutableSetOf<String>()
        for (i in 0 until txns.length()) {
            val txn = txns.getJSONObject(i)
            val amount = txn.getLong("amount")
            val status = txn.getString("status")
            val type = TxType.valueOf(txn.getString("type"))
            require((amount > 0 || type == TxType.ADJUST) && txn.getLong("ts") > 0L &&
                status in setOf(Txn.STATUS_BOOKED, Txn.STATUS_PENDING, Txn.STATUS_IGNORED, Txn.STATUS_DELETED) &&
                txn.optDouble("confidence", 1.0) in 0.0..1.0) { "账单数据无效" }
            require(txn.getLong("account") in ids || txn.getLong("account") == 0L) { "账单引用了缺失的账户" }
            if (!txn.isNull("toAccount")) require(txn.getLong("toAccount") in ids || txn.getLong("toAccount") == 0L) {
                "账单的转入账户不存在"
            }
            if (format >= 2) {
                val entries = txn.getJSONArray("history")
                require(entries.length() > 0) { "备份缺少账单留痕" }
                for (j in 0 until entries.length()) {
                    val event = TxnHistory.fromJson(entries.getJSONObject(j))
                    require(event.key.isNotBlank() && keys.add(event.key)) { "重复的留痕标识" }
                    if (j == entries.length() - 1) {
                        require(event.snapshot.getLong("amount") == amount &&
                            event.snapshot.getString("status") == status &&
                            event.snapshot.getString("type") == type.name) { "账单与最后一条留痕不一致" }
                    }
                }
            }
        }
        for (i in 0 until subs.length()) {
            val sub = subs.getJSONObject(i)
            require(sub.optLong("account") == 0L || sub.optLong("account") in ids) { "订阅引用了缺失的账户" }
            require(sub.getString("name").isNotBlank() && sub.getLong("amount") >= 0 &&
                sub.optInt("cycleDays", 30) > 0) { "订阅内容无效" }
        }
        return root
    }

    fun peek(json: String): Summary? {
        val o = runCatching { validated(json) }.getOrNull() ?: return null
        return Summary(
            format = o.optInt("format"),
            exportedAt = o.optLong("exportedAt"),
            accounts = o.optJSONArray("accounts")?.length() ?: 0,
            txns = o.optJSONArray("txns")?.length() ?: 0,
            subs = o.optJSONArray("subs")?.length() ?: 0,
            budgetCents = o.optLong("budgetCents", 0L)
        )
    }

    fun restore(json: String, replace: Boolean): Result {
        val o = validated(json)
        val result = Repo.inTransaction {
            restoreValidated(o.getJSONArray("accounts"), o.getJSONArray("txns"), o.getJSONArray("subs"), replace)
        }
        if (replace && o.has("budgetCents")) {
            Settings.updateBudget(o.getLong("budgetCents"), o.optBoolean("budgetOn", true))
        }
        Store.bump()
        return result
    }

    private fun restoreValidated(
        accArr: JSONArray, txnArr: JSONArray, subArr: JSONArray, replace: Boolean
    ): Result {
        if (replace) Repo.wipeAllForRestore()
        val existing = Repo.accounts(includeArchived = true)
        // 0 表示未指定账户。保留它，避免导入时把未绑定的订阅或待确认记录指向首个账户。
        val idMap = hashMapOf(0L to 0L)
        var accCount = 0

        for (i in 0 until accArr.length()) {
            val a = accArr.optJSONObject(i) ?: continue
            val name = a.optString("name").ifBlank { "未命名账户" }
            val type = AccType.of(a.optString("type"))
            val oldId = a.optLong("id")
            val reused = if (!replace) existing.firstOrNull { it.name == name && it.type == type } else null
            if (reused != null) {
                idMap[oldId] = reused.id
                continue
            }
            val newId = Repo.rawInsertAccount(
                Account(
                    name = name, type = type,
                    openingCents = a.optLong("opening"),
                    limitCents = a.optLong("limit"),
                    color = a.optLong("color", 0xFF0F5C4C),
                    sort = a.optInt("sort", 90),
                    archived = a.optBoolean("archived", false)
                )
            )
            idMap[oldId] = newId
            accCount++
        }

        val fallback = Repo.accounts().firstOrNull()?.id ?: 0L
        var txnCount = 0
        var skipped = 0
        for (i in 0 until txnArr.length()) {
            val t = txnArr.optJSONObject(i) ?: continue
            val ts = t.optLong("ts")
            val amount = t.optLong("amount")
            val merchant = t.optString("merchant")
            val status = t.optString("status", Txn.STATUS_BOOKED)
            val history = t.optJSONArray("history")?.let { array ->
                List(array.length()) { TxnHistory.fromJson(array.getJSONObject(it)) }
            }.orEmpty()
            // 新流水有稳定的事件标识，金额、时间和商户相同也可能是两笔独立交易。
            val legacy = history.firstOrNull()?.action != TxnAction.CREATED
            if (!replace && (history.any { Repo.hasHistoryKey(it.key) } ||
                    (legacy && status != Txn.STATUS_DELETED && Repo.existsSimilar(ts, amount, merchant,
                        t.getString("type"), t.optString("channel", Channel.OTHER.name))))) {
                skipped++
                continue
            }
            val accountId = idMap[t.optLong("account")] ?: fallback
            val toOld = if (t.isNull("toAccount")) null else t.optLong("toAccount")
            Repo.rawInsertTxn(
                Txn(
                    type = TxType.of(t.optString("type")),
                    amountCents = amount,
                    categoryKey = t.optString("category", "other"),
                    accountId = accountId,
                    toAccountId = toOld?.let { idMap[it] },
                    merchant = merchant,
                    note = t.optString("note"),
                    ts = ts,
                    channel = t.optString("channel", Channel.OTHER.name),
                    source = t.optString("source", Source.IMPORT.name),
                    rawText = t.optString("raw"),
                    confidence = t.optDouble("confidence", 1.0).toFloat(),
                    status = status,
                    aiFilled = t.optBoolean("aiFilled", false),
                    externalId = if (t.isNull("externalId")) null else t.optString("externalId")
                ), history
            )
            txnCount++
        }

        var subCount = 0
        for (i in 0 until subArr.length()) {
            val s = subArr.optJSONObject(i) ?: continue
            val name = s.optString("name")
            if (name.isBlank()) continue
            if (!replace && Repo.subs().any { it.name == name }) continue
            Repo.rawInsertSub(
                Subscription(
                    name = name,
                    amountCents = s.optLong("amount"),
                    categoryKey = s.optString("category", "sub"),
                    accountId = idMap[s.optLong("account")] ?: fallback,
                    cycleDays = s.optInt("cycleDays", 30),
                    nextTs = s.optLong("nextTs", System.currentTimeMillis()),
                    active = s.optBoolean("active", true),
                    note = s.optString("note")
                )
            )
            subCount++
        }

        return Result(accounts = accCount, txns = txnCount, subs = subCount, skipped = skipped)
    }
}
