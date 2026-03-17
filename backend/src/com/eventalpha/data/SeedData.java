package com.eventalpha.data;

import com.eventalpha.model.CalendarItem;
import com.eventalpha.model.Direction;
import com.eventalpha.model.EventCategory;
import com.eventalpha.model.EventSignal;
import com.eventalpha.model.Market;
import com.eventalpha.model.ScoreBreakdown;
import com.eventalpha.model.StrategyTemplate;
import com.eventalpha.model.WatchlistItem;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class SeedData {
    private SeedData() {
    }

    public static List<EventSignal> eventSignals() {
        return List.of(
                new EventSignal(
                        "us-13d-apex",
                        Market.US,
                        "ARHX",
                        "Apex Robotics Holdings",
                        "13D 激进股东建仓",
                        EventCategory.SHAREHOLDER,
                        Instant.parse("2026-03-17T00:18:00Z"),
                        "SEC EDGAR",
                        "https://www.sec.gov/edgar/search/",
                        "一家事件驱动基金披露持股 7.8%，并提出董事会席位与资产处置建议，短期会显著抬升市场对战略替代方案的预期。",
                        Direction.POSITIVE,
                        0.88,
                        List.of("流动性中等", "后续谈判不确定"),
                        true,
                        "1-3 个交易日",
                        "T+0 ~ T+3",
                        List.of("跟踪", "配对", "等待董事会回应"),
                        new ScoreBreakdown(78, 86, 74, 82, 71, 60, 77),
                        63,
                        41,
                        6.2,
                        -4.3,
                        List.of(
                                Map.of("time", "披露后 5 分钟", "label", "进入高优先级队列"),
                                Map.of("time", "T+1", "label", "跟踪董事会回应与媒体跟进"),
                                Map.of("time", "T+3", "label", "评估是否出现战略替代方案")
                        ),
                        List.of(
                                Map.of("title", "激进股东推动分拆", "impact", "T+3 平均 +5.6%"),
                                Map.of("title", "董事会拒绝提案", "impact", "1 周回撤 -3.1%")
                        ),
                        Map.of(
                                "zh", "激进股东建仓",
                                "en", "Activist 13D stake build",
                                "ja", "アクティビスト大量保有"
                        )
                ),
                new EventSignal(
                        "us-8k-guidance",
                        Market.US,
                        "NQST",
                        "NorthQuest Systems",
                        "8-K 上调全年指引",
                        EventCategory.EARNINGS,
                        Instant.parse("2026-03-16T22:42:00Z"),
                        "SEC EDGAR",
                        "https://www.sec.gov/edgar/search/",
                        "公司在 8-K 中同步上修收入与利润率指引，并披露新产品订单提前确认，属于标准化且方向清晰的利多催化。",
                        Direction.POSITIVE,
                        0.93,
                        List.of("高波动开盘", "需确认 conference call 细节"),
                        false,
                        "分钟级到当日",
                        "T+0 ~ T+1",
                        List.of("可立即跟踪", "等待电话会确认"),
                        new ScoreBreakdown(88, 94, 90, 91, 80, 66, 82),
                        71,
                        58,
                        4.9,
                        -2.7,
                        List.of(
                                Map.of("time", "盘前", "label", "监控首小时缺口是否扩散"),
                                Map.of("time", "电话会", "label", "验证订单提前确认是否一次性"),
                                Map.of("time", "收盘前", "label", "评估是否进入二次趋势")
                        ),
                        List.of(
                                Map.of("title", "上调指引且订单超预期", "impact", "T+1 平均 +4.1%"),
                                Map.of("title", "仅一次性确认收入", "impact", "两日后回吐约 40%")
                        ),
                        Map.of(
                                "zh", "上调全年指引",
                                "en", "Raised full-year guidance",
                                "ja", "通期ガイダンス引き上げ"
                        )
                ),
                new EventSignal(
                        "jp-buyback-hinode",
                        Market.JP,
                        "6509",
                        "Hinode Precision",
                        "回购并注销股份",
                        EventCategory.BUYBACK,
                        Instant.parse("2026-03-17T02:05:00Z"),
                        "JPX TDnet",
                        "https://www.jpx.co.jp/english/listing/disclosure/index.html",
                        "公司公告最高 8% 股本回购并计划注销，配合 ROE 提升目标，属于日本市场最容易标准化评分的资本效率事件。",
                        Direction.POSITIVE,
                        0.91,
                        List.of("需确认执行节奏", "回购价格区间未明"),
                        false,
                        "当日到两周",
                        "T+0 ~ T+10",
                        List.of("低吸", "跟踪资本效率主题"),
                        new ScoreBreakdown(84, 81, 88, 89, 77, 70, 85),
                        68,
                        73,
                        5.4,
                        -3.5,
                        List.of(
                                Map.of("time", "公告当日", "label", "确认董事会授权细节"),
                                Map.of("time", "1 周内", "label", "跟踪实际回购执行比例"),
                                Map.of("time", "月度", "label", "观察注销完成后的估值重定价")
                        ),
                        List.of(
                                Map.of("title", "回购+注销+治理改善", "impact", "T+5 平均 +6.7%"),
                                Map.of("title", "仅宣布未执行", "impact", "三周后超额收益接近 0")
                        ),
                        Map.of(
                                "zh", "回购并注销股份",
                                "en", "Share buyback with cancellation",
                                "ja", "自己株式取得・消却"
                        )
                ),
                new EventSignal(
                        "jp-dividend-sakura",
                        Market.JP,
                        "3924",
                        "Sakura Cloud Tech",
                        "上修利润指引并追加特别分红",
                        EventCategory.DIVIDEND,
                        Instant.parse("2026-03-17T03:12:00Z"),
                        "JPX TDnet",
                        "https://www.jpx.co.jp/english/listing/disclosure/index.html",
                        "在利润指引上调的同时追加特别分红，事件确定性高，但需要观察市场是否已经提前计价到股东回报改善。",
                        Direction.POSITIVE,
                        0.87,
                        List.of("题材拥挤度偏高"),
                        false,
                        "当日到一周",
                        "T+0 ~ T+5",
                        List.of("跟踪", "等待开盘后成交结构"),
                        new ScoreBreakdown(76, 79, 89, 86, 73, 57, 78),
                        65,
                        49,
                        4.1,
                        -2.9,
                        List.of(
                                Map.of("time", "开盘前", "label", "复核特别分红除权时间"),
                                Map.of("time", "当日", "label", "观察机构席位是否持续净买入"),
                                Map.of("time", "T+5", "label", "评估利好兑现速度")
                        ),
                        List.of(
                                Map.of("title", "上调指引+特别分红", "impact", "T+3 平均 +3.8%"),
                                Map.of("title", "高股息题材过度拥挤", "impact", "追高后回撤 -4.0%")
                        ),
                        Map.of(
                                "zh", "上修利润并追加特别分红",
                                "en", "Guidance raise with special dividend",
                                "ja", "業績上方修正・特別配当"
                        )
                ),
                new EventSignal(
                        "cn-cb-redemption",
                        Market.CN,
                        "113921",
                        "恒星电力",
                        "可转债强赎触发",
                        EventCategory.FUNDRAISING,
                        Instant.parse("2026-03-17T01:00:00Z"),
                        "巨潮资讯",
                        "http://www.cninfo.com.cn/",
                        "公司公告可转债进入强赎倒计时，短线交易价值更多取决于转股溢价率与正股波动，适合规则驱动提醒，不适合机械追价。",
                        Direction.NEUTRAL,
                        0.84,
                        List.of("条款复杂", "强赎前抢转股波动大"),
                        true,
                        "数日到两周",
                        "T+1 ~ T+10",
                        List.of("观察", "规则提醒", "跟踪溢价率"),
                        new ScoreBreakdown(72, 68, 83, 63, 79, 58, 66),
                        59,
                        112,
                        2.6,
                        -4.9,
                        List.of(
                                Map.of("time", "公告日", "label", "推送强赎倒计时"),
                                Map.of("time", "触发后 3 日", "label", "观察转股比例变化"),
                                Map.of("time", "赎回登记日前", "label", "提醒持有人风险")
                        ),
                        List.of(
                                Map.of("title", "强赎触发且溢价率高", "impact", "债券端回撤风险增大"),
                                Map.of("title", "正股趋势延续", "impact", "正股 T+5 平均 +2.4%")
                        ),
                        Map.of(
                                "zh", "可转债强赎触发",
                                "en", "Mandatory redemption triggered",
                                "ja", "転換社債の強制償還トリガー"
                        )
                ),
                new EventSignal(
                        "cn-reorg-orbit",
                        Market.CN,
                        "300778",
                        "轨道智造",
                        "重大资产重组预案",
                        EventCategory.M_AND_A,
                        Instant.parse("2026-03-16T12:15:00Z"),
                        "深交所公告",
                        "https://www.szse.cn/disclosure/listed/",
                        "公司披露资产注入预案，拟并入高毛利自动化资产，若后续审核顺利，存在估值体系切换预期，但审批链条长。",
                        Direction.POSITIVE,
                        0.81,
                        List.of("监管审核周期长", "停牌后复牌波动大"),
                        true,
                        "数周",
                        "复牌后 ~ 审核节点",
                        List.of("观察", "等确认", "复牌后低吸"),
                        new ScoreBreakdown(68, 60, 71, 78, 74, 52, 80),
                        57,
                        36,
                        7.8,
                        -8.6,
                        List.of(
                                Map.of("time", "预案公告", "label", "标记审批链条与问询节点"),
                                Map.of("time", "交易所问询", "label", "解析估值与业绩承诺"),
                                Map.of("time", "股东大会", "label", "确认推进概率")
                        ),
                        List.of(
                                Map.of("title", "高毛利资产注入", "impact", "T+5 平均 +8.2%"),
                                Map.of("title", "问询后估值下修", "impact", "阶段性回撤 -11.0%")
                        ),
                        Map.of(
                                "zh", "重大资产重组预案",
                                "en", "Major asset restructuring proposal",
                                "ja", "重大資産再編案"
                        )
                ),
                new EventSignal(
                        "cn-abnormal-yunwei",
                        Market.CN,
                        "002941",
                        "云维新材",
                        "异常波动与风险提示",
                        EventCategory.SUSPENSION,
                        Instant.parse("2026-03-17T00:35:00Z"),
                        "深交所公告",
                        "https://www.szse.cn/disclosure/listed/",
                        "公司连续涨停后发布异动公告，未发现未披露重大事项。该类事件更多是风险降温信号，适合纳入回避与监控清单。",
                        Direction.NEGATIVE,
                        0.90,
                        List.of("换手极高", "情绪退潮风险"),
                        false,
                        "次日到一周",
                        "T+1 ~ T+3",
                        List.of("回避", "观察监管升级"),
                        new ScoreBreakdown(70, 75, 85, 88, 76, 48, 42),
                        72,
                        95,
                        -3.7,
                        -9.4,
                        List.of(
                                Map.of("time", "公告后", "label", "降低优先级并推送风控"),
                                Map.of("time", "T+1", "label", "观察是否继续异动或停牌核查"),
                                Map.of("time", "T+3", "label", "评估情绪退潮是否完成")
                        ),
                        List.of(
                                Map.of("title", "异动公告后继续涨停", "impact", "占比低于 20%"),
                                Map.of("title", "异动公告后回撤", "impact", "T+3 平均 -6.4%")
                        ),
                        Map.of(
                                "zh", "异常波动风险提示",
                                "en", "Abnormal volatility risk notice",
                                "ja", "異常値動きリスク開示"
                        )
                ),
                new EventSignal(
                        "hk-priv-jadelink",
                        Market.HK,
                        "1887.HK",
                        "JadeLink Retail",
                        "私有化要约",
                        EventCategory.M_AND_A,
                        Instant.parse("2026-03-17T00:55:00Z"),
                        "HKEXnews",
                        "https://www1.hkexnews.hk/",
                        "控股股东提出私有化现金要约，较停牌前溢价 28%。该类事件适合事件套利框架，但需重点核查融资安排与小股东门槛。",
                        Direction.POSITIVE,
                        0.92,
                        List.of("需核查法院会议门槛", "融资安排待确认"),
                        true,
                        "一周到数月",
                        "复牌后 ~ 股东会",
                        List.of("跟踪", "配对", "等待文件确认"),
                        new ScoreBreakdown(82, 73, 87, 92, 84, 67, 79),
                        69,
                        52,
                        9.3,
                        -3.8,
                        List.of(
                                Map.of("time", "要约公告", "label", "确认现金来源与先决条件"),
                                Map.of("time", "综合文件", "label", "判断完成概率"),
                                Map.of("time", "法院会议", "label", "跟踪小股东通过率")
                        ),
                        List.of(
                                Map.of("title", "现金私有化且溢价>25%", "impact", "价差收敛速度较快"),
                                Map.of("title", "附条件融资未落实", "impact", "失败时回撤可达 -12%")
                        ),
                        Map.of(
                                "zh", "私有化要约",
                                "en", "Privatization offer",
                                "ja", "非公開化提案"
                        )
                ),
                new EventSignal(
                        "hk-warning-silverbay",
                        Market.HK,
                        "0771.HK",
                        "SilverBay Shipping",
                        "盈利警告",
                        EventCategory.EARNINGS,
                        Instant.parse("2026-03-16T15:48:00Z"),
                        "HKEXnews",
                        "https://www1.hkexnews.hk/",
                        "公司发布盈利警告，核心原因来自运价下滑与一次性减值。短线方向偏空，但需分辨一次性因素是否已被市场预期。",
                        Direction.NEGATIVE,
                        0.86,
                        List.of("成交深度有限", "一次性减值影响判断"),
                        false,
                        "当日到一周",
                        "T+0 ~ T+5",
                        List.of("观察", "等待财报确认"),
                        new ScoreBreakdown(61, 74, 76, 80, 64, 63, 55),
                        61,
                        44,
                        -4.6,
                        -7.1,
                        List.of(
                                Map.of("time", "公告后", "label", "检查卖方一致预期偏差"),
                                Map.of("time", "T+1", "label", "观察是否出现反身性超跌"),
                                Map.of("time", "财报披露", "label", "拆解一次性因素占比")
                        ),
                        List.of(
                                Map.of("title", "盈利警告低于预期", "impact", "T+1 平均 -5.2%"),
                                Map.of("title", "一次性减值占主因", "impact", "后续修复更快")
                        ),
                        Map.of(
                                "zh", "盈利警告",
                                "en", "Profit warning",
                                "ja", "業績警告"
                        )
                ),
                new EventSignal(
                        "us-offering-vector",
                        Market.US,
                        "VCTR",
                        "Vector Biologics",
                        "二次增发定价",
                        EventCategory.FUNDRAISING,
                        Instant.parse("2026-03-16T23:10:00Z"),
                        "SEC EDGAR",
                        "https://www.sec.gov/edgar/search/",
                        "公司完成二次增发，折价 11%，募资用于临床推进。事件本身偏空，但若融资不确定性出清，也可能在几日后形成修复。",
                        Direction.NEGATIVE,
                        0.82,
                        List.of("生物科技高波动", "试验里程碑尚远"),
                        false,
                        "当日到一周",
                        "T+0 ~ T+5",
                        List.of("观察", "等待配售完成"),
                        new ScoreBreakdown(74, 72, 81, 70, 67, 71, 52),
                        54,
                        63,
                        -2.8,
                        -6.5,
                        List.of(
                                Map.of("time", "定价当晚", "label", "确认折价与配售规模"),
                                Map.of("time", "T+2", "label", "观察新资金稳定性"),
                                Map.of("time", "后续里程碑", "label", "再评估是否由融资利空转向事件利多")
                        ),
                        List.of(
                                Map.of("title", "高折价二次增发", "impact", "T+1 平均 -4.3%"),
                                Map.of("title", "融资完成后不再担忧现金流", "impact", "两周后存在修复窗口")
                        ),
                        Map.of(
                                "zh", "二次增发定价",
                                "en", "Follow-on offering priced",
                                "ja", "公募増資価格決定"
                        )
                )
        );
    }

    public static List<CalendarItem> calendarItems() {
        return List.of(
                new CalendarItem("cal-1", "NorthQuest Systems 电话会", Market.US, "NQST", LocalDate.parse("2026-03-17"), "财报 / 指引", "高", "即将开始"),
                new CalendarItem("cal-2", "Hinode Precision 回购执行窗口开启", Market.JP, "6509", LocalDate.parse("2026-03-18"), "回购", "高", "待跟踪"),
                new CalendarItem("cal-3", "恒星电力 强赎登记截止", Market.CN, "113921", LocalDate.parse("2026-03-24"), "可转债", "高", "倒计时"),
                new CalendarItem("cal-4", "JadeLink Retail 法院会议日期", Market.HK, "1887.HK", LocalDate.parse("2026-04-08"), "私有化", "高", "待文件"),
                new CalendarItem("cal-5", "轨道智造 问询函回复预计窗口", Market.CN, "300778", LocalDate.parse("2026-03-27"), "重大重组", "中", "筹备中"),
                new CalendarItem("cal-6", "Sakura Cloud Tech 除息日", Market.JP, "3924", LocalDate.parse("2026-03-30"), "特别分红", "中", "已排期"),
                new CalendarItem("cal-7", "Vector Biologics 配售交割", Market.US, "VCTR", LocalDate.parse("2026-03-19"), "再融资", "中", "待完成"),
                new CalendarItem("cal-8", "SilverBay Shipping 正式业绩公告", Market.HK, "0771.HK", LocalDate.parse("2026-03-28"), "盈利警告验证", "中", "待披露")
        );
    }

    public static List<WatchlistItem> watchlistItems() {
        return List.of(
                new WatchlistItem(
                        "wl-1",
                        "NQST",
                        "NorthQuest Systems",
                        Market.US,
                        "跟踪标准化 8-K 指引上修样本",
                        List.of("评分 >= 85", "电话会确认订单可持续"),
                        "us-8k-guidance",
                        88
                ),
                new WatchlistItem(
                        "wl-2",
                        "6509",
                        "Hinode Precision",
                        Market.JP,
                        "资本效率改革主线",
                        List.of("回购执行比例 > 30%", "注销时间表明确"),
                        "jp-buyback-hinode",
                        84
                ),
                new WatchlistItem(
                        "wl-3",
                        "1887.HK",
                        "JadeLink Retail",
                        Market.HK,
                        "私有化完成概率与价差跟踪",
                        List.of("综合文件披露", "融资安排落地"),
                        "hk-priv-jadelink",
                        81
                ),
                new WatchlistItem(
                        "wl-4",
                        "113921",
                        "恒星电力",
                        Market.CN,
                        "可转债强赎规则型提醒",
                        List.of("赎回倒计时 5 日", "转股溢价率 > 10%"),
                        "cn-cb-redemption",
                        73
                )
        );
    }

    public static List<StrategyTemplate> strategyTemplates() {
        return List.of(
                new StrategyTemplate(
                        "tpl-buyback",
                        "回购公告后跟踪模板",
                        "适用于日本与美股的标准化回购事件，优先观察执行节奏与注销安排。",
                        List.of(Market.JP, Market.US),
                        "公告明确金额 / 比例，且管理层同步给出资本效率目标。",
                        "仅公告不执行，或回购上限过低导致市场不再重估。",
                        "题材拥挤时追高容易回吐。",
                        146,
                        5.8,
                        -4.1
                ),
                new StrategyTemplate(
                        "tpl-mna",
                        "并购 / 私有化价差观察模板",
                        "适用于港股私有化、美股并购和中概特殊情形，核心是先判断完成概率而非直接赌价差。",
                        List.of(Market.US, Market.HK, Market.JP),
                        "现金来源清晰、监管障碍低、董事会立场明确。",
                        "出现融资条件、反垄断阻碍或关键股东反对。",
                        "失败回撤通常大于正向剩余空间。",
                        89,
                        8.4,
                        -6.7
                ),
                new StrategyTemplate(
                        "tpl-cb",
                        "可转债强赎规则模板",
                        "适用于中国市场的规则型提醒与风险揭示，不直接给出买卖建议。",
                        List.of(Market.CN),
                        "强赎条款触发、转股溢价率偏高、倒计时进入关键窗口。",
                        "正股快速转弱或公司修改条款。",
                        "条款复杂，债股两端走势可能分化。",
                        203,
                        2.3,
                        -5.8
                )
        );
    }
}
