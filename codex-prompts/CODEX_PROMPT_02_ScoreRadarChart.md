# Codex Prompt #02 — 7 维评分雷达图（纯 SVG，零依赖）

## 任务目标
新建 `ScoreRadarChart.jsx` 组件，用**纯 SVG** 渲染 7 维评分雷达图。
在 `EventDetailCard.jsx` 的「评分」Tab 中，将现有进度条替换为雷达图 + 简洁数值列表的组合布局。

## 仓库上下文
- 框架：React 18 + Vite 5，Tailwind CSS v3
- 新建文件：`frontend/src/components/ScoreRadarChart.jsx`
- 修改文件：`frontend/src/components/EventDetailCard.jsx`（仅 Scoring Tab 内容）
- **禁止安装任何新 npm 包**（不得使用 recharts / d3 / visx）

---

## 数据结构

```js
// event.score 对象（来自 API，字段已稳定）
{
  tradability: 82,       // 可交易性   权重 18%
  timeliness: 90,        // 时效性     权重 20%
  certainty: 75,         // 确定性     权重 18%
  directionClarity: 88,  // 方向清晰度 权重 16%
  recurrence: 70,        // 历史复现度 权重 12%
  crowding: 60,          // 拥挤度折扣 权重  6%
  riskPremium: 80,       // 风险收益比 权重 10%
  total: 81,
  rating: 'A',
  actionLabel: '积极跟踪'
}
```

---

## ScoreRadarChart 组件规范

### 文件：`frontend/src/components/ScoreRadarChart.jsx`

#### Props
```ts
interface ScoreRadarChartProps {
  score: {
    tradability: number;
    timeliness: number;
    certainty: number;
    directionClarity: number;
    recurrence: number;
    crowding: number;
    riskPremium: number;
    total: number;
  };
  size?: number; // SVG 宽高，默认 220
}
```

#### 渲染规范

**SVG 坐标系：**
- viewBox: `0 0 {size} {size}`
- 中心点：`cx = cy = size / 2`
- 最大半径：`radius = size * 0.38`
- 7 个顶点均匀分布（360 / 7 度间隔），从正上方（-90°）开始顺时针

**背景网格（3 层同心多边形）：**
```jsx
// 绘制 3 层：25%、50%、75%、100% 半径的同心7边形
// 颜色：stroke="#e2e8f0" strokeWidth={1} fill="none"
// 最外层（100%）：stroke="#cbd5e1" strokeWidth={1.5}
```

**轴线（7 条从中心到顶点）：**
```jsx
// stroke="#e2e8f0" strokeWidth={1}
```

**数据多边形（评分区域）：**
```jsx
// 每个维度值 / 100 * radius 得到实际半径
// fill="rgba(37, 99, 235, 0.15)"  // blue-600 15% opacity
// stroke="#2563eb"                 // blue-600
// strokeWidth={2}
// strokeLinejoin="round"
```

**顶点标签：**
```jsx
// fontSize=10, fill="#64748b" (slate-500)
// 位置：顶点向外偏移 18px
// 7 个标签：['可交易性','时效性','确定性','方向清晰','历史复现','拥挤折扣','风险收益']
// 文字对齐：根据顶点位置动态设置 textAnchor（left/middle/right）
```

**顶点数值（小圆点 + 数值）：**
```jsx
// 每个顶点处绘制 r=3 的实心圆：fill="#2563eb"
// 在圆点旁显示数值（fontSize=9, fill="#1e40af"）
```

#### 实现代码框架

```jsx
import { useMemo } from 'react';

const AXES = [
  { key: 'tradability',     label: '可交易性' },
  { key: 'timeliness',      label: '时效性'   },
  { key: 'certainty',       label: '确定性'   },
  { key: 'directionClarity',label: '方向清晰' },
  { key: 'recurrence',      label: '历史复现' },
  { key: 'crowding',        label: '拥挤折扣' },
  { key: 'riskPremium',     label: '风险收益' },
];

export default function ScoreRadarChart({ score, size = 220 }) {
  const cx = size / 2;
  const cy = size / 2;
  const maxRadius = size * 0.38;
  const labelOffset = 18;
  const n = AXES.length;

  // 计算每个轴的角度（从 -90° 开始，顺时针）
  function getAngle(index) {
    return (index / n) * 2 * Math.PI - Math.PI / 2;
  }

  // 极坐标转笛卡尔
  function polarToCartesian(r, angle) {
    return {
      x: cx + r * Math.cos(angle),
      y: cy + r * Math.sin(angle),
    };
  }

  // 多边形 points 字符串（给定半径比例）
  function polygonPoints(ratio) {
    return AXES.map((_, i) => {
      const pt = polarToCartesian(maxRadius * ratio, getAngle(i));
      return `${pt.x},${pt.y}`;
    }).join(' ');
  }

  // 数据多边形（每个维度归一化）
  const dataPoints = useMemo(() => {
    return AXES.map((axis, i) => {
      const value = (score[axis.key] ?? 0) / 100;
      return polarToCartesian(maxRadius * value, getAngle(i));
    });
  }, [score, maxRadius]);

  const dataPolygon = dataPoints.map(pt => `${pt.x},${pt.y}`).join(' ');

  return (
    <svg
      viewBox={`0 0 ${size} ${size}`}
      width={size}
      height={size}
      aria-label="事件评分雷达图"
    >
      {/* 背景同心多边形 */}
      {[0.25, 0.5, 0.75, 1].map((ratio) => (
        <polygon
          key={ratio}
          points={polygonPoints(ratio)}
          fill="none"
          stroke={ratio === 1 ? '#cbd5e1' : '#e2e8f0'}
          strokeWidth={ratio === 1 ? 1.5 : 1}
        />
      ))}

      {/* 轴线 */}
      {AXES.map((_, i) => {
        const end = polarToCartesian(maxRadius, getAngle(i));
        return (
          <line
            key={i}
            x1={cx} y1={cy}
            x2={end.x} y2={end.y}
            stroke="#e2e8f0"
            strokeWidth={1}
          />
        );
      })}

      {/* 数据多边形 */}
      <polygon
        points={dataPolygon}
        fill="rgba(37, 99, 235, 0.15)"
        stroke="#2563eb"
        strokeWidth={2}
        strokeLinejoin="round"
      />

      {/* 顶点圆点 */}
      {dataPoints.map((pt, i) => (
        <circle key={i} cx={pt.x} cy={pt.y} r={3} fill="#2563eb" />
      ))}

      {/* 轴标签 + 数值 */}
      {AXES.map((axis, i) => {
        const angle = getAngle(i);
        const labelPt = polarToCartesian(maxRadius + labelOffset, angle);
        const value = score[axis.key] ?? 0;
        // 根据角度决定 textAnchor
        const anchor = Math.abs(Math.cos(angle)) < 0.1
          ? 'middle'
          : Math.cos(angle) > 0 ? 'start' : 'end';
        return (
          <g key={i}>
            <text
              x={labelPt.x}
              y={labelPt.y}
              fontSize={10}
              fill="#64748b"
              textAnchor={anchor}
              dominantBaseline="middle"
            >
              {axis.label}
            </text>
            <text
              x={labelPt.x}
              y={labelPt.y + 12}
              fontSize={9}
              fill="#1e40af"
              fontWeight="600"
              textAnchor={anchor}
              dominantBaseline="middle"
            >
              {value}
            </text>
          </g>
        );
      })}
    </svg>
  );
}
```

---

## EventDetailCard.jsx 中的 Scoring Tab 布局

在「评分」Tab 内容区，替换现有进度条列表：

```jsx
// Scoring Tab 布局
<div className="flex flex-col items-center gap-5">
  {/* 雷达图居中 */}
  <ScoreRadarChart score={score} size={220} />

  {/* 总分摘要 */}
  <div className="text-center">
    <strong className="text-3xl font-bold text-slate-900">{score.total}</strong>
    <span className="text-slate-400 text-sm ml-1">/ 100</span>
    <p className="text-xs text-slate-500 mt-1">{score.actionLabel}</p>
  </div>

  {/* 7 维数值列表（保留进度条作为补充，放在雷达图下方） */}
  <div className="w-full space-y-2">
    {SCORE_LABELS.map(([key, label]) => (
      <div key={key} className="flex items-center gap-2">
        <span className="text-xs text-slate-500 w-20 shrink-0">{label}</span>
        <div className="flex-1 h-1.5 bg-slate-100 rounded-full overflow-hidden">
          <div className="score-bar-fill h-full" style={{ width: `${score[key]}%` }} />
        </div>
        <span className="text-xs font-semibold text-slate-700 w-6 text-right">{score[key]}</span>
      </div>
    ))}
  </div>
</div>
```

---

## 验收标准

- [ ] `ScoreRadarChart.jsx` 纯 SVG 实现，无外部图表库依赖
- [ ] 雷达图在 220px × 220px 内渲染清晰，无截断
- [ ] 7 个顶点标签无重叠（label + 数值各占一行）
- [ ] 数据多边形颜色为蓝色半透明，边框 2px
- [ ] `npm run build` 无报错
- [ ] 在 Scoring Tab 中：雷达图居中 → 总分 → 数值进度条列表，顺序正确
