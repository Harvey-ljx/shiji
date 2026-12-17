package com.harvey.shiji.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/** 交易方向由 [TxType.isExpenseSide] 和 [TxType.isIncomeSide] 确定。 */
enum class TxType(val label: String) {
    EXPENSE("支出"),
    INCOME("收入"),
    TRANSFER("转账"),
    REFUND("退款"),
    RED_PACKET_IN("收红包"),
    RED_PACKET_OUT("发红包"),
    REPAYMENT("还款"),
    ADJUST("余额调整");

    val isExpenseSide: Boolean
        get() = this == EXPENSE || this == RED_PACKET_OUT

    val isIncomeSide: Boolean
        get() = this == INCOME || this == RED_PACKET_IN || this == REFUND

    companion object {
        fun of(key: String?): TxType = entries.firstOrNull { it.name == key } ?: EXPENSE
    }
}

enum class CatKind { EXPENSE, INCOME }

data class Cat(
    val key: String,
    val name: String,
    val glyph: String,
    val color: Long,
    val kind: CatKind,
    val group: String = ""
) {
    val isIncome: Boolean get() = kind == CatKind.INCOME
}

/** 内置分类表：单字字形 + 品牌色，保证任意尺寸下的视觉一致性。 */
object Cats {
    val expense = listOf(
        Cat("food", "餐饮", "餐", 0xFFE07B3C, CatKind.EXPENSE, "日常"),
        Cat("drink", "咖啡饮品", "饮", 0xFFA9724C, CatKind.EXPENSE, "日常"),
        Cat("grocery", "日用百货", "日", 0xFF5E86D8, CatKind.EXPENSE, "日常"),
        Cat("transport", "交通出行", "行", 0xFF3A8FC4, CatKind.EXPENSE, "日常"),
        Cat("shopping", "购物", "购", 0xFFCB6E9B, CatKind.EXPENSE, "消费"),
        Cat("clothing", "服饰", "衣", 0xFF9B7BCB, CatKind.EXPENSE, "消费"),
        Cat("digital", "数码电器", "数", 0xFF4A6FC4, CatKind.EXPENSE, "消费"),
        Cat("beauty", "美容护理", "美", 0xFFCE7099, CatKind.EXPENSE, "消费"),
        Cat("entertain", "娱乐", "娱", 0xFFD2A030, CatKind.EXPENSE, "生活"),
        Cat("travel", "旅行", "旅", 0xFF2F9E96, CatKind.EXPENSE, "生活"),
        Cat("sport", "运动健身", "健", 0xFF35996F, CatKind.EXPENSE, "生活"),
        Cat("pet", "宠物", "宠", 0xFFB98A50, CatKind.EXPENSE, "生活"),
        Cat("medical", "医疗健康", "医", 0xFF48A175, CatKind.EXPENSE, "生活"),
        Cat("study", "学习教育", "学", 0xFF6E82D2, CatKind.EXPENSE, "生活"),
        Cat("housing", "住房", "房", 0xFF8A7A6A, CatKind.EXPENSE, "固定"),
        Cat("utility", "水电燃气", "水", 0xFF4C9CB0, CatKind.EXPENSE, "固定"),
        Cat("telecom", "通讯", "信", 0xFF6A7986, CatKind.EXPENSE, "固定"),
        Cat("sub", "订阅服务", "订", 0xFF8E6BC0, CatKind.EXPENSE, "固定"),
        Cat("social", "人情往来", "礼", 0xFFCB6353, CatKind.EXPENSE, "人情"),
        Cat("car", "汽车养护", "车", 0xFF567A96, CatKind.EXPENSE, "出行"),
        Cat("office", "办公", "办", 0xFF6D87A4, CatKind.EXPENSE, "其他"),
        Cat("fee", "手续费", "费", 0xFF939CA6, CatKind.EXPENSE, "其他"),
        Cat("other", "其他支出", "他", 0xFF97A29C, CatKind.EXPENSE, "其他")
    )

    val income = listOf(
        Cat("salary", "工资", "薪", 0xFF2E8B62, CatKind.INCOME, "工作"),
        Cat("bonus", "奖金", "奖", 0xFF3C9B6E, CatKind.INCOME, "工作"),
        Cat("parttime", "兼职外快", "兼", 0xFF5E86D8, CatKind.INCOME, "工作"),
        Cat("invest", "投资收益", "投", 0xFFB08A44, CatKind.INCOME, "理财"),
        Cat("interest", "利息", "息", 0xFFC0A15C, CatKind.INCOME, "理财"),
        Cat("refund", "退款", "退", 0xFF4C9CB0, CatKind.INCOME, "其他"),
        Cat("redpacket", "红包", "红", 0xFFC2452F, CatKind.INCOME, "其他"),
        Cat("reimburse", "报销", "销", 0xFF6E82D2, CatKind.INCOME, "其他"),
        Cat("gift", "礼金", "礼", 0xFFCB6353, CatKind.INCOME, "其他"),
        Cat("other_in", "其他收入", "他", 0xFF97A29C, CatKind.INCOME, "其他")
    )

    private val all = (expense + income).associateBy { it.key }

    fun byKey(key: String?): Cat = all[key] ?: all["other"]!!
    fun of(key: String?, kind: CatKind): Cat =
        (if (key != null) all[key] else null)?.takeIf { it.kind == kind }
            ?: if (kind == CatKind.INCOME) all["other_in"]!! else all["other"]!!

    fun forKind(kind: CatKind): List<Cat> = if (kind == CatKind.INCOME) income else expense
}

/** 渠道：用于展示彩色角标与去重判定。 */
enum class Channel(val label: String, val glyph: String, val color: Long, val dark: Boolean = false) {
    WECHAT("微信", "微", 0xFF07A65A),
    ALIPAY("支付宝", "支", 0xFF1677FF),
    BANK("银行", "银", 0xFF2F5C8F),
    UNIONPAY("云闪付", "云", 0xFFD93A31),
    JD("京东", "东", 0xFFC8202A),
    MEITUAN("美团", "美", 0xFFFFB400, true),
    TAOBAO("淘宝", "淘", 0xFFFF5000),
    PDD("拼多多", "拼", 0xFFD8342A),
    DIDI("滴滴", "滴", 0xFFFF7F41),
    DOUYIN("抖音", "抖", 0xFF1D1E20),
    APPLE("Apple", "A", 0xFF3A3A3C),
    CASH("现金", "现", 0xFF6C8A5E),
    SUBSCRIPTION("自动扣款", "订", 0xFF8E6BC0),
    OTHER("其他", "他", 0xFF8A9691);

    companion object {
        fun of(key: String?): Channel = entries.firstOrNull { it.name == key } ?: OTHER
    }
}

enum class Source(val label: String, val glyph: String) {
    NOTIFICATION("通知", "通"),
    SCREEN("识屏", "屏"),
    OCR("本机识图", "图"),
    SMS("短信", "短"),
    SHARE("分享", "享"),
    MANUAL("手动", "手"),
    AI("AI 补全", "AI"),
    IMPORT("导入", "入"),
    SEED("示例", "示");

    val isScreen: Boolean get() = this == SCREEN || this == OCR

    companion object {
        fun of(key: String?): Source = entries.firstOrNull { it.name == key } ?: MANUAL
    }
}

enum class AccType(val label: String, val isCredit: Boolean, val glyph: String) {
    CASH("现金", false, "现"),
    WECHAT("微信零钱", false, "微"),
    ALIPAY("支付宝余额", false, "支"),
    DEBIT("储蓄卡", false, "储"),
    CREDIT("信用卡", true, "信"),
    HUABEI("花呗", true, "花"),
    BAITIAO("白条", true, "白"),
    TRANSIT("交通卡", false, "交"),
    INVEST("投资账户", false, "投"),
    OTHER("其他", false, "他");

    companion object {
        fun of(key: String?): AccType = entries.firstOrNull { it.name == key } ?: OTHER
    }
}

data class Account(
    val id: Long = 0,
    val name: String,
    val type: AccType,
    val openingCents: Long = 0,
    val limitCents: Long = 0,
    val color: Long = 0xFF0F5C4C,
    val sort: Int = 0,
    val archived: Boolean = false
)

data class Txn(
    val id: Long = 0,
    val type: TxType = TxType.EXPENSE,
    val amountCents: Long = 0,
    val categoryKey: String = "other",
    val accountId: Long = 0,
    val toAccountId: Long? = null,
    val merchant: String = "",
    val note: String = "",
    val ts: Long = System.currentTimeMillis(),
    val channel: String = Channel.OTHER.name,
    val source: String = Source.MANUAL.name,
    val rawText: String = "",
    val confidence: Float = 1f,
    val status: String = STATUS_BOOKED,
    val aiFilled: Boolean = false,
    val externalId: String? = null
) {
    fun countsToward(kind: CatKind): Boolean = status == STATUS_BOOKED && when (kind) {
        CatKind.EXPENSE -> type.isExpenseSide
        CatKind.INCOME -> type.isIncomeSide
    }

    val movementLabel: String? get() = when (type) {
        TxType.REPAYMENT -> "信用卡还款"
        TxType.TRANSFER -> "账户互转"
        else -> null
    }

    fun accountLabel(accounts: Map<Long, Account>): String {
        val from = accounts[accountId]?.name.orEmpty()
        if (movementLabel == null) return from
        val to = toAccountId?.let { accounts[it]?.name }.orEmpty()
        return listOf(from, to).filter { it.isNotBlank() }.joinToString(" → ")
    }

    val missingTransferAccount: Boolean get() =
        (type == TxType.TRANSFER || type == TxType.REPAYMENT) &&
            (accountId <= 0 || toAccountId == null || toAccountId <= 0 || toAccountId == accountId)

    companion object {
        const val STATUS_BOOKED = "BOOKED"
        const val STATUS_PENDING = "PENDING"
        const val STATUS_IGNORED = "IGNORED"
        const val STATUS_DELETED = "DELETED"
    }
}

data class Subscription(
    val id: Long = 0,
    val name: String,
    val amountCents: Long,
    val categoryKey: String = "sub",
    val accountId: Long = 0,
    val cycleDays: Int = 30,
    val nextTs: Long,
    val active: Boolean = true,
    val note: String = ""
)

/** 只推算本地跟踪日期，不操作商户侧的扣款协议。 */
object Renewals {
    private val pattern = Regex("""自动续费|连续包[月季年]|订阅|(?<!手)续费|会员包[月季年]|包年服务""")
    fun matches(text: String): Boolean = pattern.containsMatchIn(text)

    fun next(txn: Txn): Subscription? {
        if (txn.status != Txn.STATUS_BOOKED || txn.type != TxType.EXPENSE ||
            txn.merchant.isBlank() || !matches(txn.rawText)) return null
        val months = when {
            Regex("包年|年费|年度|按年|每年").containsMatchIn(txn.rawText) -> 12L
            Regex("包季|季费|季度|按季|每季").containsMatchIn(txn.rawText) -> 3L
            else -> 1L
        }
        val now = java.time.Instant.ofEpochMilli(txn.ts).atZone(java.time.ZoneId.systemDefault())
        val due = now.plusMonths(months)
        return Subscription(
            name = txn.merchant, amountCents = txn.amountCents, accountId = txn.accountId,
            cycleDays = (due.toLocalDate().toEpochDay() - now.toLocalDate().toEpochDay()).toInt(),
            nextTs = due.toInstant().toEpochMilli()
        )
    }
}

/** 全局刷新信号：任何写入后 bump()，界面以它作为查询 key。 */
object Store {
    var revision by mutableIntStateOf(0)
        private set

    fun bump() {
        revision += 1
    }
}
