package com.eventalpha.web;

import com.eventalpha.billing.PlanTier;
import com.eventalpha.model.Market;
import com.eventalpha.model.Rating;
import com.eventalpha.research.PerformanceService;
import java.util.List;

/**
 * How every figure is made. The app links to the sections by id, so an id may not change without the links.
 * Values that the code defines are taken from there.
 */
final class MethodsPage {
    static final String PATH = "/methods";
    static final String TITLE = "计算方法和数据来源";
    static final String INTRO = "本站每个指标的公式、数据来源、更新时间和已知局限。";

    private final int intervalSeconds;
    private final int costBps;

    MethodsPage(int intervalSeconds, int costBps) {
        this.intervalSeconds = intervalSeconds;
        this.costBps = costBps;
    }

    /** @param markets the markets whose sources may be shown in public */
    String html(List<Market> markets) {
        return section("sources", "数据来源和更新时间", sources(markets))
                + section("priority", "优先级评分", """
                        <p><code>优先级 = 影响力 × 45%% + 确定性 × 25%% + 时效性 × 20%% + 方向明确度 × 10%%</code></p>
                        <p>四个分项由公告的表单、事项编号和标题按固定规则给出，不使用股价，也不使用公告正文。%s。</p>
                        <p><b>局限：</b>分数只表示值得先看的程度，不预测涨跌。标题没有写清楚的公告会标为“待人工复核”。</p>
                        """.formatted(ratings()))
                + section("terms", "条款和人工复核", """
                        <p>程序从公告正文找出候选值，复核人员对照原文确认后才发布。每一项都附原文摘录和文件链接。</p>
                        <p>公告在复核后有修订，或公司又发布可能影响交易的公告时，价差暂停计算，直到重新核对。</p>
                        <p>已复核条款在 Pro 立即可见，首次复核满 %d 小时后免费开放。</p>
                        <p><b>局限：</b>日股和 A 股公告需要手工录入。对价含或有价值权（CVR）时只计算现金部分。没有采集的文件不会触发重新核对。</p>
                        """.formatted(PlanTier.FREE.termsDelay().toHours()))
                + section("spread", "对价、价差和年化", """
                        <p>设现价为 <code>P</code>，每股对价为 <code>O</code>，距预计结束日的自然天数为 <code>T</code>。</p>
                        <p><code>O = 每股现金 + 换股比例 × 收购方现价</code></p>
                        <p><code>毛价差 = (O - P) / P</code></p>
                        <p><code>单利年化 = 毛价差 × 365 / T</code></p>
                        <p>例：P = 9.6，O = 10，T = 75，毛价差为 4.17%，单利年化为 20.3%。</p>
                        <p>股价使用最近一个交易日的收盘价，页面写明日期和来源。最近一笔超过 7 天时不计算。预计结束日优先使用要约截止日，没有时使用公司公布的预计完成日。只写到季度或半年的，按该期间最后一天计算。</p>
                        <p><b>局限：</b>没有扣除手续费、税、融券成本、股息和汇率。交易可能延期或失败，年化不是可以得到的收益。</p>
                        """)
                + section("break-even", "盈亏平衡完成概率和期望收益", """
                        <p>设交易失败后的股价为 <code>D</code>，完成概率为 <code>p</code>。</p>
                        <p><code>盈亏平衡完成概率 = (P - D) / (O - D)</code></p>
                        <p><code>期望收益率 = [p × O + (1 - p) × D - P] / P</code></p>
                        <p>例：P = 9.6，O = 10，D = 7，盈亏平衡完成概率为 86.7%。完成概率为 90% 时，期望收益率为 1.04%。</p>
                        <p>交易列表中的 D 使用公告写明的公告前股价；计算器中的 D 和 p 由你填写。</p>
                        <p><b>局限：</b>失败后的股价可能低于公告前水平，实际需要的完成概率会更高。这个数字不是对完成概率的预测。现价高于对价时不计算，因为市场可能预期更高的报价。</p>
                        """)
                + section("progress", "交易状态、天数和结果", """
                        <p>同一目标公司的公告归为一笔交易，从首份已复核的并购公告开始，到完成或终止为止。竞争报价也归入同一笔。</p>
                        <p>状态依次为已宣布、等待审批 / 投票、等待交割、已完成或已终止，每次变化都由人工对照原文确认。经过天数是从宣布日到完成或终止日的自然天数。</p>
                        <p>预计结束日已过而没有核对到结果时，显示“待确认结果”，不会当作完成。</p>
                        <p><b>局限：</b>结果只在本站没有采集的渠道公布时，交易会一直停在“待确认结果”。</p>
                        """)
                + section("performance", "历史表现", """
                        <p><code>超额收益 = 股票收益 - 同期市场指数收益</code>，窗口为入场起第 1、3、10、20 个交易日收盘。</p>
                        <p>开盘前的公告按当日开盘价入场，盘中和盘后的按下一交易日开盘价入场，因为只有日线行情。</p>
                        <p><b>平台信号回测</b>从本站首次采集到公告，或条款首次通过复核的时间起算，扣除 %d 个基点的双边成本（假设值）。<b>公告后市场表现</b>从官方发布时间起算，不扣成本，只描述市场反应。</p>
                        <p>回购按分类计入；并购只计入已复核且公告公司为被收购方的交易，每笔只计一次。同一公司 30 天内的重复公告只计第一条。少于 %d 个样本时不显示胜率。胜率的 95%% 区间使用 Wilson 方法。前 70%% 和后 30%% 的样本分开展示。</p>
                        <p><b>局限：</b>过去的表现不代表未来。缺少行情的公告没有计入，页面会列出数量。</p>
                        """.formatted(costBps, PerformanceService.MIN_SAMPLE));
    }

    private String sources(List<Market> markets) {
        StringBuilder rows = new StringBuilder("<dl>");
        for (Market market : markets) {
            rows.append("<dt>").append(PublicPages.escape(market.label())).append("</dt><dd>")
                    .append(PublicPages.escape(market.source())).append("</dd>");
        }
        return rows.append("</dl>")
                + "<p>这里只列出允许对外发布的数据源。程序每 " + intervalSeconds + " 秒检查一次新公告。免费版在官方发布 "
                + PlanTier.FREE.delay().toMinutes() + " 分钟后显示，Pro 和 Desk 不加延迟。</p>"
                + "<p>美国公告每天还会与 SEC 的官方每日索引核对，缺少的自动补采。每条公告保留官方发布时间、本站首次采集时间和全部修订版本。</p>"
                + "<p><b>局限：</b>数据源故障时更新会变慢，今日页面会显示各数据源的状态。</p>";
    }

    private static String ratings() {
        StringBuilder text = new StringBuilder();
        for (Rating rating : Rating.values()) {
            text.append(text.isEmpty() ? "" : "，").append(rating.code()).append(" 级（").append(rating.action()).append("）");
            text.append(rating.minimum() == 0 ? "为其余公告" : "不低于 " + rating.minimum() + " 分");
        }
        return text.toString();
    }

    private static String section(String id, String title, String html) {
        return "<section class=\"card\" id=\"" + id + "\"><h2>" + title + "</h2>" + html + "</section>";
    }
}
