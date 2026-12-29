package com.eventalpha.web;

import com.eventalpha.api.JsonUtil;
import com.eventalpha.billing.PlanTier;
import com.eventalpha.data.Json;
import com.eventalpha.model.EventCategory;
import com.eventalpha.model.EventSignal;
import com.eventalpha.model.Market;
import com.eventalpha.web.PublicSite.Page;
import com.eventalpha.web.PublicSite.Topic;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/** HTML for {@link PublicSite}. Issuer-written text always goes through {@link #escape}. */
final class PublicPages {
    private static final String BRAND = "Event Alpha";
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter MINUTE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    /** Same colours as frontend/src/styles/app.css. */
    private static final String CSS = """
            :root{color-scheme:light dark;--page:#f3f4f6;--panel:#fff;--line:#dee1e6;--ink:#14181f;--muted:#5c6470;--accent:#1d4fd7;--on:#fff}
            @media(prefers-color-scheme:dark){:root{--page:#0e1014;--panel:#171a20;--line:#303640;--ink:#e8ebf0;--muted:#9aa3b0;--accent:#7da3ff;--on:#0c142c}}
            *{box-sizing:border-box}body{margin:0;background:var(--page);color:var(--ink);font:15px/1.6 "Segoe UI","PingFang SC","Microsoft YaHei","Noto Sans CJK SC",system-ui,sans-serif}
            a{color:var(--accent);text-decoration:none}a:hover{text-decoration:underline}
            header,footer{background:var(--panel);border-bottom:1px solid var(--line)}footer{border:0;border-top:1px solid var(--line);color:var(--muted);font-size:13px}
            .in{max-width:880px;margin:auto;padding:12px 16px}header .in{display:flex;flex-wrap:wrap;gap:4px 18px;align-items:center}header a{color:var(--ink);padding:6px 0}header a.b{font-weight:700}code{font-family:ui-monospace,Consolas,monospace;background:var(--page);padding:1px 5px;border-radius:4px}[id]{scroll-margin-top:12px}
            .crumb{color:var(--muted);font-size:13px}h1{font-size:22px;line-height:1.35;margin:8px 0;overflow-wrap:anywhere}h2{font-size:16px;margin:0 0 8px}
            .card{background:var(--panel);border:1px solid var(--line);border-radius:8px;padding:16px;margin:14px 0;overflow-wrap:anywhere}.card p{margin:6px 0}.m{color:var(--muted)}
            dl{display:grid;grid-template-columns:auto minmax(0,1fr);gap:6px 18px;margin:0}dt{color:var(--muted)}dd{margin:0}
            ul{list-style:none;margin:0;padding:0}li{border-bottom:1px solid var(--line);padding:10px 0}li:last-child{border:0}li small{display:block;color:var(--muted)}
            .btn{display:inline-block;border:1px solid var(--line);border-radius:6px;padding:8px 14px;margin:6px 8px 0 0}.p{background:var(--accent);color:var(--on);border-color:var(--accent)}
            """;

    private final String siteUrl;
    private final boolean launched;
    private final Function<EventSignal, Map<String, Object>> guestTerms;

    PublicPages(String siteUrl, boolean launched, Function<EventSignal, Map<String, Object>> guestTerms) {
        this.siteUrl = siteUrl;
        this.launched = launched;
        this.guestTerms = guestTerms;
    }

    static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }

    /** A new classification alone does not change what the page says about the filing. */
    static Instant modifiedAt(EventSignal event) {
        return "source_changed".equals(event.revisionReason()) ? event.recordedAt() : event.publishedAt();
    }

    // --- Pages -------------------------------------------------------------------------------------------

    Page event(EventSignal event, List<EventSignal> related, boolean indexable, List<Market> markets) {
        EventCategory category = event.category();
        String company = company(event);
        String day = local(event, DAY);
        String heading = heading(event);
        String title = heading + " " + day;
        String form = event.raw().formType();
        String description = shorten(company + "于 " + local(event, MINUTE) + "（" + event.market().zone().getId()
                + "）发布" + (form.isEmpty() ? "公告" : " " + form) + "，类型为" + event.classification().label() + "。"
                + (event.raw().summary().isEmpty() ? event.title() : event.raw().summary()), 150);
        List<String[]> crumbs = new ArrayList<>(List.of(new String[]{"首页", "/"},
                new String[]{event.market().label() + "公告", PublicSite.marketPath(event.market())}));
        if (PublicSite.hasTicker(event)) {
            crumbs.add(new String[]{company, PublicSite.stockPath(event)});
        }
        crumbs.add(new String[]{event.classification().label(), PublicSite.eventPath(event)});

        StringBuilder body = new StringBuilder();
        body.append("<article><h1>").append(escape(heading)).append("</h1>")
                .append("<p class=\"m\"><time datetime=\"").append(event.publishedAt()).append("\">").append(local(event, MINUTE))
                .append("</time>（").append(event.market().zone().getId()).append("） · ")
                .append(link(PublicSite.typePath(category), category.label())).append("</p>");

        body.append("<section class=\"card\"><h2>公告内容</h2><p>").append(escape(event.title())).append("</p>");
        if (!event.raw().summary().isEmpty() && !event.title().contains(event.raw().summary())) {
            body.append("<p>").append(escape(event.raw().summary())).append("</p>");
        }
        if (event.raw().sourceUrl().startsWith("https://")) {
            body.append("<a class=\"btn p\" rel=\"noopener\" href=\"").append(escape(event.raw().sourceUrl()))
                    .append("\">打开 ").append(escape(event.raw().sourceName())).append(" 官方原文</a>");
        }
        body.append("<a class=\"btn\" href=\"/#/events?id=").append(event.id()).append("\">在 Event Alpha 中查看</a></section>");

        body.append(terms(event));
        body.append("<section class=\"card\"><h2>公告信息</h2><dl>");
        row(body, "公司", event.companyName());
        row(body, "代码", PublicSite.hasTicker(event) ? event.ticker() : "");
        row(body, "市场", event.market().label());
        row(body, "表单", form);
        row(body, "事项编号", String.join("、", event.raw().itemCodes()));
        row(body, "申报人", event.raw().relatedParty());
        row(body, "官方发布", MINUTE.format(event.publishedAt().atZone(java.time.ZoneOffset.UTC)) + " UTC");
        row(body, "来源", event.raw().sourceName());
        body.append("</dl></section>");

        body.append("<section class=\"card\"><h2>这类公告是什么</h2><p>").append(escape(Glossary.of(category))).append("</p>");
        if (!Glossary.form(form).isEmpty()) {
            body.append("<p>").append(escape(Glossary.form(form))).append("</p>");
        }
        body.append("<p class=\"m\">类型由标题、表单和事项编号按规则判定")
                .append(event.classification().manualReview() ? "，这一条规则无法确定，请以原文为准。" : "，请以原文为准。")
                .append("</p></section>");
        if (!related.isEmpty()) {
            body.append("<section class=\"card\"><h2>").append(escape(company)).append("的其他公告</h2>")
                    .append(rows(related)).append("</section>");
        }
        body.append("</article>");

        Map<String, Object> about = new LinkedHashMap<>();
        about.put("@type", "WebPage");
        about.put("url", siteUrl + PublicSite.eventPath(event));
        about.put("name", title);
        about.put("description", description);
        about.put("inLanguage", "zh-CN");
        about.put("datePublished", event.publishedAt().toString());
        about.put("dateModified", modifiedAt(event).toString());
        about.put("about", Map.of("@type", "Organization", "name", event.companyName()));
        about.put("isBasedOn", event.raw().sourceUrl());
        return page(200, title, description, PublicSite.eventPath(event), indexable, crumbs, about, body.toString(), markets);
    }

    /** The same facts the app shows on the free plan. */
    private String terms(EventSignal event) {
        Map<String, Object> terms = guestTerms.apply(event);
        if (terms == null) {
            return "";
        }
        StringBuilder html = new StringBuilder("<section class=\"card\"><h2>").append(escape(Json.text(terms.get("kindLabel"), "")))
                .append("条款</h2>");
        if (terms.get("hold") != null) {
            html.append("<p>").append(escape(String.valueOf(terms.get("hold")))).append("</p>");
        }
        html.append("<p>已人工复核 ").append(terms.get("fieldCount")).append(" 项条款。");
        if (terms.get("opensAt") != null) {
            html.append("内容和原文摘录在 Pro 套餐立即可见，复核满 ").append(PlanTier.FREE.termsDelay().toHours()).append(" 小时后免费开放。");
        }
        html.append("</p>");
        List<Map<String, Object>> fields = Json.maps(terms.get("fields"));
        if (!fields.isEmpty()) {
            html.append("<dl>");
            fields.forEach(field -> row(html, Json.text(field.get("label"), ""), value(field.get("value"))
                    + "（原文：“" + field.get("quote") + "”）"));
            html.append("</dl>");
        }
        Map<String, Object> deal = terms.get("deal") == null ? Map.of() : Json.map(terms.get("deal"));
        if (deal.get("gross") instanceof Number gross) {
            html.append("<p>毛价差 ").append(String.format(Locale.ROOT, "%.2f%%", gross.doubleValue() * 100))
                    .append("（").append(escape(deal.get("priceDate") + " 收盘价，来源 " + deal.get("priceSource"))).append("）</p>");
        }
        if (!deal.isEmpty()) {
            html.append("<dl>");
            row(html, "每股现金对价", value(deal.get("cash")));
            row(html, "换股比例", value(deal.get("exchangeRatio")));
            row(html, "预计结束日", value(deal.get("endDate")));
            row(html, "单利年化", deal.get("annualized") instanceof Number annualized
                    ? String.format(Locale.ROOT, "%.2f%%", annualized.doubleValue() * 100) : "");
            html.append("</dl>");
        }
        return html.append(link("/#/plans?from=public_page", "查看套餐")).append("</section>").toString();
    }

    private static String value(Object value) {
        return value == null ? "" : value instanceof Number number
                ? new java.math.BigDecimal(String.valueOf(number)).stripTrailingZeros().toPlainString() : String.valueOf(value);
    }

    Page list(Topic topic, int number, int pageCount, boolean indexable, List<Market> markets) {
        String path = topic.path() + (number > 1 ? "?page=" + number : "");
        String title = topic.name() + (number > 1 ? "（第 " + number + " 页）" : "");
        int from = (number - 1) * PublicSite.PAGE_SIZE;
        List<EventSignal> shown = topic.events().subList(from, Math.min(from + PublicSite.PAGE_SIZE, topic.events().size()));

        StringBuilder body = new StringBuilder("<h1>").append(escape(title)).append("</h1><p class=\"m\">")
                .append(escape(topic.intro())).append(" 共 ").append(topic.events().size()).append(" 条，发布 15 分钟后显示。</p>");
        body.append("<section class=\"card\">").append(shown.isEmpty() ? "<p>最近 3 个月没有这类公告。</p>" : rows(shown));
        if (pageCount > 1) {
            body.append("<nav aria-label=\"分页\">");
            if (number > 1) {
                body.append("<a class=\"btn\" href=\"").append(topic.path()).append(number > 2 ? "?page=" + (number - 1) : "")
                        .append("\">上一页</a>");
            }
            if (number < pageCount) {
                body.append("<a class=\"btn\" href=\"").append(topic.path()).append("?page=").append(number + 1).append("\">下一页</a>");
            }
            body.append(" <span class=\"m\">").append(number).append(" / ").append(pageCount).append("</span></nav>");
        }
        body.append("</section><section class=\"card\"><h2>按类型查看</h2><p>");
        for (EventCategory category : EventCategory.values()) {
            body.append(link(PublicSite.typePath(category), category.label())).append(" &nbsp; ");
        }
        body.append("</p></section>");

        Map<String, Object> about = new LinkedHashMap<>();
        about.put("@type", "CollectionPage");
        about.put("url", siteUrl + path);
        about.put("name", title);
        about.put("description", topic.intro());
        about.put("inLanguage", "zh-CN");
        return page(200, title, topic.intro(), path, indexable,
                List.of(new String[]{"首页", "/"}, new String[]{topic.name(), topic.path()}), about, body.toString(), markets);
    }

    /** A page of our own text. */
    Page article(String path, String title, String intro, String content, List<Market> markets) {
        Map<String, Object> about = new LinkedHashMap<>();
        about.put("@type", "WebPage");
        about.put("url", siteUrl + path);
        about.put("name", title);
        about.put("description", intro);
        about.put("inLanguage", "zh-CN");
        return page(200, title, intro, path, true, List.of(new String[]{"首页", "/"}, new String[]{title, path}), about,
                "<h1>" + escape(title) + "</h1><p class=\"m\">" + escape(intro) + "</p>" + content, markets);
    }

    Page missing(int status, String title, String text) {
        String body = "<h1>" + escape(title) + "</h1><section class=\"card\"><p>" + escape(text) + "</p>"
                + "<a class=\"btn p\" href=\"/events\">查看最新公告</a><a class=\"btn\" href=\"/#/plans?from=public_page\">查看套餐</a></section>";
        return page(status, title, text, null, false, List.of(), null, body, List.of());
    }

    // --- Parts -------------------------------------------------------------------------------------------

    private static String company(EventSignal event) {
        String name = event.companyName().isEmpty() ? "未具名公司" : event.companyName();
        return PublicSite.hasTicker(event) ? name + "（" + event.ticker() + "）" : name;
    }

    private static String heading(EventSignal event) {
        return company(event) + (PublicSite.hasTicker(event) ? "" : " ") + event.classification().label();
    }

    private static String local(EventSignal event, DateTimeFormatter format) {
        return format.format(event.publishedAt().atZone(event.market().zone()));
    }

    private static String shorten(String text, int limit) {
        return text.length() <= limit ? text : text.substring(0, text.offsetByCodePoints(0,
                Math.min(limit - 1, text.codePointCount(0, text.length())))) + "…";
    }

    private static void row(StringBuilder html, String label, String value) {
        if (!value.isEmpty()) {
            html.append("<dt>").append(label).append("</dt><dd>").append(escape(value)).append("</dd>");
        }
    }

    private static String link(String path, String text) {
        return "<a href=\"" + escape(path) + "\">" + escape(text) + "</a>";
    }

    private static String rows(List<EventSignal> events) {
        StringBuilder html = new StringBuilder("<ul>");
        for (EventSignal event : events) {
            html.append("<li>").append(link(PublicSite.eventPath(event), heading(event)))
                    .append("<small>").append(local(event, MINUTE)).append(" · ").append(event.market().label()).append(" · ")
                    .append(escape(shorten(event.title(), 120))).append("</small></li>");
        }
        return html.append("</ul>").toString();
    }

    private Page page(int status, String title, String description, String path, boolean wanted, List<String[]> crumbs,
                      Map<String, Object> about, String body, List<Market> markets) {
        boolean indexable = wanted && launched;
        String fullTitle = title + " | " + BRAND;
        StringBuilder html = new StringBuilder("<!doctype html>\n<html lang=\"zh-CN\"><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">");
        html.append("<title>").append(escape(fullTitle)).append("</title>");
        meta(html, "name", "description", description);
        meta(html, "name", "robots", indexable ? "index,follow,max-snippet:-1" : "noindex,follow");
        if (path != null) {
            html.append("<link rel=\"canonical\" href=\"").append(escape(siteUrl + path)).append("\">");
            meta(html, "property", "og:url", siteUrl + path);
            meta(html, "property", "og:type", "website");
            meta(html, "property", "og:site_name", BRAND);
            meta(html, "property", "og:locale", "zh_CN");
            meta(html, "property", "og:title", title);
            meta(html, "property", "og:description", description);
            meta(html, "name", "twitter:card", "summary");
        }
        if (about != null) {
            List<Object> trail = new ArrayList<>();
            for (int index = 0; index < crumbs.size(); index++) {
                trail.add(Map.of("@type", "ListItem", "position", index + 1, "name", crumbs.get(index)[0],
                        "item", siteUrl + crumbs.get(index)[1]));
            }
            // "<" is written as an escape, so issuer text cannot close the script element.
            html.append("<script type=\"application/ld+json\">").append(JsonUtil.toJson(Map.of("@context", "https://schema.org",
                    "@graph", List.of(about, Map.of("@type", "BreadcrumbList", "itemListElement", trail))))
                    .replace("<", "\\u003c")).append("</script>");
        }
        html.append("<style>").append(CSS).append("</style></head><body><header><nav class=\"in\" aria-label=\"主导航\">"
                + "<a class=\"b\" href=\"/\">" + BRAND + "</a><a href=\"/events\">最新公告</a>");
        for (Market market : markets) {
            html.append(link(PublicSite.marketPath(market), market.label()));
        }
        html.append(link(PublicSite.typePath(EventCategory.M_AND_A), "并购 / 要约"))
                .append(link(PublicSite.typePath(EventCategory.BUYBACK), "股份回购"))
                .append("<a href=\"/#/alerts\">设置提醒</a></nav></header><main class=\"in\">");
        if (crumbs.size() > 1) {
            html.append("<nav class=\"crumb\" aria-label=\"位置\">");
            for (int index = 0; index < crumbs.size(); index++) {
                html.append(index == 0 ? "" : " › ").append(index == crumbs.size() - 1
                        ? "<span aria-current=\"page\">" + escape(crumbs.get(index)[0]) + "</span>"
                        : link(crumbs.get(index)[1], crumbs.get(index)[0]));
            }
            html.append("</nav>");
        }
        html.append(body).append("</main><footer><div class=\"in\">公开披露信息的整理与检索，不构成投资建议。一切以官方原文为准。"
                + " <a href=\"" + MethodsPage.PATH + "\">计算方法和数据来源</a></div></footer></body></html>\n");
        return new Page(status, "text/html; charset=utf-8", html.toString(), indexable, null);
    }

    private static void meta(StringBuilder html, String kind, String name, String content) {
        html.append("<meta ").append(kind).append("=\"").append(name).append("\" content=\"").append(escape(content)).append("\">");
    }
}
