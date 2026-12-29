# Codex Prompt #05 — TopNav 通知中心下拉面板

## 任务目标
将 TopNav 中的 🔔 占位按钮改造为**功能性通知中心下拉面板**，包含：
- 未读计数角标
- 下拉通知列表（3 种类型：信号、系统、价格）
- 全部已读 + 查看全部按钮
- 点击通知跳转对应 Tab

## 仓库上下文
- 修改文件：`frontend/src/components/TopNav.jsx`
- 新建文件：`frontend/src/components/NotificationDropdown.jsx`
- 禁止安装新依赖（原生 React 实现）
- Tailwind CSS v3

---

## 通知数据结构

```ts
interface Notification {
  id: string;
  type: 'signal' | 'system' | 'price';
  title: string;       // 主标题
  body: string;        // 副文本
  time: string;        // 相对时间，如"3分钟前"
  read: boolean;
  tabTarget?: string;  // 点击后跳转的 Tab id，如 'events'
  eventId?: string;    // 可选，点击后高亮的事件 id
}
```

---

## Mock 数据（初始化用）

```js
// frontend/src/components/NotificationDropdown.jsx 内部
const MOCK_NOTIFICATIONS = [
  {
    id: 'n1',
    type: 'signal',
    title: '新高分信号 · A 评级',
    body: '软银集团 · 管理层增持 · 评分 91',
    time: '3分钟前',
    read: false,
    tabTarget: 'events',
  },
  {
    id: 'n2',
    type: 'signal',
    title: '关注标的触发事件',
    body: '台积电 · 季度业绩超预期 · 评分 88',
    time: '12分钟前',
    read: false,
    tabTarget: 'events',
  },
  {
    id: 'n3',
    type: 'system',
    title: '数据源已更新',
    body: '美股 SEC EDGAR 已同步至 UTC+0 08:00',
    time: '1小时前',
    read: true,
    tabTarget: 'dashboard',
  },
  {
    id: 'n4',
    type: 'price',
    title: '价格触发提醒',
    body: 'AAPL 突破 $230，贴近您设置的目标价',
    time: '2小时前',
    read: true,
    tabTarget: 'watchlist',
  },
  {
    id: 'n5',
    type: 'signal',
    title: '新 M&A 事件入库',
    body: '三菱 UFJ · 收购要约 · 港股市场',
    time: '3小时前',
    read: true,
    tabTarget: 'events',
  },
];
```

---

## 通知类型图标与颜色

```js
const TYPE_CONFIG = {
  signal: { icon: '📡', dotColor: 'bg-blue-500',   bgColor: 'bg-blue-50'  },
  system: { icon: '⚙️', dotColor: 'bg-slate-400',  bgColor: 'bg-slate-50' },
  price:  { icon: '💰', dotColor: 'bg-amber-500',  bgColor: 'bg-amber-50' },
};
```

---

## NotificationDropdown 组件规范

### 文件：`frontend/src/components/NotificationDropdown.jsx`

```jsx
import { useState } from 'react';

// [Mock 数据 + TYPE_CONFIG 放在组件上方]

export default function NotificationDropdown({ onTabChange }) {
  const [open, setOpen] = useState(false);
  const [notifications, setNotifications] = useState(MOCK_NOTIFICATIONS);

  const unreadCount = notifications.filter((n) => !n.read).length;

  function markAllRead() {
    setNotifications((prev) => prev.map((n) => ({ ...n, read: true })));
  }

  function handleClick(notification) {
    // 标记为已读
    setNotifications((prev) =>
      prev.map((n) => n.id === notification.id ? { ...n, read: true } : n)
    );
    // 跳转 Tab
    if (notification.tabTarget && onTabChange) {
      onTabChange(notification.tabTarget);
    }
    setOpen(false);
  }

  return (
    <div className="relative">
      {/* 触发按钮 */}
      <button
        type="button"
        onClick={() => setOpen((prev) => !prev)}
        className="relative p-2 text-slate-400 hover:text-slate-700 rounded-md hover:bg-slate-100 transition-colors"
        aria-label="通知中心"
      >
        🔔
        {unreadCount > 0 && (
          <span className="absolute top-1 right-1 w-4 h-4 bg-red-500 text-white text-[9px] font-bold rounded-full flex items-center justify-center leading-none">
            {unreadCount > 9 ? '9+' : unreadCount}
          </span>
        )}
      </button>

      {/* 下拉面板 */}
      {open && (
        <>
          {/* 点击外部关闭的遮罩 */}
          <div
            className="fixed inset-0 z-40"
            onClick={() => setOpen(false)}
          />

          <div className="absolute right-0 top-full mt-2 w-80 bg-white rounded-xl border border-slate-200 shadow-xl z-50 overflow-hidden">
            {/* 头部 */}
            <div className="flex justify-between items-center px-4 py-3 border-b border-slate-100">
              <span className="text-sm font-semibold text-slate-900">
                通知
                {unreadCount > 0 && (
                  <span className="ml-2 text-xs bg-red-100 text-red-600 rounded-full px-1.5 py-0.5">
                    {unreadCount} 未读
                  </span>
                )}
              </span>
              {unreadCount > 0 && (
                <button
                  type="button"
                  onClick={markAllRead}
                  className="text-xs text-blue-500 hover:text-blue-700 transition-colors"
                >
                  全部已读
                </button>
              )}
            </div>

            {/* 通知列表 */}
            <div className="max-h-72 overflow-y-auto divide-y divide-slate-50">
              {notifications.length === 0 ? (
                <p className="text-center text-slate-400 text-sm py-8">暂无通知</p>
              ) : (
                notifications.map((notification) => {
                  const cfg = TYPE_CONFIG[notification.type] ?? TYPE_CONFIG.system;
                  return (
                    <button
                      key={notification.id}
                      type="button"
                      onClick={() => handleClick(notification)}
                      className={`w-full text-left flex gap-3 px-4 py-3 hover:bg-slate-50 transition-colors ${
                        !notification.read ? 'bg-blue-50/40' : ''
                      }`}
                    >
                      {/* 图标 */}
                      <span className={`shrink-0 w-8 h-8 rounded-full flex items-center justify-center text-sm ${cfg.bgColor}`}>
                        {cfg.icon}
                      </span>

                      {/* 文本 */}
                      <div className="flex-1 min-w-0">
                        <div className="flex items-start justify-between gap-1">
                          <p className={`text-xs font-semibold truncate ${
                            !notification.read ? 'text-slate-900' : 'text-slate-600'
                          }`}>
                            {notification.title}
                          </p>
                          {!notification.read && (
                            <span className={`shrink-0 w-1.5 h-1.5 rounded-full mt-1 ${cfg.dotColor}`} />
                          )}
                        </div>
                        <p className="text-xs text-slate-500 mt-0.5 truncate">{notification.body}</p>
                        <p className="text-xs text-slate-400 mt-0.5">{notification.time}</p>
                      </div>
                    </button>
                  );
                })
              )}
            </div>

            {/* 底部 */}
            <div className="px-4 py-2.5 border-t border-slate-100">
              <button
                type="button"
                onClick={() => { onTabChange?.('alerts'); setOpen(false); }}
                className="w-full text-center text-xs text-blue-500 hover:text-blue-700 transition-colors py-1"
              >
                查看全部通知 →
              </button>
            </div>
          </div>
        </>
      )}
    </div>
  );
}
```

---

## TopNav.jsx 修改

1. 导入 `NotificationDropdown`
2. 将现有 🔔 按钮替换为 `<NotificationDropdown onTabChange={onTabChange} />`

```jsx
// 修改前（TopNav.jsx 桌面端工具栏区域）
<button type="button" className="..." title="通知">🔔</button>

// 修改后
<NotificationDropdown onTabChange={onTabChange} />
```

---

## 关闭行为说明

- **点击通知**：标记已读 → 跳转目标 Tab → 关闭面板
- **点击「全部已读」**：全部标记 → 不关闭面板
- **点击「查看全部通知」**：跳转 alerts Tab → 关闭面板
- **点击面板外部遮罩**：关闭面板
- **按 Escape**（可选 bonus）：关闭面板

---

## 未来扩展接口（本次不实现，但设计时预留）

```js
// 未来从 API 加载真实通知
// GET /api/notifications?unread=true&limit=20
// 返回同样的 Notification[] 数据结构
// 在 NotificationDropdown 中替换 MOCK_NOTIFICATIONS 即可
```

---

## 验收标准

- [ ] 🔔 按钮点击弹出下拉面板
- [ ] 未读计数角标正确显示（最大 "9+"）
- [ ] 未读通知有蓝色背景 + 右上角蓝点
- [ ] 点击通知 → 标记已读 → 跳转对应 Tab → 关闭面板
- [ ] 「全部已读」点击后角标消失
- [ ] 点击面板外部自动关闭
- [ ] 「查看全部通知」跳转 alerts Tab
- [ ] 移动端：底部 Tab Bar 存在时，NotificationDropdown 不显示（`hidden md:block` 包裹）
- [ ] `npm run build` 无报错
