# Codex Prompt #04 — 移动端 Bottom Tab Bar

## 任务目标
在移动端（`< md` 即 < 768px）将顶部 `<select>` 下拉导航替换为**固定底部 Tab Bar**（iOS/Android 原生应用标准模式）。
桌面端（`>= md`）顶部 Tab 保持不变。

## 仓库上下文
- 修改文件：`frontend/src/components/TopNav.jsx`
- 新建文件：`frontend/src/components/BottomTabBar.jsx`
- 修改文件：`frontend/src/App.jsx`（仅添加 pb-16 以避免内容被底栏遮挡）
- Tailwind CSS v3，禁止安装新依赖

---

## 现有 TopNav.jsx 移动端代码（需删除的部分）

```jsx
// 需删除：
<div className="ml-auto md:hidden">
  <select
    value={activeTab}
    onChange={(event) => onTabChange(event.target.value)}
    className="..."
  >
    {TABS.map(...)}
  </select>
</div>

<div className="mt-3 md:hidden">
  <input ... /> {/* 搜索框 */}
</div>
```

---

## BottomTabBar 组件规范

### 文件：`frontend/src/components/BottomTabBar.jsx`

```jsx
// Tab 定义（与 TopNav.jsx 保持一致）
const TABS = [
  { id: 'dashboard', label: '总览',  icon: '📊' },
  { id: 'events',    label: '事件流', icon: '📡' },
  { id: 'calendar',  label: '日历',  icon: '📅' },
  { id: 'watchlist', label: '自选',  icon: '👁' },
  { id: 'alerts',    label: '提醒',  icon: '🔔' },
  { id: 'strategy',  label: '策略',  icon: '📋' },
];
```

### UI 规范

```
┌─────────────────────────────────────────────────┐
│  📊   📡   📅   👁   🔔   📋                     │
│ 总览  事件 日历 自选 提醒 策略                    │
└─────────────────────────────────────────────────┘
```

**容器：**
```jsx
<nav className="md:hidden fixed bottom-0 left-0 right-0 z-50 bg-white border-t border-slate-200 safe-area-pb">
  <div className="flex">
    {/* 6 个 tab 按钮 */}
  </div>
</nav>
```

**每个 Tab 按钮：**
```jsx
<button
  key={tab.id}
  type="button"
  onClick={() => onTabChange(tab.id)}
  className={`flex-1 flex flex-col items-center justify-center py-2 gap-0.5 transition-colors ${
    activeTab === tab.id
      ? 'text-blue-600'
      : 'text-slate-400 hover:text-slate-600'
  }`}
>
  <span className="text-lg leading-none">{tab.icon}</span>
  <span className="text-[10px] font-medium leading-none">{tab.label}</span>
  {/* 激活指示器（顶部细线） */}
  {activeTab === tab.id && (
    <span className="absolute top-0 left-1/2 -translate-x-1/2 w-6 h-0.5 bg-blue-600 rounded-full" />
  )}
</button>
```

每个按钮需要 `relative` 定位以支持激活指示器：
```jsx
className={`relative flex-1 flex flex-col items-center justify-center py-2 gap-0.5 ...`}
```

---

## 完整 BottomTabBar.jsx 实现

```jsx
const TABS = [
  { id: 'dashboard', label: '总览',  icon: '📊' },
  { id: 'events',    label: '事件',  icon: '📡' },
  { id: 'calendar',  label: '日历',  icon: '📅' },
  { id: 'watchlist', label: '自选',  icon: '👁' },
  { id: 'alerts',    label: '提醒',  icon: '🔔' },
  { id: 'strategy',  label: '策略',  icon: '📋' },
];

export default function BottomTabBar({ activeTab, onTabChange }) {
  return (
    <nav className="md:hidden fixed bottom-0 left-0 right-0 z-50 bg-white border-t border-slate-200"
         style={{ paddingBottom: 'env(safe-area-inset-bottom)' }}>
      <div className="flex">
        {TABS.map((tab) => (
          <button
            key={tab.id}
            type="button"
            onClick={() => onTabChange(tab.id)}
            className={`relative flex-1 flex flex-col items-center justify-center py-2 gap-0.5 transition-colors min-h-[52px] ${
              activeTab === tab.id
                ? 'text-blue-600'
                : 'text-slate-400 hover:text-slate-600'
            }`}
          >
            {activeTab === tab.id && (
              <span className="absolute top-0 left-1/2 -translate-x-1/2 w-8 h-0.5 bg-blue-600 rounded-full" />
            )}
            <span className="text-lg leading-none">{tab.icon}</span>
            <span className="text-[10px] font-medium leading-none">{tab.label}</span>
          </button>
        ))}
      </div>
    </nav>
  );
}
```

---

## TopNav.jsx 修改

1. **删除**移动端 `<select>` 下拉块（`md:hidden` 的 select）
2. **删除**移动端搜索框块（`mt-3 md:hidden` 的 input）
3. **保留**桌面端搜索框（`hidden md:flex` 的 input）
4. **添加** `BottomTabBar` 导入和渲染（见下）

修改后的 TopNav.jsx 结构：
```jsx
import BottomTabBar from './BottomTabBar';

export default function TopNav({ activeTab, onTabChange, query, onQueryChange }) {
  return (
    <>
      <header className="sticky top-0 z-50 bg-white border-b border-slate-200 shadow-sm">
        <div className="max-w-screen-xl mx-auto px-4 md:px-6 py-3">
          <div className="flex items-center gap-3">
            {/* Logo */}
            <span className="font-bold text-blue-600 text-lg tracking-tight shrink-0">⚡ Event Alpha</span>

            {/* 桌面端 Tabs */}
            <nav className="hidden md:flex gap-1">
              {/* ...现有桌面 tab 按钮... */}
            </nav>

            {/* 桌面端右侧工具栏 */}
            <div className="ml-auto hidden md:flex items-center gap-3">
              {/* 搜索框 + 通知 + 帮助 */}
            </div>

            {/* 移动端：仅显示搜索图标 or 搜索框 */}
            <div className="ml-auto md:hidden">
              <input
                type="search"
                placeholder="搜索…"
                value={query}
                onChange={(e) => onQueryChange(e.target.value)}
                className="w-40 px-3 py-1.5 text-sm border border-slate-300 rounded-lg bg-white text-slate-900 focus:outline-none focus:ring-2 focus:ring-blue-500"
              />
            </div>
          </div>
        </div>
      </header>

      {/* 移动端底部 Tab Bar */}
      <BottomTabBar activeTab={activeTab} onTabChange={onTabChange} />
    </>
  );
}
```

---

## App.jsx 修改

在 `<main>` 元素添加移动端底部内边距，防止内容被底栏遮挡：

```jsx
// 修改前
<main className="max-w-screen-xl mx-auto px-4 md:px-6 py-6">

// 修改后
<main className="max-w-screen-xl mx-auto px-4 md:px-6 py-6 pb-20 md:pb-6">
```

---

## tailwind.config.js — safe-area 支持（可选）

如需 iOS 刘海屏支持，在 tailwind.config.js 中添加：
```js
theme: {
  extend: {
    padding: {
      'safe-bottom': 'env(safe-area-inset-bottom)',
    }
  }
}
```

或直接使用内联 style（已在上方实现中采用此方案）。

---

## 验收标准

- [ ] 移动端（< 768px）：底部固定 Tab Bar，6 个 Tab 均匀分布
- [ ] 激活 Tab：图标 + 文字变蓝，顶部有蓝色细线
- [ ] 切换 Tab 正常工作，不影响内容区
- [ ] 移动端顶部 `<select>` 下拉**已删除**
- [ ] 桌面端（>= 768px）：Bottom Tab Bar 隐藏，顶部 Tab 正常
- [ ] 内容区不被底栏遮挡（`pb-20 md:pb-6`）
- [ ] iOS safe-area 适配（env(safe-area-inset-bottom)）
- [ ] `npm run build` 无报错
