# Codex Prompt #09 — AlertsTab：规则创建器（Mock）

## 任务目标
在 `AlertsTab.jsx` 增加一个本地可用的「提醒规则创建器」（Mock）：
1. 新增规则表单
2. 规则列表展示
3. 启用/停用切换
4. 删除规则

> 仅前端本地状态，不接后端，不改 API。

---

## 修改范围
- 文件：`frontend/src/components/tabs/AlertsTab.jsx`
- 保留 `AlertsPanel`、`BriefPanel` 现有展示

---

## 实现要求

### 1) 规则结构
```js
{
  id: string,
  market: 'ALL' | 'US' | 'JP' | 'CN' | 'HK',
  category: string,
  threshold: number,
  channel: 'Email' | 'Telegram' | 'Browser',
  enabled: boolean
}
```

### 2) 表单字段
- 市场 `select`
- 事件分类 `input`
- 评分阈值 `number`
- 通道 `select`
- 提交按钮「新增规则」

### 3) 交互
- 提交表单后追加到本地数组（ID 可用时间戳）
- 默认 `enabled: true`
- 每条规则支持：
  - 启用开关
  - 删除按钮

### 4) 布局建议
在页面标题下插入规则卡片：
```jsx
<section className="bg-white rounded-xl border border-slate-200 shadow-sm p-4 mb-5">
  ...
</section>
```
下方仍然渲染原有：
```jsx
<AlertsPanel alerts={alerts} />
<BriefPanel brief={brief} />
```

### 5) 空列表状态
当规则为空时：
```jsx
<p className="text-xs text-slate-400 py-4 text-center">暂无自定义规则，先创建一条吧。</p>
```

---

## 验收标准
- [ ] 可新增规则
- [ ] 规则可启用/停用
- [ ] 规则可删除
- [ ] 原有提醒面板与简报面板保留
- [ ] `npm run build` 无报错
