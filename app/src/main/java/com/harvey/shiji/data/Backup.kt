package com.harvey.shiji.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * 全量备份 / 恢复：JSON 单文件，包含账户、流水、订阅与预算。
 * 恢复时账户 id 会重映射，避免与现有数据冲突；可选择「覆盖」或「合并」。
 */
object Backup {

    const val FORMAT = 1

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

    fun exportJson(): String {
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
        return root.toString()
    }

    fun peek(json: String): Summary? {
        val o = runCatching { JSONObject(json) }.getOrNull() ?: return null
        if (o.optInt("format", 0) != FORMAT) return null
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
        val o = JSONObject(json)
        require(o.optInt("format", 0) == FORMAT) { "备份文件版本不支持" }

        val accArr = o.optJSONArray("accounts") ?: JSONArray()
        val txnArr = o.optJSONArray("txns") ?: JSONArray()
        val subArr = o.optJSONArray("subs") ?: JSONArray()

        return Repo.inTransaction { restoreValidated(o, accArr, txnArr, subArr, replace) }
    }

    private fun restoreValidated(
        o: JSONObject, accArr: JSONArray, txnArr: JSONArray, subArr: JSONArray, replace: Boolean
    ): Result {
        if (replace) Repo.wipeAllForRestore()
        val existing = Repo.accounts(includeArchived = true)
        val idMap = HashMap<Long, Long>()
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
            if (!replace && Repo.existsSimilar(ts, amount, merchant)) {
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
                    status = t.optString("status", Txn.STATUS_BOOKED),
                    aiFilled = t.optBoolean("aiFilled", false),
                    externalId = if (t.isNull("externalId")) null else t.optString("externalId")
                )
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

        val budget = o.optLong("budgetCents", 0L)
        if (budget > 0) Settings.updateBudget(budget)
        Store.bump()
        return Result(accounts = accCount, txns = txnCount, subs = subCount, skipped = skipped)
    }
}
