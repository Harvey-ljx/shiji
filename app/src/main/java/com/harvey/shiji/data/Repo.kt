package com.harvey.shiji.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.File
import org.json.JSONObject

private class LedgerDb(ctx: Context) : SQLiteOpenHelper(ctx, "shiji.db", null, 2) {
    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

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
        createHistory(db)
        db.execSQL("CREATE TABLE subscription(" +
            "id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, amount_cents INTEGER NOT NULL," +
            "category_key TEXT NOT NULL DEFAULT 'sub', account_id INTEGER NOT NULL DEFAULT 0," +
            "cycle_days INTEGER NOT NULL DEFAULT 30, next_ts INTEGER NOT NULL, active INTEGER NOT NULL DEFAULT 1," +
            "note TEXT NOT NULL DEFAULT '')")
        // 新安装只创建一个零余额的可用账户，不预置演示流水或订阅。
        db.execSQL("INSERT INTO account(name,type,opening_cents,sort) VALUES('默认账户','CASH',0,1)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            createHistory(db)
            Repo.migrateHistory(db)
        }
    }

    private fun createHistory(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE txn_history(id INTEGER PRIMARY KEY, txn_id INTEGER NOT NULL " +
                "REFERENCES txn(id) ON DELETE CASCADE, event_key TEXT NOT NULL UNIQUE, " +
                "action TEXT NOT NULL, at INTEGER NOT NULL, snapshot TEXT NOT NULL)"
        )
        db.execSQL("CREATE INDEX idx_txn_history_txn ON txn_history(txn_id,id)")
    }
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
        val id = db().insertOrThrow("account", null, cv)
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

    internal fun migrateHistory(database: SQLiteDatabase) {
        val names = accountNames(database)
        database.rawQuery("SELECT $cols,created_at FROM txn", null).use { c ->
            while (c.moveToNext()) {
                val t = cursorToTxn(c)
                writeHistory(database, t.id, event(t, TxnAction.LEGACY, c.getLong(16), names))
            }
        }
    }

    private fun accountNames(database: SQLiteDatabase): Map<Long, String> =
        database.rawQuery("SELECT id,name FROM account", null).use { c ->
            buildMap { while (c.moveToNext()) put(c.getLong(0), c.getString(1)) }
        }

    private fun event(t: Txn, action: TxnAction, at: Long, names: Map<Long, String>) = TxnHistory(
        action, at, JSONObject().put("type", t.type.name).put("amount", t.amountCents)
            .put("category", t.categoryKey).put("merchant", t.merchant).put("note", t.note)
            .put("account", names[t.accountId].orEmpty()).put("toAccount", names[t.toAccountId].orEmpty())
            .put("ts", t.ts).put("channel", t.channel).put("source", t.source)
            .put("confidence", t.confidence.toDouble()).put("status", t.status)
    )

    private fun writeHistory(database: SQLiteDatabase, txnId: Long, history: TxnHistory) {
        database.insertOrThrow("txn_history", null, ContentValues().apply {
            put("txn_id", txnId); put("event_key", history.key); put("action", history.action.name)
            put("at", history.at); put("snapshot", history.snapshot.toString())
        })
    }

    fun history(txnId: Long): List<TxnHistory> = db().rawQuery(
        "SELECT event_key,action,at,snapshot FROM txn_history WHERE txn_id=? ORDER BY id",
        arrayOf(txnId.toString())
    ).use { c ->
        buildList {
            while (c.moveToNext()) add(TxnHistory(
                TxnAction.valueOf(c.getString(1)), c.getLong(2), JSONObject(c.getString(3)), c.getString(0)
            ))
        }
    }

    fun archivedTxns(limit: Int): List<Txn> = db().rawQuery(
        "SELECT $cols FROM txn WHERE status IN ('DELETED','IGNORED') ORDER BY " +
            "(SELECT MAX(id) FROM txn_history WHERE txn_id=txn.id) DESC LIMIT ?",
        arrayOf(limit.toString())
    ).use { c -> buildList { while (c.moveToNext()) add(cursorToTxn(c)) } }

    internal fun hasHistoryKey(key: String): Boolean = db().rawQuery(
        "SELECT 1 FROM txn_history WHERE event_key=?", arrayOf(key)
    ).use { it.moveToNext() }

    /**
     * @param typeFilter null 表示全部；传 EXPENSE 时同时包含「发红包」，传 INCOME 时包含「收红包」
     */
    fun txns(
        from: Long,
        to: Long,
        typeFilter: TxType? = null,
        query: String = "",
        includePending: Boolean = false
    ): List<Txn> {
        val sb = StringBuilder("SELECT $cols FROM txn WHERE ts>=? AND ts<?")
        val args = mutableListOf(from.toString(), to.toString())
        sb.append(if (includePending) " AND status IN ('BOOKED','PENDING')" else " AND status='BOOKED'")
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
        sb.append(" ORDER BY ts DESC, id DESC")
        val out = mutableListOf<Txn>()
        db().rawQuery(sb.toString(), args.toTypedArray()).use { c ->
            while (c.moveToNext()) out += cursorToTxn(c)
        }
        return out
    }

    fun recent(limit: Int = 6, includePending: Boolean = false): List<Txn> {
        val out = mutableListOf<Txn>()
        db().rawQuery(
            "SELECT $cols FROM txn " + (if (includePending) "WHERE status IN ('BOOKED','PENDING') " else "WHERE status='BOOKED' ") +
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

    private fun txnValues(t: Txn): ContentValues = ContentValues().apply {
        put("type", t.type.name); put("amount_cents", t.amountCents)
        put("category_key", t.categoryKey); put("account_id", t.accountId)
        if (t.toAccountId != null) put("to_account_id", t.toAccountId) else putNull("to_account_id")
        put("merchant", t.merchant); put("note", t.note); put("ts", t.ts)
        put("channel", t.channel); put("source", t.source); put("raw_text", t.rawText)
        put("confidence", t.confidence); put("status", t.status)
        put("ai_filled", if (t.aiFilled) 1 else 0)
        if (t.externalId != null) put("external_id", t.externalId) else putNull("external_id")
    }

    private fun insertWithHistory(t: Txn, past: List<TxnHistory>, action: TxnAction): Long {
        val d = db()
        val now = System.currentTimeMillis()
        val id = d.insertOrThrow("txn", null, txnValues(t).apply { put("created_at", now) })
        val events = past.ifEmpty { listOf(event(t, action, now, accountNames(d))) }
        events.forEach { writeHistory(d, id, it) }
        return id
    }

    fun insert(t: Txn): Long {
        val id = inTransaction {
            val savedId = insertWithHistory(t, emptyList(), TxnAction.CREATED)
            Renewals.next(t)?.let { upsertSubscription(it) }
            savedId
        }
        Store.bump()
        return id
    }

    private fun changeTxn(id: Long, action: TxnAction, transform: (Txn) -> Txn?): Boolean {
        val changed = inTransaction {
            val old = txn(id) ?: return@inTransaction false
            if (old.status == Txn.STATUS_DELETED || old.status == Txn.STATUS_IGNORED) return@inTransaction false
            val new = transform(old) ?: return@inTransaction false
            if (new == old) return@inTransaction false
            val d = db()
            d.update("txn", txnValues(new), "id=?", arrayOf(id.toString()))
            val recorded = when {
                action == TxnAction.EDITED && old.status == Txn.STATUS_PENDING && new.status == Txn.STATUS_BOOKED ->
                    if (new == old.copy(status = Txn.STATUS_BOOKED)) TxnAction.CONFIRMED else TxnAction.EDITED_CONFIRMED
                else -> action
            }
            writeHistory(d, id, event(new, recorded, System.currentTimeMillis(), accountNames(d)))
            if (old.status == Txn.STATUS_PENDING && new.status == Txn.STATUS_BOOKED) {
                Renewals.next(new)?.let { upsertSubscription(it) }
            }
            true
        }
        if (changed) Store.bump()
        return changed
    }

    fun update(t: Txn) {
        changeTxn(t.id, TxnAction.EDITED) { old ->
            t.copy(source = old.source, rawText = old.rawText, confidence = old.confidence,
                aiFilled = old.aiFilled, externalId = old.externalId)
        }
    }

    fun applyAi(original: Txn, enriched: Txn): Boolean = changeTxn(original.id, TxnAction.AI_FILLED) { current ->
        if (current == original && current.status == Txn.STATUS_PENDING) enriched else null
    }

    fun delete(id: Long) {
        changeTxn(id, TxnAction.DELETED) { it.copy(status = Txn.STATUS_DELETED) }
    }

    fun setStatus(id: Long, status: String) {
        val action = when (status) {
            Txn.STATUS_BOOKED -> TxnAction.CONFIRMED
            Txn.STATUS_IGNORED -> TxnAction.IGNORED
            else -> error("Unsupported status: $status")
        }
        changeTxn(id, action) { current ->
            if (status == Txn.STATUS_BOOKED && current.missingTransferAccount) return@changeTxn null
            if (current.status == Txn.STATUS_PENDING) current.copy(status = status) else null
        }
    }

    /**
     * 跨渠道去重：同金额、时间窗内的既有记录。
     * 只回看 [backMs]，向前仅容忍 [aheadMs]（通知与短信可能略有先后）。
     */
    fun findNearDuplicate(
        amountCents: Long, ts: Long, backMs: Long = 180_000L, aheadMs: Long = 20_000L,
        matches: (Txn) -> Boolean = { true }
    ): Txn? {
        db().rawQuery(
            "SELECT $cols FROM txn WHERE amount_cents=? AND status IN ('BOOKED','PENDING') AND ts BETWEEN ? AND ? " +
                "ORDER BY ABS(ts-?)",
            arrayOf(
                amountCents.toString(), (ts - backMs).toString(), (ts + aheadMs).toString(), ts.toString()
            )
        ).use { c ->
            while (c.moveToNext()) {
                val candidate = cursorToTxn(c)
                if (matches(candidate)) return candidate
            }
            return null
        }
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

    fun totalCount(): Int {
        db().rawQuery("SELECT COUNT(*) FROM txn WHERE status!='DELETED'", null).use { c ->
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
        return db().insertOrThrow("account", null, cv)
    }

    internal fun rawInsertTxn(t: Txn, history: List<TxnHistory>) {
        insertWithHistory(t, history, TxnAction.IMPORTED)
    }

    fun rawInsertSub(s: Subscription) {
        val cv = ContentValues().apply {
            put("name", s.name); put("amount_cents", s.amountCents); put("category_key", s.categoryKey)
            put("account_id", s.accountId); put("cycle_days", s.cycleDays)
            put("next_ts", s.nextTs); put("active", if (s.active) 1 else 0); put("note", s.note)
        }
        db().insertOrThrow("subscription", null, cv)
    }

    fun existsSimilar(ts: Long, amountCents: Long, merchant: String, type: String, channel: String): Boolean {
        db().rawQuery(
            "SELECT 1 FROM txn WHERE status!='DELETED' AND ts=? AND amount_cents=? AND merchant=? AND type=? AND channel=? LIMIT 1",
            arrayOf(ts.toString(), amountCents.toString(), merchant, type, channel)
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

    private fun upsertSubscription(next: Subscription) {
        val existing = subs().firstOrNull { it.name == next.name }
        if (existing == null) {
            rawInsertSub(next)
        } else {
            val cv = ContentValues().apply {
                put("amount_cents", next.amountCents)
                put("account_id", next.accountId)
                put("cycle_days", next.cycleDays)
                put("next_ts", next.nextTs)
            }
            // 新账单不改变用户手动暂停的状态。
            db().update("subscription", cv, "id=?", arrayOf(existing.id.toString()))
        }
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
        val names = accounts(includeArchived = true).associate { it.id to it.name }
        val sb = StringBuilder("时间,类型,金额,分类,商户,账户,渠道,来源,备注,原始文本,状态,转入账户\n")
        db().rawQuery(
            "SELECT ts,type,amount_cents,category_key,merchant,account_id,channel,source,note,raw_text,status,to_account_id " +
                "FROM txn WHERE status IN ('BOOKED','PENDING') ORDER BY ts", null
        ).use { c ->
            while (c.moveToNext()) {
                val acc = names[c.getLong(5)].orEmpty()
                val cat = Cats.byKey(c.getString(3)).name
                val row = listOf(
                    Fmt.fullDate(c.getLong(0)), TxType.of(c.getString(1)).label,
                    "%.2f".format(java.util.Locale.ROOT, c.getLong(2) / 100.0), cat,
                    c.getString(4), acc, Channel.of(c.getString(6)).label,
                    Source.of(c.getString(7)).label, c.getString(8), c.getString(9),
                    if (c.getString(10) == Txn.STATUS_BOOKED) "已入账" else "待确认",
                    if (c.isNull(11)) "" else names[c.getLong(11)].orEmpty()
                ).joinToString(",") { escapeCsv(it) }
                sb.append(row).append('\n')
            }
        }
        f.writeText(sb.toString(), Charsets.UTF_8)
        return f
    }

    private fun escapeCsv(s: String): String {
        val text = if (s.trimStart().firstOrNull() in setOf('=', '+', '-', '@')) "'$s" else s
        return if (text.any { it == ',' || it == '"' || it == '\n' || it == '\r' })
            "\"" + text.replace("\"", "\"\"") + "\"" else text
    }

    fun clearAll() {
        db().delete("txn", null, null)
        CaptureLog.clear()
        Store.bump()
    }

}
