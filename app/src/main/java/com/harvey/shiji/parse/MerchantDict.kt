package com.harvey.shiji.parse

/**
 * 商户 → 分类 词典。以「最长关键词优先」匹配，覆盖市面主流商户与场景。
 * 词典命中即可离线定分类；未命中则交给云端模型补全。
 */
object MerchantDict {

    data class Entry(val keyword: String, val cat: String, val merchant: String? = null)

    private fun e(k: String, c: String, m: String? = null) = Entry(k, c, m)

    val entries: List<Entry> = listOf(
        // 餐饮 / 咖啡饮品
        e("瑞幸", "drink", "瑞幸咖啡"), e("luckin", "drink", "瑞幸咖啡"),
        e("星巴克", "drink", "星巴克"), e("starbucks", "drink", "星巴克"),
        e("库迪", "drink", "库迪咖啡"), e("manner", "drink", "Manner Coffee"),
        e("m stand", "drink", "M Stand"), e("tims", "drink", "Tims 咖啡"),
        e("喜茶", "drink", "喜茶"), e("奈雪", "drink", "奈雪的茶"), e("茶百道", "drink", "茶百道"),
        e("古茗", "drink", "古茗"), e("霸王茶姬", "drink", "霸王茶姬"), e("蜜雪冰城", "drink", "蜜雪冰城"),
        e("茶颜悦色", "drink", "茶颜悦色"), e("咖啡", "drink"), e("奶茶", "drink"), e("茶饮", "drink"),
        e("美团外卖", "food", "美团外卖"), e("饿了么", "food", "饿了么"),
        e("麦当劳", "food", "麦当劳"), e("mcdonald", "food", "麦当劳"),
        e("肯德基", "food", "肯德基"), e("kfc", "food", "肯德基"),
        e("必胜客", "food", "必胜客"), e("汉堡王", "food", "汉堡王"), e("塔斯汀", "food", "塔斯汀"),
        e("海底捞", "food", "海底捞"), e("西贝", "food", "西贝莜面村"), e("老乡鸡", "food", "老乡鸡"),
        e("和府捞面", "food", "和府捞面"), e("真功夫", "food", "真功夫"), e("沙县", "food", "沙县小吃"),
        e("兰州拉面", "food", "兰州拉面"), e("南城香", "food", "南城香"), e("呷哺", "food", "呷哺呷哺"),
        e("外婆家", "food", "外婆家"), e("太二", "food", "太二酸菜鱼"), e("乡村基", "food", "乡村基"),
        e("吉野家", "food", "吉野家"), e("subway", "food", "Subway"), e("赛百味", "food", "Subway"),
        e("烧烤", "food"), e("火锅", "food"), e("面馆", "food"), e("小吃", "food"), e("餐厅", "food"),
        e("饭店", "food"), e("食堂", "food"), e("餐饮", "food"), e("早餐", "food"), e("盖饭", "food"),
        // 日用 / 生鲜
        e("盒马", "grocery", "盒马鲜生"), e("叮咚买菜", "grocery", "叮咚买菜"),
        e("每日优鲜", "grocery", "每日优鲜"), e("钱大妈", "grocery", "钱大妈"),
        e("山姆", "grocery", "山姆会员店"), e("沃尔玛", "grocery", "沃尔玛"),
        e("家乐福", "grocery", "家乐福"), e("永辉", "grocery", "永辉超市"),
        e("大润发", "grocery", "大润发"), e("华润万家", "grocery", "华润万家"),
        e("物美", "grocery", "物美"), e("超市", "grocery"), e("生鲜", "grocery"),
        e("菜市场", "grocery"), e("便利店", "grocery"), e("全家", "grocery", "全家便利店"),
        e("罗森", "grocery", "罗森"), e("便利蜂", "grocery", "便利蜂"), e("7-11", "grocery", "7-ELEVEN"),
        e("美宜佳", "grocery", "美宜佳"), e("名创优品", "grocery", "名创优品"),
        e("日用", "grocery"), e("百货", "grocery"), e("洗护", "grocery"),
        // 交通
        e("滴滴", "transport", "滴滴出行"), e("高德打车", "transport", "高德打车"),
        e("曹操出行", "transport", "曹操出行"), e("t3出行", "transport", "T3 出行"),
        e("花小猪", "transport", "花小猪"), e("首汽约车", "transport", "首汽约车"),
        e("地铁", "transport", "地铁"), e("公交", "transport", "公交"),
        e("12306", "transport", "铁路 12306"), e("高铁", "transport", "高铁"),
        e("出租车", "transport"), e("网约车", "transport"), e("停车", "transport"),
        e("哈啰", "transport", "哈啰单车"), e("青桔", "transport", "青桔单车"),
        e("美团单车", "transport", "美团单车"), e("共享单车", "transport"),
        e("加油", "transport", "加油"), e("中国石化", "transport", "中国石化"),
        e("中国石油", "transport", "中国石油"), e("壳牌", "transport", "壳牌"),
        e("充电桩", "transport", "充电桩"), e("特来电", "transport", "特来电"),
        e("高速", "transport", "高速通行"), e("etc", "transport", "ETC"),
        // 购物 / 电商
        e("淘宝", "shopping", "淘宝"), e("天猫", "shopping", "天猫"),
        e("京东", "shopping", "京东"), e("拼多多", "shopping", "拼多多"),
        e("唯品会", "shopping", "唯品会"), e("苏宁", "shopping", "苏宁易购"),
        e("得物", "shopping", "得物"), e("小红书", "shopping", "小红书"),
        e("抖音商城", "shopping", "抖音商城"), e("闲鱼", "shopping", "闲鱼"),
        e("1688", "shopping", "1688"), e("购物", "shopping"), e("商城", "shopping"),
        // 服饰 / 美妆
        e("优衣库", "clothing", "优衣库"), e("uniqlo", "clothing", "优衣库"),
        e("zara", "clothing", "ZARA"), e("无印良品", "clothing", "MUJI"),
        e("muji", "clothing", "MUJI"), e("迪卡侬", "clothing", "迪卡侬"),
        e("耐克", "clothing", "Nike"), e("nike", "clothing", "Nike"),
        e("阿迪达斯", "clothing", "adidas"), e("adidas", "clothing", "adidas"),
        e("李宁", "clothing", "李宁"), e("安踏", "clothing", "安踏"),
        e("服饰", "clothing"), e("服装", "clothing"), e("内衣", "clothing"), e("球鞋", "clothing"),
        e("丝芙兰", "beauty", "丝芙兰"), e("屈臣氏", "beauty", "屈臣氏"),
        e("化妆品", "beauty"), e("美妆", "beauty"), e("理发", "beauty"),
        e("美容", "beauty"), e("美甲", "beauty"), e("spa", "beauty"),
        // 数码
        e("apple store", "digital", "Apple Store"), e("app store", "sub", "App Store"),
        e("苹果", "digital", "Apple"), e("华为", "digital", "华为"),
        e("小米", "digital", "小米"), e("oppo", "digital", "OPPO"), e("vivo", "digital", "vivo"),
        e("联想", "digital", "联想"), e("戴尔", "digital", "Dell"), e("索尼", "digital", "索尼"),
        e("数码", "digital"), e("电脑", "digital"), e("耳机", "digital"), e("显示器", "digital"),
        // 娱乐 / 订阅
        e("网易云音乐", "sub", "网易云音乐"), e("qq音乐", "sub", "QQ 音乐"),
        e("爱奇艺", "sub", "爱奇艺"), e("腾讯视频", "sub", "腾讯视频"),
        e("优酷", "sub", "优酷"), e("bilibili", "sub", "哔哩哔哩"), e("哔哩哔哩", "sub", "哔哩哔哩"),
        e("spotify", "sub", "Spotify"), e("netflix", "sub", "Netflix"),
        e("icloud", "sub", "iCloud+"), e("百度网盘", "sub", "百度网盘"),
        e("wps", "sub", "WPS 会员"), e("chatgpt", "sub", "ChatGPT Plus"),
        e("openai", "sub", "OpenAI"), e("claude", "sub", "Claude Pro"),
        e("连续包月", "sub"), e("自动续费", "sub"), e("会员", "sub"),
        e("电影", "entertain", "电影票"), e("万达影城", "entertain", "万达影城"),
        e("cgv", "entertain", "CGV"), e("猫眼", "entertain", "猫眼电影"),
        e("淘票票", "entertain", "淘票票"), e("steam", "entertain", "Steam"),
        e("剧本杀", "entertain"), e("ktv", "entertain"), e("livehouse", "entertain"),
        e("演唱会", "entertain"), e("游戏", "entertain"), e("网吧", "entertain"),
        // 旅行
        e("携程", "travel", "携程旅行"), e("飞猪", "travel", "飞猪"),
        e("去哪儿", "travel", "去哪儿"), e("同程", "travel", "同程旅行"),
        e("airbnb", "travel", "Airbnb"), e("酒店", "travel"), e("民宿", "travel"),
        e("机票", "travel"), e("景区", "travel"), e("门票", "travel"),
        // 运动 / 宠物 / 医疗
        e("乐刻", "sport", "乐刻健身"), e("超级猩猩", "sport", "超级猩猩"),
        e("keep", "sport", "Keep"), e("健身", "sport"), e("瑜伽", "sport"),
        e("游泳", "sport"), e("羽毛球", "sport"), e("球场", "sport"),
        e("宠物医院", "pet", "宠物医院"), e("宠物", "pet"), e("猫粮", "pet"), e("狗粮", "pet"),
        e("医院", "medical"), e("药店", "medical"), e("大药房", "medical"),
        e("诊所", "medical"), e("口腔", "medical"), e("牙科", "medical"),
        e("体检", "medical"), e("挂号", "medical"), e("医药", "medical"),
        // 学习
        e("得到", "study", "得到"), e("极客时间", "study", "极客时间"),
        e("网易云课堂", "study", "网易云课堂"), e("慕课", "study", "中国大学 MOOC"),
        e("课程", "study"), e("培训", "study"), e("学费", "study"),
        e("书店", "study"), e("当当", "study", "当当"), e("图书", "study"), e("报名费", "study"),
        // 住房 / 水电 / 通讯
        e("房租", "housing", "房租"), e("租金", "housing", "房租"), e("房东", "housing", "房租"),
        e("物业", "housing", "物业费"), e("中介", "housing", "中介费"), e("公寓", "housing"),
        e("电费", "utility", "电费"), e("水费", "utility", "水费"), e("燃气", "utility", "燃气费"),
        e("国家电网", "utility", "国家电网"), e("供电", "utility", "电费"),
        e("自来水", "utility", "水费"), e("供暖", "utility", "供暖费"),
        e("中国移动", "telecom", "中国移动"), e("中国联通", "telecom", "中国联通"),
        e("中国电信", "telecom", "中国电信"), e("话费", "telecom", "话费充值"),
        e("流量", "telecom", "流量包"), e("宽带", "telecom", "宽带"),
        // 人情 / 汽车 / 办公 / 费用
        e("份子钱", "social", "份子钱"), e("随礼", "social", "随礼"), e("礼金", "social", "礼金"),
        e("礼物", "social", "礼物"), e("花店", "social", "花店"),
        e("洗车", "car", "洗车"), e("保养", "car", "汽车保养"), e("车险", "car", "车险"),
        e("违章", "car", "违章罚款"), e("年检", "car", "年检"),
        e("打印", "office", "打印"), e("文具", "office", "文具"), e("办公", "office"),
        e("钉钉", "office", "钉钉"), e("飞书", "office", "飞书"), e("云服务器", "office", "云服务器"),
        e("阿里云", "office", "阿里云"), e("腾讯云", "office", "腾讯云"),
        e("手续费", "fee", "手续费"), e("服务费", "fee", "服务费"), e("年费", "fee", "年费"),
        e("短信费", "fee", "短信费"),
        // 收入词
        e("工资", "salary", "工资"), e("薪资", "salary", "工资"), e("代发", "salary", "工资代发"),
        e("奖金", "bonus", "奖金"), e("绩效", "bonus", "绩效奖金"), e("年终奖", "bonus", "年终奖"),
        e("报销", "reimburse", "报销"), e("退款", "refund", "退款"),
        e("收益", "invest", "投资收益"), e("分红", "invest", "分红"), e("利息", "interest", "利息"),
        e("兼职", "parttime", "兼职收入"), e("稿费", "parttime", "稿费"), e("佣金", "parttime", "佣金"),
        e("红包", "redpacket", "红包")
    ).sortedByDescending { it.keyword.length }

    fun match(text: String): Entry? {
        val lower = text.lowercase()
        return entries.firstOrNull { lower.contains(it.keyword.lowercase()) }
    }
}

/** 渠道包名映射。 */
object ChannelMap {
    fun ofPackage(pkg: String?): com.harvey.shiji.data.Channel? {
        if (pkg == null) return null
        val p = pkg.lowercase()
        return when {
            ScreenGate.isBank(pkg) -> com.harvey.shiji.data.Channel.BANK
            p == "com.tencent.mm" -> com.harvey.shiji.data.Channel.WECHAT
            p.contains("alipay") -> com.harvey.shiji.data.Channel.ALIPAY
            p.contains("unionpay") || p.contains("95516") -> com.harvey.shiji.data.Channel.UNIONPAY
            p.contains("jingdong") || p.contains("jd.jm") -> com.harvey.shiji.data.Channel.JD
            p.contains("meituan") || p.contains("dianping") -> com.harvey.shiji.data.Channel.MEITUAN
            p.contains("taobao") || p.contains("tmall") || p.contains("alibaba") -> com.harvey.shiji.data.Channel.TAOBAO
            p.contains("pinduoduo") || p.contains("xunmeng") -> com.harvey.shiji.data.Channel.PDD
            p.contains("didi") || p.contains("sdu.didi") -> com.harvey.shiji.data.Channel.DIDI
            p.contains("aweme") || p.contains("douyin") -> com.harvey.shiji.data.Channel.DOUYIN
            p.contains("apple") -> com.harvey.shiji.data.Channel.APPLE
            p.contains("wechat") || p.contains("wework") -> com.harvey.shiji.data.Channel.WECHAT
            p.contains("icbc") || p.contains("cmb") || p.contains("ccb") || p.contains("boc") ||
                p.contains("abc") || p.contains("bankcomm") || p.contains("spdb") ||
                p.contains("cib") || p.contains("cmbc") || p.contains("pingan") ||
                p.contains("citics") || p.contains("bank") -> com.harvey.shiji.data.Channel.BANK
            else -> null
        }
    }
}
