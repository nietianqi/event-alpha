# Codex Prompt #01 — EventDetailCard：Tab 化重构

## 任务目标
将 `EventDetailCard.jsx` 从单列垂直滚动改造为 **4-Tab 分区布局**，降低信息密度，提升扫读效率。

## 仓库上下文
- 框架：React 18 + Vite 5，Tailwind CSS v3
- 文件路径：`frontend/src/components/EventDetailCard.jsx`
- 禁止修改：`frontend/src/services/api.js`
- 禁止引入任何新 npm 依赖

---

## 现有代码（需替换）

文件：`frontend/src/components/EventDetailCard.jsx`

当前结构是一个 `<article>` 包含以下顺序的内容块：
1. Header（市场/类别/方向 pill + 公司名 + 评分）
2. Summary 段落
3. Meta grid（来源、时间敏感度、交易窗口、置信度）
4. 7 个 Score bar（可交易性、时效性…）
5. 适合玩法 + 风险标签
6. 历史样本 + 标准化翻译
7. 时间线 + 相似案例

已有的常量（保持不变）：
```js
const SCORE_LABELS = [
  ['tradability', '可交易性'],
  ['timeliness', '时效性'],
  ['certainty', '确定性'],
  ['directionClarity', '方向清晰度'],
  ['recurrence', '历史复现度'],
  ['crowding', '拥挤度折扣'],
  ['riskPremium', '风险收益比'],
];

const RATING_CLASSES = {
  a: 'bg-green-100 text-green-700',
  b: 'bg-blue-100 text-blue-700',
  c: 'bg-amber-100 text-amber-700',
  d: 'bg-red-100 text-red-700',
};

const DIRECTION_CLASSES = {
  positive: 'bg-green-50 text-green-700',
  negative: 'bg-red-50 text-red-700',
  neutral: 'bg-amber-50 text-amber-700',
};
```

---

## 目标设计

### Tab 结构（4 个 Tab）

```
[ 概览 ] [ 评分 ] [ 历史 ] [ 时间线 ]
```

**Tab 1 — 概览（Overview）**
- Header（保持现有：市场/类别/方向 pill + 公司名 + 评分）
- Summary 段落
- Meta grid（来源、时间敏感度、交易窗口、置信度）
- 适合玩法 + 风险标签
- 底部操作行：「加入自选」「设置提醒」「分享」（3 个 placeholder button，点击暂时 console.log）

**Tab 2 — 评分（Scoring）**
- 7 个 Score bar（现有进度条样式，保持不变）
- 总分卡片：居中显示 `score.total` / 100 + `score.actionLabel`

**Tab 3 — 历史（History）**
- 历史样本 4 格统计（胜率、样本数、T+3 均值、最大回撤）
- 标准化翻译（中/英/日）
- 相似案例列表

**Tab 4 — 时间线（Timeline）**
- 时间线列表（竖向连线样式，见下方规范）

---

## 组件 API（Props 不变）

```jsx
// 外部调用方式不变
<EventDetailCard event={currentEvent} loading={detailLoading} />
```

---

## Tab 导航 UI 规范（Tailwind）

```jsx
// Tab bar 容器
<div className="flex border-b border-slate-200 mb-4">
  {TABS.map(tab => (
    <button
      key={tab.id}
      onClick={() => setActiveTab(tab.id)}
      className={`px-4 py-2 text-sm font-medium border-b-2 transition-colors ${
        activeTab === tab.id
          ? 'border-blue-600 text-blue-600'
          : 'border-transparent text-slate-500 hover:text-slate-900 hover:border-slate-300'
      }`}
    >
      {tab.label}
    </button>
  ))}
</div>
```

---

## 时间线样式规范（Timeline Tab）

```jsx
// 竖向时间线
<div className="relative pl-5">
  <div className="absolute left-1.5 top-2 bottom-2 w-px bg-slate-200" />
  {timeline.map((item, idx) => (
    <div key={idx} className="relative flex gap-3 pb-4 last:pb-0">
      <div className="absolute -left-3.5 mt-1 w-2.5 h-2.5 rounded-full bg-blue-500 border-2 border-white shadow" />
      <div>
        <p className="text-xs font-semibold text-slate-700">{item.time}</p>
        <p className="text-xs text-slate-500 mt-0.5">{item.label}</p>
      </div>
    </div>
  ))}
</div>
```

---

## 操作按钮规范（概览 Tab 底部）

```jsx
<div className="flex gap-2 pt-3 border-t border-slate-100 mt-2">
  <button
    type="button"
    onClick={() => console.log('加入自选', event.id)}
    className="flex-1 px-3 py-2 text-xs font-medium bg-blue-600 text-white rounded-lg hover:bg-blue-700 transition-colors"
  >
    ＋ 加入自选
  </button>
  <button
    type="button"
    onClick={() => console.log('设置提醒', event.id)}
    className="flex-1 px-3 py-2 text-xs font-medium border border-slate-300 bg-white text-slate-700 rounded-lg hover:bg-slate-50 transition-colors"
  >
    🔔 设置提醒
  </button>
  <button
    type="button"
    onClick={() => console.log('分享', event.id)}
    className="px-3 py-2 text-xs font-medium border border-slate-300 bg-white text-slate-700 rounded-lg hover:bg-slate-50 transition-colors"
  >
    ↗
  </button>
</div>
```

---

## 完整实现要求

1. 在组件内部用 `useState('overview')` 管理 `activeTab`（**仅内部状态，不向上传递**）
2. TABS 数组定义：
```js
const DETAIL_TABS = [
  { id: 'overview', label: '概览' },
  { id: 'scoring', label: '评分' },
  { id: 'history', label: '历史' },
  { id: 'timeline', label: '时间线' },
];
```
3. 整体外层容器保持：`bg-white rounded-xl border border-slate-200 shadow-sm p-5`
4. 内容区加 `min-h-[400px]`，防止 tab 切换时高度跳动
5. loading 和 !event 的空状态保持不变
6. 所有现有的数据安全兜底（`?? []`、`?? {}` 等）**必须保留**

---

## 验收标准

- [ ] 4 个 Tab 可正常切换，内容区域正确显示
- [ ] Tab 切换时不触发任何 API 请求
- [ ] 操作按钮 console.log 正确输出 event.id
- [ ] 时间线有竖向连线装饰
- [ ] `npm run build` 无报错
