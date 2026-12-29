package com.eventalpha.data.source;

import static com.eventalpha.model.Direction.NEGATIVE;
import static com.eventalpha.model.Direction.NEUTRAL;
import static com.eventalpha.model.Direction.POSITIVE;
import static com.eventalpha.model.EventCategory.BUYBACK;
import static com.eventalpha.model.EventCategory.DIVIDEND;
import static com.eventalpha.model.EventCategory.EARNINGS;
import static com.eventalpha.model.EventCategory.FUNDRAISING;
import static com.eventalpha.model.EventCategory.M_AND_A;
import static com.eventalpha.model.EventCategory.OTHER;
import static com.eventalpha.model.EventCategory.REGULATORY;
import static com.eventalpha.model.EventCategory.SHAREHOLDER;
import static com.eventalpha.model.EventCategory.SUSPENSION;

import com.eventalpha.model.Classification;
import com.eventalpha.model.Direction;
import com.eventalpha.model.EventCategory;
import com.eventalpha.model.Market;
import com.eventalpha.model.RawDisclosure;
import com.eventalpha.model.ScoreBreakdown;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Rule-based classification from filing forms, 8-K item codes and titles.
 *
 * <p>Within each table the first matching rule wins, so specific rules come before general ones.
 * Bump {@link #VERSION} whenever a rule changes: stored events are then re-evaluated at startup and
 * differences are kept as new versions.
 */
public final class EventClassifier {
    public static final String VERSION = "rules-2026.12.28.2";

    private EventClassifier() {
    }

    /** impact, stage and urgency are 0-100; review marks results that the title alone cannot settle. */
    private record Rule(Pattern pattern, EventCategory category, String label, Direction direction,
                        int impact, int stage, int urgency, boolean review) {
        private boolean matches(String text) {
            return pattern.matcher(text).find();
        }
    }

    private static Rule rule(String regex, EventCategory category, String label, Direction direction,
                             int impact, int stage, int urgency) {
        return new Rule(Pattern.compile(regex), category, label, direction, impact, stage, urgency, false);
    }

    private static Rule review(String regex, EventCategory category, String label, Direction direction,
                               int impact, int stage, int urgency) {
        return new Rule(Pattern.compile(regex), category, label, direction, impact, stage, urgency, true);
    }

    /** SEC forms other than 8-K. The form itself defines the event type. */
    private static final List<Rule> US_FORMS = List.of(
            rule("^SC TO-T", M_AND_A, "第三方要约收购", NEUTRAL, 92, 88, 90),
            review("^SC TO-I", BUYBACK, "发行人要约回购", NEUTRAL, 80, 88, 85),
            review("^SC TO", M_AND_A, "要约相关沟通文件", NEUTRAL, 72, 55, 60),
            rule("^SC 14D9", M_AND_A, "目标公司对要约的立场", NEUTRAL, 85, 88, 85),
            rule("^SC 13E3", M_AND_A, "私有化交易文件", NEUTRAL, 90, 75, 70),
            rule("^DEFM14", M_AND_A, "并购股东大会文件", NEUTRAL, 86, 82, 75),
            rule("^PREM14", M_AND_A, "并购股东大会文件（初稿）", NEUTRAL, 76, 62, 55),
            rule("^425", M_AND_A, "并购沟通文件", NEUTRAL, 60, 55, 45),
            // Also used to exchange bonds, which the form does not tell.
            review("^S-4", M_AND_A, "换股或证券交换注册文件", NEUTRAL, 60, 60, 40),
            // Also filed for single bonds, funds and warrants of a company whose shares stay listed.
            review("^25-NSE", SUSPENSION, "交易所摘牌通知", NEUTRAL, 72, 90, 70),
            rule("^(SCHEDULE|SC) 13D/A", SHAREHOLDER, "13D 持股变动", NEUTRAL, 58, 88, 45),
            rule("^(SCHEDULE|SC) 13D", SHAREHOLDER, "持股超过 5%（13D）", NEUTRAL, 78, 88, 65)
    );

    /** 8-K item codes in order of significance; a filing takes the first one it contains. */
    private static final List<Rule> US_ITEMS = List.of(
            rule("^1\\.03$", REGULATORY, "破产或接管", NEGATIVE, 95, 92, 90),
            rule("^5\\.01$", M_AND_A, "控制权变更", NEUTRAL, 88, 92, 65),
            rule("^4\\.02$", EARNINGS, "前期财报不可依赖", NEGATIVE, 88, 88, 80),
            review("^3\\.01$", SUSPENSION, "退市、不符合上市标准或转板通知", NEUTRAL, 80, 78, 82),
            rule("^2\\.01$", M_AND_A, "完成收购或处置资产", NEUTRAL, 80, 95, 50),
            rule("^2\\.04$", FUNDRAISING, "债务加速到期事件", NEGATIVE, 82, 82, 78),
            rule("^2\\.06$", EARNINGS, "重大减值", NEGATIVE, 70, 82, 55),
            rule("^2\\.02$", EARNINGS, "业绩公告", NEUTRAL, 62, 95, 65),
            rule("^3\\.02$", FUNDRAISING, "未注册证券发行", NEUTRAL, 62, 82, 50),
            rule("^2\\.03$", FUNDRAISING, "新增直接债务", NEUTRAL, 50, 88, 35),
            review("^1\\.01$", OTHER, "签订重大协议", NEUTRAL, 64, 70, 55),
            review("^1\\.02$", OTHER, "终止重大协议", NEUTRAL, 60, 85, 50),
            rule("^5\\.02$", SHAREHOLDER, "董事或高管变动", NEUTRAL, 46, 88, 30),
            rule("^5\\.07$", SHAREHOLDER, "股东大会投票结果", NEUTRAL, 38, 95, 20),
            rule("^3\\.03$", SHAREHOLDER, "证券持有人权利变更", NEUTRAL, 55, 85, 40),
            rule("^2\\.05$", OTHER, "重组或裁撤成本", NEUTRAL, 56, 75, 40),
            rule("^4\\.01$", OTHER, "更换审计机构", NEUTRAL, 50, 90, 35),
            rule("^5\\.0[3-8]$", OTHER, "公司治理事项", NEUTRAL, 36, 90, 20),
            rule("^6\\.", OTHER, "资产支持证券事项", NEUTRAL, 22, 85, 15),
            review("^8\\.01$", OTHER, "其他重大事项", NEUTRAL, 46, 60, 40),
            review("^7\\.01$", OTHER, "自愿披露", NEUTRAL, 42, 60, 35),
            rule("^1\\.0[45]$", OTHER, "安全或信息系统事件", NEGATIVE, 62, 80, 60),
            review("^9\\.01$", OTHER, "财务报表与附件", NEUTRAL, 24, 80, 15)
    );

    private static final List<Rule> JP_TITLES = List.of(
            rule("delisting|suspension of trading|trading halt|securities (under|on) (supervision|alert|special)"
                    + "|continued listing criteria", SUSPENSION, "停牌或退市相关", NEUTRAL, 82, 80, 85),
            rule("tender offer.*(own|treasury) (shares|stock)|(own|treasury) (shares|stock).*tender offer",
                    BUYBACK, "要约方式回购", POSITIVE, 82, 88, 78),
            rule("(consideration|possib|report|speculation|proposal).*(tender offer|take-?over bid|\\btob\\b|\\bmbo\\b)",
                    M_AND_A, "要约收购（考虑阶段）", NEUTRAL, 88, 48, 75),
            rule("tender offer|take-?over bid|\\btob\\b|management buy-?out|\\bmbo\\b|going private|privatization"
                    + "|squeeze-?out|demand for (share )?cash-?out", M_AND_A, "要约收购或私有化", NEUTRAL, 92, 88, 85),
            rule("(split of (investment units|shares)|(stock|share|unit) split|consolidation of shares|reverse split)",
                    OTHER, "股份拆分或合并", NEUTRAL, 50, 88, 35),
            rule("q&a|frequently asked|supplement(al|ary)|presentation|briefing|on-demand|video|\\bscript|transcript",
                    OTHER, "投资者说明资料", NEUTRAL, 34, 90, 20),
            rule("stock options?|restricted (stock|share)|(stock|share)-based|(stock|share) (compensation|remuneration)"
                    + "|employee stock ownership|stock ownership association|performance share|compensation plan",
                    OTHER, "股权激励", NEUTRAL, 32, 88, 20),
            rule("subscription (to|for|of) .*(allotment|shares)|investment in ", OTHER, "对外投资", NEUTRAL, 50, 75, 35),
            rule("third[- ]party allotment|public offering|new shares|convertible|secondary offering"
                    + "|issuance of .*(shares|stock acquisition rights|share acquisition rights|warrants)"
                    + "|issuance of new investment units",
                    FUNDRAISING, "增发或可转债", NEGATIVE, 76, 85, 65),
            rule("(stock|share) acquisition rights", FUNDRAISING, "新股预约权进展", NEUTRAL, 52, 88, 35),
            rule("cancell?ation of (treasury|own)|(retirement|cancell?ation) of (shares|stock)",
                    BUYBACK, "注销库存股", POSITIVE, 58, 90, 35),
            rule("dispos(al|ition) of (treasury|own)", OTHER, "处置库存股", NEUTRAL, 38, 88, 25),
            rule("(status|progress|completion|result|final|end).*(treasury|own shares|own stock|repurchase|buy-?back)"
                    + "|(treasury|own shares|own stock|repurchase|buy-?back).*(status|progress|completion|result|final|end of)",
                    BUYBACK, "回购进展或完成", NEUTRAL, 50, 95, 30),
            rule("(treasury|own) (shares?|stock)|repurchase of (shares|stock)|share (repurchase|buy-?back)|buy-?back",
                    BUYBACK, "决定回购股份", POSITIVE, 80, 90, 60),
            rule("(upward|raise|increase).*(forecast|guidance)|(forecast|guidance).*(upward)",
                    EARNINGS, "上调业绩预测", POSITIVE, 82, 90, 78),
            rule("(downward|lower).*(forecast|guidance)|(forecast|guidance).*(downward)",
                    EARNINGS, "下调业绩预测", NEGATIVE, 82, 90, 78),
            rule("dividend.*(increase|special|commemorative)|(increase|special|commemorative).*dividend",
                    DIVIDEND, "增加或特别分红", POSITIVE, 68, 88, 55),
            rule("(revis|differen|varian).*(forecast|guidance|results)|(forecast|guidance).*(revis|differen|varian)",
                    EARNINGS, "业绩预测修正", NEUTRAL, 80, 90, 75),
            rule("dividend|distribution forecast|cash distribution", DIVIDEND, "分红", NEUTRAL, 52, 88, 40),
            rule("monthly|operating results|sales (report|results)|existing store",
                    EARNINGS, "月度经营数据", NEUTRAL, 44, 95, 40),
            rule("extraordinary (income|loss|gain|profit)|impairment|(gain|loss) on|non-operating",
                    EARNINGS, "特别损益", NEUTRAL, 60, 90, 45),
            rule("financial (results|statements|report)|earnings|results for the|quarterly (results|report)"
                    + "|results of operations", EARNINGS, "财报", NEUTRAL, 62, 95, 62),
            rule("lawsuit|litigation|administrative (action|penalt|order|disposition|monetary)|surcharge"
                    + "|inappropriate|improper|misconduct|fraud|investigation (committee|report)|special investigation"
                    + "|third[- ]party committee|bankruptcy|civil rehabilitation|arbitration",
                    REGULATORY, "诉讼、处罚或调查", NEGATIVE, 78, 78, 70),
            rule("unauthorized access|leak(age)?|cyber|ransomware|system failure|fire |accident",
                    OTHER, "安全或信息系统事件", NEGATIVE, 58, 80, 60),
            rule("acquisition.*\\b(property|properties|assets?|real estate|trust beneficiary|land|license|fixed assets?"
                    + "|building)\\b|(disposition|sale|transfer) of .*(property|properties|asset|real estate|land|trust)",
                    OTHER, "资产或许可买卖", NEUTRAL, 42, 82, 30),
            rule("establish(ment|ing)? .*(subsidiary|company|joint venture)|dissolution|liquidation of",
                    OTHER, "设立或清算子公司", NEUTRAL, 34, 85, 20),
            rule("merger|absorption|share exchange|stock exchange agreement|share transfer|company split|split-off|spin-?off"
                    + "|(conversion|convert|making|into).*subsidiary|become .*subsidiary|acquisition of .*(shares|stock|equity|business)"
                    + "|(share|stock) acquisition|transfer of .*(shares|subsidiary|business|equity)|business transfer"
                    + "|change in .*subsidiar|business integration|capital (and business |alliance|tie-up)",
                    M_AND_A, "收购、合并或股权转让", NEUTRAL, 72, 78, 55),
            rule("major shareholder|largest shareholder|parent company|controlling shareholder|secondary distribution",
                    SHAREHOLDER, "主要股东变动", NEUTRAL, 64, 88, 50),
            rule("director|officer|personnel|president|executive|organi[sz]ation|auditor|chairman|appointment|candidate",
                    SHAREHOLDER, "管理层或组织变动", NEUTRAL, 38, 88, 22),
            rule("borrowing|refinanc|debt financ|loan|bonds?\\b|commitment line|interest rate|credit rating|funds",
                    FUNDRAISING, "借款或发债", NEUTRAL, 36, 88, 25),
            rule("alliance|collaborat|partnership|agreement|order|contract|launch",
                    OTHER, "业务合作或合同", NEUTRAL, 46, 70, 35)
    );

    private static final List<Rule> CN_TITLES = List.of(
            rule("核查意见|持续督导|督导|法律意见书|受托管理|培训情况|现场检查|鉴证报告|审计报告|评估报告|专项说明|保荐",
                    OTHER, "中介机构文件", NEUTRAL, 22, 90, 12),
            rule("立案|行政处罚|监管措施|警示函|问询函|关注函|监管函|公开谴责", REGULATORY, "监管或处罚", NEGATIVE, 78, 80, 72),
            rule("诉讼|仲裁|破产|重整|冻结", REGULATORY, "诉讼、破产或冻结", NEGATIVE, 72, 78, 60),
            rule("终止上市|退市|风险警示|停牌|复牌", SUSPENSION, "停复牌或退市风险", NEUTRAL, 80, 85, 82),
            rule("异常波动", SUSPENSION, "股价异常波动", NEUTRAL, 60, 85, 65),
            rule("激励计划|员工持股|限制性股票|股票期权|归属", OTHER, "股权激励", NEUTRAL, 32, 88, 18),
            rule("赎回.*(转债|可转换)|(转债|可转换).*赎回|强赎", FUNDRAISING, "可转债赎回", NEUTRAL, 78, 88, 85),
            rule("(转债|转股价).*(修正|下修)|(修正|下修).*(转债|转股价)", FUNDRAISING, "转股价调整", NEUTRAL, 66, 78, 62),
            rule("转债|可转换公司债|转股", FUNDRAISING, "可转债事项", NEUTRAL, 46, 85, 35),
            rule("募集资金|募投项目|现金管理|理财", OTHER, "募集资金或理财", NEUTRAL, 24, 88, 12),
            rule("要约收购|吸收合并|重大资产重组|控制权|(购买|出售|收购).*(资产|股权|股份)|股权转让|协议转让"
                    + "|控股股东.*变更|实际控制人.*变更", M_AND_A, "收购、重组或控制权变更", NEUTRAL, 84, 72, 70),
            rule("回购.*(进展|完成|结果|注销|前十名|实施)|注销.*回购", BUYBACK, "回购进展或完成", NEUTRAL, 46, 92, 28),
            rule("回购", BUYBACK, "回购方案", POSITIVE, 76, 82, 58),
            rule("业绩预告|业绩快报|业绩修正", EARNINGS, "业绩预告或修正", NEUTRAL, 80, 85, 75),
            rule("(年度|季度|半年度)报告|年报|季报", EARNINGS, "定期报告", NEUTRAL, 60, 95, 50),
            rule("利润分配|权益分派|分红|派息", DIVIDEND, "分红", NEUTRAL, 54, 85, 45),
            rule("向特定对象发行|定向发行|非公开发行|公开发行|配股|发行股票|发行股份", FUNDRAISING, "增发或配股", NEGATIVE, 72, 72, 55),
            rule("公司债|中期票据|短期融资券|授信|借款|贷款", FUNDRAISING, "借款或发债", NEUTRAL, 32, 85, 20),
            rule("减持", SHAREHOLDER, "股东减持", NEGATIVE, 64, 82, 52),
            rule("增持", SHAREHOLDER, "股东增持", POSITIVE, 62, 82, 50),
            rule("权益变动|举牌|触及.*%", SHAREHOLDER, "权益变动", NEUTRAL, 66, 90, 52),
            rule("质押", SHAREHOLDER, "股份质押", NEUTRAL, 42, 90, 28),
            rule("董事长|董事会秘书|高级管理人员|辞职|辞任|聘任|选举|补选|变更董事|总经理|财务总监",
                    SHAREHOLDER, "董监高变动", NEUTRAL, 38, 90, 22),
            rule("(董事会|监事会).*决议|股东(大)?会|议事规则", OTHER, "会议事项", NEUTRAL, 30, 90, 20),
            rule("担保|关联交易|工商变更|营业执照|章程|制度|注册资本|会计政策|审计机构|会计师事务所|注销.*公司",
                    OTHER, "日常经营管理", NEUTRAL, 28, 88, 15),
            rule("中标|合同|药品|临床|注册证|专利|投资设立|对外投资|战略合作", OTHER, "经营进展", NEUTRAL, 50, 78, 38)
    );

    /** Used only for Hong Kong events that are already in storage or after a data licence is in place. */
    private static final List<Rule> HK_TITLES = List.of(
            rule("notification letter|reply form|proxy|dissemination|list of directors|^notice of .*general meeting"
                    + "|date of board meeting|terms of reference|just been published|circular request",
                    OTHER, "程序性文件", NEUTRAL, 14, 92, 10),
            rule("disclosure of dealings", M_AND_A, "收购守则交易披露", NEUTRAL, 40, 95, 30),
            rule("takeovers code|privati[sz]ation|scheme of arrangement|general offer|mandatory .*offer|composite document"
                    + "|rule 3\\.[57]", M_AND_A, "要约收购或私有化", NEUTRAL, 90, 75, 78),
            rule("resumption|suspension of trading|trading halt|delisting|cancellation of listing",
                    SUSPENSION, "停复牌或退市", NEUTRAL, 82, 88, 85),
            rule("profit (warning|alert)|positive profit", EARNINGS, "盈利预告", NEUTRAL, 80, 82, 76),
            rule("litigation|winding[- ]up|petition|receivership|disciplinary", REGULATORY, "诉讼或清盘", NEGATIVE, 78, 78, 70),
            review("next day disclosure", OTHER, "翌日披露报表", NEUTRAL, 34, 95, 25),
            rule("repurchase|buy-?back", BUYBACK, "股份回购", POSITIVE, 74, 80, 55),
            rule("share (option|award)|restricted share", OTHER, "股权激励", NEUTRAL, 30, 88, 18),
            rule("placing|rights issue|subscription of|global offering|convertible|warrants|issue of .*shares"
                    + "|general mandate", FUNDRAISING, "配售或供股", NEUTRAL, 72, 78, 58),
            rule("continuing connected|connected transaction", OTHER, "关连交易", NEUTRAL, 42, 80, 28),
            rule("acquisition|disposal|discloseable|major transaction|very substantial",
                    M_AND_A, "收购或出售", NEUTRAL, 70, 78, 52),
            rule("dividend", DIVIDEND, "分红", NEUTRAL, 54, 88, 42),
            rule("results|operating figures|(annual|interim|quarterly) report|monthly", EARNINGS, "业绩或经营数据",
                    NEUTRAL, 60, 95, 50),
            rule("shareholding", SHAREHOLDER, "股东持股变动", NEUTRAL, 60, 85, 48),
            rule("director|secretary|chief executive|auditor|resignation|appointment", SHAREHOLDER, "董监高变动",
                    NEUTRAL, 36, 90, 20)
    );

    private static final Pattern CORRECTION = Pattern.compile(
            "\\(correction|partial correction|\\[correction|corrections? to|clarification|更正|修订稿|补充公告",
            Pattern.CASE_INSENSITIVE);
    private static final Rule UNMATCHED = review(".*", OTHER, "其他公告", NEUTRAL, 28, 55, 20);

    public static Classification classify(RawDisclosure raw) {
        boolean correction = raw.formType().startsWith("8-K") && raw.formType().endsWith("/A")
                || CORRECTION.matcher(raw.title()).find();
        Rule rule = switch (raw.market()) {
            case US -> usRule(raw);
            case JP -> firstMatch(JP_TITLES, raw.title().toLowerCase(Locale.ROOT));
            case CN -> firstMatch(CN_TITLES, raw.title());
            case HK -> firstMatch(HK_TITLES, raw.title().toLowerCase(Locale.ROOT));
        };
        // Amended tender documents and corrected notices repeat an event that is already known.
        boolean repeat = correction || rule.category() == M_AND_A && raw.formType().endsWith("/A");
        int impact = repeat ? Math.max(10, rule.impact() - 20) : rule.impact();
        int urgency = repeat ? Math.max(10, rule.urgency() - 20) : rule.urgency();
        double confidence = rule == UNMATCHED ? 0.4 : rule.review() ? 0.65 : raw.market() == Market.US ? 0.95 : 0.85;
        return new Classification(rule.category(), rule.label(), rule.direction(), impact, rule.stage(), urgency,
                confidence, rule.review(), correction, VERSION);
    }

    public static ScoreBreakdown score(Classification classification) {
        int clarity = classification.direction() == NEUTRAL ? 40 : 85;
        return new ScoreBreakdown(classification.impact(), classification.stage(), classification.urgency(), clarity);
    }

    private static Rule usRule(RawDisclosure raw) {
        if (!raw.formType().startsWith("8-K")) {
            return firstMatch(US_FORMS, raw.formType());
        }
        for (Rule rule : US_ITEMS) {
            for (String item : raw.itemCodes()) {
                if (rule.matches(item)) {
                    return rule;
                }
            }
        }
        return UNMATCHED;
    }

    private static Rule firstMatch(List<Rule> rules, String text) {
        for (Rule rule : rules) {
            if (rule.matches(text)) {
                return rule;
            }
        }
        return UNMATCHED;
    }
}
