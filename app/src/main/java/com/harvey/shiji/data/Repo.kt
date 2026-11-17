package com.harvey.shiji.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.File

private class LedgerDb(ctx: Context) : SQLiteOpenHelper(ctx, "shiji.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE account(
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              name TEXT NOT NULL,
              type TEXT NOT NULL,
              opening_cents INTEGER NOT NULL DEFAULT 0,
              limit_cents INTEGER NOT NULL DEFAULT 0,
              color INTEGER NOT NULL DEFAULT 0,
              sort INTEGER NOT NULL DEFAULT 0,
              archived INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE txn(
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              type TEXT NOT NULL,
              amount_cents INTEGER NOT NULL,
              category_key TEXT NOT NULL DEFAULT 'other',
              account_id INTEGER NOT NULL DEFAULT 0,
              to_account_id INTEGER,
              merchant TEXT NOT NULL DEFAULT '',
              note TEXT NOT NULL DEFAULT '',
              ts INTEGER NOT NULL,
              channel TEXT NOT NULL DEFAULT 'OTHER',
              source TEXT NOT NULL DEFAULT 'MANUAL',
              raw_text TEXT NOT NULL DEFAULT '',
              confidence REAL NOT NULL DEFAULT 1,
              status TEXT NOT NULL DEFAULT 'BOOKED',
              ai_filled INTEGER NOT NULL DEFAULT 0,
              external_id TEXT,
              created_at INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_txn_ts ON txn(ts)")
        db.execSQL("CREATE INDEX idx_txn_status ON txn(status)")
        db.execSQL("CREATE TABLE subscription(" +
            "id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, amount_cents INTEGER NOT NULL," +
            "category_key TEXT NOT NULL DEFAULT 'sub', account_id INTEGER NOT NULL DEFAULT 0," +
            "cycle_days INTEGER NOT NULL DEFAULT 30, next_ts INTEGER NOT NULL, active INTEGER NOT NULL DEFAULT 1," +
            "note TEXT NOT NULL DEFAULT '')")
        // 新安装只创建一个零余额的可用账户，不预置演示流水或订阅。
        db.execSQL("INSERT INTO account(name,type,opening_cents,sort) VALUES('默认账户','CASH',0,1)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
}

data class AccBalance(val account: Account, val balanceCents: Long) {
    val isCredit: Boolean get() = account.type.isCredit
    /** 信用卡已用额度（正数） */
    val owedCents: Long get() = if (isCredit) -balanceCents else 0
    val availableCents: Long get() = if (isCredit) account.limitCents - owedCents else balanceCents
}

data class CatAgg(val cat: Cat, val cents: Long, val count: Int)
data class DayAgg(val dayStart: Long, val cents: Long)
data class ChannelAgg(val channel: Channel, val cents: Long, val count: Int)

object Repo {
    private lateinit var helper: LedgerDb
    lateinit var appContext: Context
        private set

    fun init(ctx: Context) {
        appContext = ctx.applicationContext
        helper = LedgerDb(appContext)
    }

    private fun db(): SQLiteDatabase = helper.writableDatabase

    fun <T> inTransaction(block: () -> T): T {
        val database = db()
        database.beginTransaction()
        try {
            val result = block()
            database.setTransactionSuccessful()
            return result
        } finally {
            database.endTransaction()
        }
    }

    // ---------------------------------------------------------------- accounts
    fun accounts(includeArchived: Boolean = false): List<Account> {
        val list = mutableListOf<Account>()
        val c = db().rawQuery(
            "SELECT id,name,type,opening_cents,limit_cents,color,sort,archived FROM account" +
                (if (includeArchived) "" else " WHERE archived=0") + " ORDER BY sort,id", null
        )
        c.use {
            while (c.moveToNext()) {
                list += Account(
                    id = c.getLong(0), name = c.getString(1), type = AccType.of(c.getString(2)),
                    openingCents = c.getLong(3), limitCents = c.getLong(4), color = c.getLong(5),
                    sort = c.getInt(6), archived = c.getInt(7) == 1
                )
            }
        }
        return list
    }

    fun account(id: Long): Account? = accounts(true).firstOrNull { it.id == id }

    fun balances(): List<AccBalance> {
        val sql = """
            SELECT a.id,a.name,a.type,a.opening_cents,a.limit_cents,a.color,a.sort,a.archived,
              a.opening_cents
              + IFNULL((SELECT SUM(t.amount_cents) FROM txn t WHERE t.status='BOOKED' AND t.account_id=a.id AND t.type IN ('INCOME','REFUND','RED_PACKET_IN','ADJUST')),0)
              - IFNULL((SELECT SUM(t.amount_cents) FROM txn t WHERE t.status='BOOKED' AND t.account_id=a.id AND t.type IN ('EXPENSE','RED_PACKET_OUT')),0)
              - IFNULL((SELECT SUM(t.amount_cents) FROM txn t WHERE t.status='BOOKED' AND t.account_id=a.id AND t.type IN ('TRANSFER','REPAYMENT')),0)
              + IFNULL((SELECT SUM(t.amount_cents) FROM txn t WHERE t.status='BOOKED' AND t.to_account_id=a.id AND t.type IN ('TRANSFER','REPAYMENT')),0)
            FROM account a WHERE a.archived=0 ORDER BY a.sort,a.id
        """.trimIndent()
        val out = mutableListOf<AccBalance>()
        db().rawQuery(sql, null).use { c ->
            while (c.moveToNext()) {
                val acc = Account(
                    id = c.getLong(0), name = c.getString(1), type = AccType.of(c.getString(2)),
                    openingCents = c.getLong(3), limitCents = c.getLong(4), color = c.getLong(5),
                    sort = c.getInt(6), archived = c.getInt(7) == 1
                )
                out += AccBalance(acc, c.getLong(8))
            }
        }
        return out
    }

    fun insertAccount(a: Account): Long {
        val cv = ContentValues().apply {
            put("name", a.name); put("type", a.type.name); put("opening_cents", a.openingCents)
            put("limit_cents", a.limitCents); put("color", a.color); put("sort", a.sort)
        }
        val id = db().insert("account", null, cv)
        Store.bump()
        return id
    }

    fun updateAccount(a: Account) {
        val cv = ContentValues().apply {
            put("name", a.name); put("type", a.type.name); put("opening_cents", a.openingCents)
            put("limit_cents", a.limitCents); put("color", a.color); put("sort", a.sort)
            put("archived", if (a.archived) 1 else 0)
        }
        db().update("account", cv, "id=?", arrayOf(a.id.toString()))
        Store.bump()
    }

    // ---------------------------------------------------------------- txns
    private fun cursorToTxn(c: Cursor) = Txn(
        id = c.getLong(0), type = TxType.of(c.getString(1)), amountCents = c.getLong(2),
        categoryKey = c.getString(3), accountId = c.getLong(4),
        toAccountId = if (c.isNull(5)) null else c.getLong(5),
        merchant = c.getString(6), note = c.getString(7), ts = c.getLong(8),
        channel = c.getString(9), source = c.getString(10), rawText = c.getString(11),
        confidence = c.getFloat(12), status = c.getString(13), aiFilled = c.getInt(14) == 1,
        externalId = if (c.isNull(15)) null else c.getString(15)
    )

    private val cols = "id,type,amount_cents,category_key,account_id,to_account_id,merchant,note,ts," +
        "channel,source,raw_text,confidence,status,ai_filled,external_id"

    /**
     * @param typeFilter null 表示全部；传 EXPENSE 时同时包含「发红包」，传 INCOME 时包含「收红包」
     */
    fun txns(
        from: Long,
        to: Long,
        typeFilter: TxType? = null,
        query: String = "",
        includePending: Boolean = false,
        limit: Int = 1000
    ): List<Txn> {
        val sb = StringBuilder("SELECT $cols FROM txn WHERE ts>=? AND ts<?")
        val args = mutableListOf(from.toString(), to.toString())
        if (!includePending) sb.append(" AND status='BOOKED'")
        when (typeFilter) {
            TxType.EXPENSE -> sb.append(" AND type IN ('EXPENSE','RED_PACKET_OUT')")
            TxType.INCOME -> sb.append(" AND type IN ('INCOME','RED_PACKET_IN','REFUND')")
            TxType.TRANSFER -> sb.append(" AND type IN ('TRANSFER','REPAYMENT')")
            null -> {}
            else -> { sb.append(" AND type=?"); args += typeFilter.name }
        }
        if (query.isNotBlank()) {
            sb.append(" AND (merchant LIKE ? OR note LIKE ? OR raw_text LIKE ?)")
            val q = "%$query%"
            args += q; args += q; args += q
        }
        sb.append(" ORDER BY ts DESC, id DESC LIMIT $limit")
        val out = mutableListOf<Txn>()
        db().rawQuery(sb.toString(), args.toTypedArray()).use { c ->
            while (c.moveToNext()) out += cursorToTxn(c)
        }
        return out
    }

    fun recent(limit: Int = 6, includePending: Boolean = false): List<Txn> {
        val out = mutableListOf<Txn>()
        db().rawQuery(
            "SELECT $cols FROM txn " + (if (includePending) "" else "WHERE status='BOOKED' ") +
                "ORDER BY ts DESC, id DESC LIMIT $limit", null
        ).use { c -> while (c.moveToNext()) out += cursorToTxn(c) }
        return out
    }

    fun txn(id: Long): Txn? {
        db().rawQuery("SELECT $cols FROM txn WHERE id=?", arrayOf(id.toString())).use { c ->
            return if (c.moveToNext()) cursorToTxn(c) else null
        }
    }

    fun pending(): List<Txn> {
        val out = mutableListOf<Txn>()
        db().rawQuery("SELECT $cols FROM txn WHERE status='PENDING' ORDER BY ts DESC", null).use { c ->
            while (c.moveToNext()) out += cursorToTxn(c)
        }
        return out
    }

    fun insert(t: Txn): Long {
        val cv = ContentValues().apply {
            put("type", t.type.name); put("amount_cents", t.amountCents)
            put("category_key", t.categoryKey); put("account_id", t.accountId)
            if (t.toAccountId != null) put("to_account_id", t.toAccountId) else putNull("to_account_id")
            put("merchant", t.merchant); put("note", t.note); put("ts", t.ts)
            put("channel", t.channel); put("source", t.source); put("raw_text", t.rawText)
            put("confidence", t.confidence); put("status", t.status)
            put("ai_filled", if (t.aiFilled) 1 else 0)
            if (t.externalId != null) put("external_id", t.externalId) else putNull("external_id")
            put("created_at", System.currentTimeMillis())
        }
        val id = db().insert("txn", null, cv)
        Store.bump()
        return id
    }

    fun update(t: Txn) {
        val cv = ContentValues().apply {
            put("type", t.type.name); put("amount_cents", t.amountCents)
            put("category_key", t.categoryKey); put("account_id", t.accountId)
            if (t.toAccountId != null) put("to_account_id", t.toAccountId) else putNull("to_account_id")
            put("merchant", t.merchant); put("note", t.note); put("ts", t.ts)
            put("channel", t.channel); put("source", t.source); put("status", t.status)
            put("confidence", t.confidence)
            put("ai_filled", if (t.aiFilled) 1 else 0)
        }
        db().update("txn", cv, "id=?", arrayOf(t.id.toString()))
        Store.bump()
    }

    fun delete(id: Long) {
        db().delete("txn", "id=?", arrayOf(id.toString()))
        Store.bump()
    }

    fun setStatus(id: Long, status: String) {
        val cv = ContentValues().apply { put("status", status) }
        db().update("txn", cv, "id=?", arrayOf(id.toString()))
        Store.bump()
    }

    /**
     * 跨渠道去重：同金额、时间窗内的既有记录。
     * 只回看 [backMs]，向前仅容忍 [aheadMs]（通知与短信可能略有先后）。
     */
    fun findNearDuplicate(amountCents: Long, ts: Long, backMs: Long = 180_000L, aheadMs: Long = 20_000L): Txn? {
        db().rawQuery(
            "SELECT $cols FROM txn WHERE amount_cents=? AND status!='IGNORED' AND ts BETWEEN ? AND ? " +
                "ORDER BY ABS(ts-?) LIMIT 1",
            arrayOf(
                amountCents.toString(), (ts - backMs).toString(), (ts + aheadMs).toString(), ts.toString()
            )
        ).use { c -> return if (c.moveToNext()) cursorToTxn(c) else null }
    }

    // ---------------------------------------------------------------- aggregates
    fun expenseCents(from: Long, to: Long): Long {
        db().rawQuery(
            "SELECT IFNULL(SUM(amount_cents),0) FROM txn WHERE status='BOOKED' " +
                "AND type IN ('EXPENSE','RED_PACKET_OUT') AND ts>=? AND ts<?",
            arrayOf(from.toString(), to.toString())
        ).use { c -> return if (c.moveToNext()) c.getLong(0) else 0 }
    }

    fun incomeCents(from: Long, to: Long): Long {
        db().rawQuery(
            "SELECT IFNULL(SUM(amount_cents),0) FROM txn WHERE status='BOOKED' " +
                "AND type IN ('INCOME','RED_PACKET_IN','REFUND') AND ts>=? AND ts<?",
            arrayOf(from.toString(), to.toString())
        ).use { c -> return if (c.moveToNext()) c.getLong(0) else 0 }
    }

    fun netCents(from: Long, to: Long): Long = incomeCents(from, to) - expenseCents(from, to)

    fun countFor(from: Long, to: Long): Int {
        db().rawQuery(
            "SELECT COUNT(*) FROM txn WHERE status='BOOKED' AND ts>=? AND ts<?",
            arrayOf(from.toString(), to.toString())
        ).use { c -> return if (c.moveToNext()) c.getInt(0) else 0 }
    }

    fun byCategory(from: Long, to: Long, kind: CatKind): List<CatAgg> {
        val sql = if (kind == CatKind.EXPENSE)
            "SELECT category_key, SUM(amount_cents), COUNT(*) FROM txn WHERE status='BOOKED' " +
                "AND type IN ('EXPENSE','RED_PACKET_OUT') AND ts>=? AND ts<? GROUP BY category_key"
        else
            "SELECT category_key, SUM(amount_cents), COUNT(*) FROM txn WHERE status='BOOKED' " +
                "AND type IN ('INCOME','RED_PACKET_IN','REFUND') AND ts>=? AND ts<? GROUP BY category_key"
        val out = mutableListOf<CatAgg>()
        db().rawQuery(sql, arrayOf(from.toString(), to.toString())).use { c ->
            while (c.moveToNext()) {
                out += CatAgg(Cats.of(c.getString(0), kind), c.getLong(1), c.getInt(2))
            }
        }
        return out.filter { it.cents != 0L }.sortedByDescending { it.cents }
    }

    fun dailyExpense(from: Long, to: Long): List<DayAgg> {
        val out = mutableListOf<DayAgg>()
        val sql = """
            SELECT (ts/86400000)*86400000 AS d,
              SUM(CASE WHEN type IN ('EXPENSE','RED_PACKET_OUT') THEN amount_cents
                       WHEN type='REFUND' THEN -amount_cents ELSE 0 END)
            FROM txn WHERE status='BOOKED' AND ts>=? AND ts<? GROUP BY d ORDER BY d
        """.trimIndent()
        db().rawQuery(sql, arrayOf(from.toString(), to.toString())).use { c ->
            while (c.moveToNext()) {
                // SQLite 以 UTC 切日；转换成本地零点
                val utcDay = c.getLong(0)
                val local = Fmt.toMillis(Fmt.date(utcDay + 12 * 3600_000L))
                out += DayAgg(local, c.getLong(1))
            }
        }
        return out
    }

    fun byChannel(from: Long, to: Long): List<ChannelAgg> {
        val out = mutableListOf<ChannelAgg>()
        db().rawQuery(
            "SELECT channel, SUM(amount_cents), COUNT(*) FROM txn WHERE status='BOOKED' " +
                "AND type IN ('EXPENSE','RED_PACKET_OUT') AND ts>=? AND ts<? GROUP BY channel " +
                "ORDER BY 2 DESC", arrayOf(from.toString(), to.toString())
        ).use { c ->
            while (c.moveToNext()) {
                out += ChannelAgg(Channel.of(c.getString(0)), c.getLong(1), c.getInt(2))
            }
        }
        return out
    }

    fun totalCount(): Int {
        db().rawQuery("SELECT COUNT(*) FROM txn", null).use { c ->
            return if (c.moveToNext()) c.getInt(0) else 0
        }
    }

    // ---------------------------------------------------------------- 备份 / 恢复
    fun allTxns(): List<Txn> {
        val out = mutableListOf<Txn>()
        db().rawQuery("SELECT $cols FROM txn ORDER BY ts", null).use { c ->
            while (c.moveToNext()) out += cursorToTxn(c)
        }
        return out
    }

    /** 覆盖恢复前清空账户、流水与订阅（不动设置）。 */
    fun wipeAllForRestore() {
        val d = db()
        d.delete("txn", null, null)
        d.delete("subscription", null, null)
        d.delete("account", null, null)
    }

    /** 供导入使用：不触发刷新，导入结束后统一 bump。 */
    fun rawInsertAccount(a: Account): Long {
        val cv = ContentValues().apply {
            put("name", a.name); put("type", a.type.name); put("opening_cents", a.openingCents)
            put("limit_cents", a.limitCents); put("color", a.color); put("sort", a.sort)
            put("archived", if (a.archived) 1 else 0)
        }
        return db().insert("account", null, cv)
    }

    fun rawInsertTxn(t: Txn) {
        val cv = ContentValues().apply {
            put("type", t.type.name); put("amount_cents", t.amountCents)
            put("category_key", t.categoryKey); put("account_id", t.accountId)
            if (t.toAccountId != null) put("to_account_id", t.toAccountId) else putNull("to_account_id")
            put("merchant", t.merchant); put("note", t.note); put("ts", t.ts)
            put("channel", t.channel); put("source", t.source); put("raw_text", t.rawText)
            put("confidence", t.confidence); put("status", t.status)
            put("ai_filled", if (t.aiFilled) 1 else 0)
            if (t.externalId != null) put("external_id", t.externalId) else putNull("external_id")
            put("created_at", System.currentTimeMillis())
        }
        db().insert("txn", null, cv)
    }

    fun rawInsertSub(s: Subscription) {
        val cv = ContentValues().apply {
            put("name", s.name); put("amount_cents", s.amountCents); put("category_key", s.categoryKey)
            put("account_id", s.accountId); put("cycle_days", s.cycleDays)
            put("next_ts", s.nextTs); put("active", if (s.active) 1 else 0); put("note", s.note)
        }
        db().insert("subscription", null, cv)
    }

    fun existsSimilar(ts: Long, amountCents: Long, merchant: String): Boolean {
        db().rawQuery(
            "SELECT 1 FROM txn WHERE ts=? AND amount_cents=? AND merchant=? LIMIT 1",
            arrayOf(ts.toString(), amountCents.toString(), merchant)
        ).use { return it.moveToNext() }
    }

    // ---------------------------------------------------------------- subscriptions
    fun subs(): List<Subscription> {
        val out = mutableListOf<Subscription>()
        db().rawQuery(
            "SELECT id,name,amount_cents,category_key,account_id,cycle_days,next_ts,active,note " +
                "FROM subscription ORDER BY active DESC, next_ts", null
        ).use { c ->
            while (c.moveToNext()) {
                out += Subscription(
                    c.getLong(0), c.getString(1), c.getLong(2), c.getString(3), c.getLong(4),
                    c.getInt(5), c.getLong(6), c.getInt(7) == 1, c.getString(8)
                )
            }
        }
        return out
    }

    fun upsertSubscription(name: String, amountCents: Long, ts: Long) {
        val existing = subs().firstOrNull { it.name == name }
        if (existing != null) {
            val cv = ContentValues().apply {
                put("amount_cents", amountCents)
                put("next_ts", ts + 30L * 86400_000L)
                put("active", 1)
            }
            db().update("subscription", cv, "id=?", arrayOf(existing.id.toString()))
        } else {
            val cv = ContentValues().apply {
                put("name", name); put("amount_cents", amountCents); put("category_key", "sub")
                put("cycle_days", 30); put("next_ts", ts + 30L * 86400_000L); put("active", 1)
            }
            db().insert("subscription", null, cv)
        }
        Store.bump()
    }

    fun setSubActive(id: Long, active: Boolean) {
        val cv = ContentValues().apply { put("active", if (active) 1 else 0) }
        db().update("subscription", cv, "id=?", arrayOf(id.toString()))
        Store.bump()
    }

    // ---------------------------------------------------------------- export
    fun exportCsv(): File {
        val dir = File(appContext.cacheDir, "exports").apply { mkdirs() }
        val f = File(dir, "shiji-${Fmt.monthKey(System.currentTimeMillis())}.csv")
        val sb = StringBuilder("时间,类型,金额,分类,商户,账户,渠道,来源,备注,原始文本\n")
        db().rawQuery(
            "SELECT ts,type,amount_cents,category_key,merchant,account_id,channel,source,note,raw_text " +
                "FROM txn ORDER BY ts", null
        ).use { c ->
            while (c.moveToNext()) {
                val acc = account(c.getLong(5))?.name ?: ""
                val cat = Cats.byKey(c.getString(3)).name
                val row = listOf(
                    Fmt.fullDate(c.getLong(0)), TxType.of(c.getString(1)).label,
                    "%.2f".format(c.getLong(2) / 100.0), cat,
                    c.getString(4), acc, Channel.of(c.getString(6)).label,
                    Source.of(c.getString(7)).label, c.getString(8), c.getString(9)
                ).joinToString(",") { escapeCsv(it) }
                sb.append(row).append('\n')
            }
        }
        f.writeText(sb.toString(), Charsets.UTF_8)
        return f
    }

    private fun escapeCsv(s: String): String =
        if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

    fun clearAll() {
        db().delete("txn", null, null)
        db().delete("subscription", null, null)
        Store.bump()
    }

}
