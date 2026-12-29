# Codex Prompt #10 — StrategyAndPricing：套餐对比与年付切换

## 任务目标
在 `StrategyAndPricing.jsx` 增加「套餐价格切换 + 推荐方案高亮 + 年付节省提示」能力：

1. 支持 `月付 / 年付` 切换
2. 套餐卡价格随切换实时变化
3. Pro 套餐保持「推荐」高亮
4. 年付模式显示 `省 XX%` 徽标

> 不新增依赖，不改后端 API，不改路由。

---

## 修改范围
- 文件：`frontend/src/components/StrategyAndPricing.jsx`
- 不修改：`frontend/src/services/api.js`

---

## 实现要求

### 1) 数据结构（组件内本地常量）
在组件内定义：

```jsx
const BILLING = {
  monthly: { label: '月付', suffix: '/月' },
  yearly: { label: '年付', suffix: '/年' },
}

const PLAN_CONFIG = [
  {
    id: 'free',
    name: 'Free',
    recommended: false,
    prices: { monthly: 0, yearly: 0 },
    features: ['延迟事件流', '基础筛选', '每日有限提醒'],
  },
  {
    id: 'pro',
    name: 'Pro',
    recommended: true,
    prices: { monthly: 39, yearly: 390 },
    savings: '省 17%',
    features: ['实时提醒', '事件评分', '高级筛选', '历史复盘'],
  },
  {
    id: 'team',
    name: 'Team',
    recommended: false,
    prices: { monthly: 149, yearly: 1490 },
    savings: '省 17%',
    features: ['多席位', 'API/Webhook', '导出与协作', '白标能力'],
  },
]
```

### 2) 组件状态

```jsx
const [billingCycle, setBillingCycle] = useState('monthly')
```

### 3) 切换控件
- 在价格区块标题行新增 Segmented Toggle：`月付` / `年付`
- 激活样式：`bg-blue-600 text-white`
- 未激活：`bg-slate-100 text-slate-600 hover:bg-slate-200`

### 4) 套餐卡渲染规则
- 每个套餐读取：`plan.prices[billingCycle]`
- `recommended === true` 的卡片使用高亮边框：`border-blue-500 shadow-md`
- 推荐角标：`推荐`
- 当 `billingCycle === 'yearly' && plan.savings` 时显示 `省 17%` 徽标

### 5) 价格显示格式
- 免费：显示 `¥0`
- 付费：显示 `¥{price}` + `suffix`
- 不引入国际化库，直接字符串拼接

---

## 交互与状态细节
- 切换计费周期后，所有套餐卡同步更新价格
- 推荐卡样式在两种周期下保持不变
- 年付切换时仅显示有 `savings` 的套餐徽标

---

## 验收标准
- [ ] 能在 `月付 / 年付` 间切换
- [ ] 价格数字随切换实时更新
- [ ] Pro 卡片始终高亮且有「推荐」标识
- [ ] 年付模式下显示 `省 XX%` 徽标
- [ ] 移动端（<=768px）卡片仍可单列正常显示
- [ ] `npm run build` 无报错

