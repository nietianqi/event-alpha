# 搜索引擎收录（SEO）

> 更新：2026-12-28。记录公开页面的规则和上线步骤。

## 1. 公开页面

由后端直接输出 HTML，不需要执行脚本就能读到内容。

| 地址 | 内容 | 是否允许收录 |
|---|---|---|
| `/events`、`/events?page=2` | 最新公告 | 允许 |
| `/events/{id}` | 单条公告：内容、时间、来源、原文链接、同公司其他公告 | 并购、回购，或优先级 70 分以上；待人工复核、更正、修订版和 425 沟通文件不收录 |
| `/markets/us` | 单个市场 | 允许 |
| `/types/m-and-a`、`/types/buyback` 等 | 单个类型 | 有公告时允许 |
| `/stocks/us/AAPL` | 单个公司 | 至少 2 条公告，其中至少 1 条符合上面的事件条件 |
| `/methods` | 计算方法、数据来源、更新时间和局限 | 允许 |
| `/robots.txt`、`/sitemap.xml` | 给搜索引擎的规则和网址清单 | 只列允许收录的页面 |

例行公告只有一句固定说法，大量收录会拉低整站质量，所以页面可以打开，但标记为不收录。规则在 `PublicSite.indexable`。

## 2. 与套餐和授权的关系

- 使用免费版的数据：发布满 15 分钟才出现，只含最近 3 个月。超过 3 个月的事件页返回 410，搜索引擎会移除它。
- 已复核条款与免费版一致：对价、毛价差、年化和预计结束日立即显示，条款和原文摘录在首次复核满 72 小时后显示；盈亏平衡概率和公告前股价不显示。页面不显示方向和评分。
- 只包含 SEC 和 `EVENT_ALPHA_LICENSED_SOURCES` 中的数据源。日本和中国大陆的公告在取得授权前没有公开页面。
- 首页在浏览器中生成。只要启用了未授权的数据源，robots.txt 就不允许搜索引擎读取首页数据接口，以免未授权的标题被收录。

## 3. 上线步骤

1. 在 `backend/config.local.properties` 填写 `EVENT_ALPHA_PUBLIC_URL=https://你的域名`。没有填写正式的 https 域名时，全站禁止收录。
2. 正式对外的服务只启用已授权的数据源，例如 `EVENT_ALPHA_COLLECTORS=sec`。
3. 构建前端前设置同名环境变量，首页的规范网址会写成完整地址：

   ```powershell
   $env:EVENT_ALPHA_PUBLIC_URL="https://你的域名"; npm.cmd run build
   ```

4. 网站服务器把公开页面转给后端。nginx 示例（没有在真实服务器上测试过）：

   ```nginx
   root /var/www/event-alpha/dist;
   gzip on;
   gzip_types text/css application/javascript application/json application/xml;

   location ~ ^/(api|events|markets|types|stocks|methods)(/|$) { proxy_pass http://127.0.0.1:8080; }
   location ~ ^/(robots\.txt|sitemap\.xml)$          { proxy_pass http://127.0.0.1:8080; }
   location /assets/ { add_header Cache-Control "public, max-age=31536000, immutable"; }
   location = / { try_files /index.html =404; }
   ```

5. 打开 `https://你的域名/robots.txt`，确认其中有 Sitemap 一行，而不是 `Disallow: /`。
6. 在 Google Search Console、Bing Webmaster Tools 和百度搜索资源平台验证域名，并提交 `sitemap.xml`。

## 4. 之后观察

- 收录页数与 sitemap 网址数的比例，以及“已抓取但未收录”的数量。
- 带来点击的搜索词和页面类型。
- 从公开页面点到套餐页的人数：记录在 `backend/storage/funnel_events.jsonl`，来源为 `public_page`；转化统计接口还没有按来源细分。
