package com.eventalpha.web;

import com.eventalpha.model.EventCategory;

/** Plain explanations of filing types. They say what a filing is, never what to do with the stock. */
final class Glossary {
    private Glossary() {
    }

    static String of(EventCategory category) {
        return switch (category) {
            case M_AND_A -> "收购、合并、要约收购和私有化相关公告。核对时先看对价形式、资金来源、审批条件和预计完成日。";
            case BUYBACK -> "公司回购自身股份的公告。核对时先看金额或股数上限、期限和是否注销；宣布的上限不等于实际会买满。";
            case EARNINGS -> "业绩公告、业绩预测修正和减值等财务事项。核对时先看报告期间和与前次预测的差别。";
            case DIVIDEND -> "现金分红、特别股息和分配方案。核对时先看每股金额、股权登记日和支付日。";
            case FUNDRAISING -> "增发、可转债和借款等融资公告。核对时先看发行价格、数量、用途和对原有股份的稀释。";
            case SHAREHOLDER -> "主要股东持股变化和董事、高管变动。核对时先看变动前后的比例和申报人。";
            case REGULATORY -> "监管处罚、诉讼和破产相关公告。核对时先看涉及金额、所处程序和公司的说明。";
            case SUSPENSION -> "停牌、复牌、退市和不符合上市标准的通知。核对时先看原因、补正期限和下一步程序。";
            case POLICY -> "与政策或行业变化有关的公告。";
            case OTHER -> "不属于以上类型的公司公告，例如重大协议、公司治理和自愿披露事项。";
        };
    }

    /** Empty when the form needs no explanation. */
    static String form(String formType) {
        String form = formType.replaceFirst("/A$", "");
        String text = switch (form) {
            case "8-K" -> "8-K 是美国上市公司披露重大事项的临时报告，Item 编号表示事项类别。";
            case "SC TO-T" -> "SC TO-T 是收购方向目标公司股东发出要约时提交的文件，写明价格、条件和截止日。";
            case "SC TO-I" -> "SC TO-I 是公司对自己的证券发出要约时提交的文件。";
            case "SC TO-C" -> "SC TO-C 是要约正式开始前的沟通文件，此时要约还没有生效。";
            case "SC 14D9" -> "SC 14D9 是目标公司对要约表明立场的文件，包含董事会的建议和理由。";
            case "SC 13E3" -> "SC 13E3 是关联方参与的私有化交易需要提交的文件。";
            case "PREM14A", "PREM14C" -> form + " 是并购股东大会文件的初稿，正式版本发布前内容可能修改。";
            case "DEFM14C" -> "DEFM14C 是就并购向股东提供的正式信息说明书，不征集投票委托。";
            case "425" -> "425 是并购期间对外沟通材料的申报，例如新闻稿、致员工信和演示文稿。";
            case "S-4" -> "S-4 是用新证券换取目标公司股份或进行证券交换时的注册文件。";
            case "25-NSE" -> "25-NSE 是交易所提交的证券摘牌通知，可能只涉及一家公司的某一种证券。";
            case "DEFM14A" -> "DEFM14A 是就并购召开股东大会的正式委托书，包含交易背景、条款和表决事项。";
            case "SCHEDULE 13D", "SC 13D" -> "13D 是持有一家公司超过 5% 有表决权股份、且可能影响控制权的投资者提交的申报。";
            default -> "";
        };
        return !text.isEmpty() && formType.endsWith("/A") ? text + "“/A”表示这是修订版本。" : text;
    }
}
