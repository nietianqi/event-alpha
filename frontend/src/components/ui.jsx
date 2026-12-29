import { useEffect, useRef } from 'react';

const RATING_STYLES = {
  A: 'bg-hot text-on-hot',
  B: 'bg-warm text-on-warm',
  C: 'bg-sunken text-ink ring-1 ring-inset ring-line',
  D: 'bg-transparent text-muted ring-1 ring-inset ring-line',
};

export function ScoreBadge({ score, large = false }) {
  return (
    <span
      title={`优先级 ${score.total} 分，${score.rating} 级（${score.actionLabel}）`}
      className={`inline-flex shrink-0 items-center justify-center rounded font-semibold tabular-nums ${
        large ? 'h-12 w-14 text-2xl' : 'h-6 w-9 text-[13px]'
      } ${RATING_STYLES[score.rating]}`}
    >
      {score.total}
    </span>
  );
}

export function Tag({ children, tone = 'plain' }) {
  const tones = {
    plain: 'bg-sunken text-muted',
    accent: 'bg-accent-soft text-accent',
    warm: 'bg-warm text-on-warm',
  };
  return <span className={`inline-flex items-center whitespace-nowrap rounded px-1.5 py-0.5 text-xs ${tones[tone]}`}>{children}</span>;
}

/** Leads to the formula, the data source and the limits of a figure. */
export function MethodLink({ to, children = '计算方法' }) {
  return <a className="whitespace-nowrap text-accent hover:underline" href={`/methods#${to}`} target="_blank" rel="noreferrer">{children}</a>;
}

export function Notice({ children, tone = 'plain', action }) {
  const tones = { plain: 'border-line bg-sunken text-ink', danger: 'border-danger/40 bg-danger/10 text-danger' };
  return (
    <div role={tone === 'danger' ? 'alert' : 'status'} className={`flex flex-wrap items-center justify-between gap-x-4 gap-y-2 rounded-md border px-3 py-2 ${tones[tone]}`}>
      <span className="min-w-0">{children}</span>
      {action}
    </div>
  );
}

export function Empty({ title, children }) {
  return (
    <div className="px-4 py-12 text-center">
      <p className="font-medium">{title}</p>
      {children && <div className="mx-auto mt-1.5 max-w-md text-muted">{children}</div>}
    </div>
  );
}

/** Loading, error and empty handling shared by every list. */
export function QueryState({ query, children }) {
  if (query.data) {
    return (
      <>
        {query.error && <div className="p-3"><Notice tone="danger">刷新失败：{query.error.message}</Notice></div>}
        {children}
      </>
    );
  }
  if (query.error) {
    return (
      <div className="p-3">
        <Notice tone="danger" action={<button type="button" className="btn" onClick={query.reload}>重试</button>}>
          {query.error.message}
        </Notice>
      </div>
    );
  }
  return <p className="px-4 py-12 text-center text-muted" role="status">加载中…</p>;
}

export function Dialog({ title, onClose, children, side = false }) {
  const ref = useRef(null);
  useEffect(() => {
    const dialog = ref.current;
    dialog.showModal();
    return () => dialog.close();
  }, []);

  const shape = side
    ? 'ml-auto mr-0 my-0 h-dvh max-h-none w-full max-w-xl sm:border-l'
    : 'm-auto max-h-[92dvh] w-[calc(100%-24px)] max-w-md rounded-lg border';
  return (
    <dialog
      ref={ref}
      aria-label={title}
      onCancel={(event) => {
        event.preventDefault();
        onClose();
      }}
      onMouseDown={(event) => event.target === ref.current && onClose()}
      className={`${shape} border-line bg-panel p-0 text-ink backdrop:bg-black/50`}
    >
      <div className="flex h-full flex-col">
        <header className="flex items-center justify-between border-b border-line py-1.5 pl-4 pr-2">
          <h2 className="font-semibold">{title}</h2>
          <button type="button" className="btn btn-text" onClick={onClose}>关闭</button>
        </header>
        <div className="min-h-0 flex-1 overflow-y-auto">{children}</div>
      </div>
    </dialog>
  );
}

export function Field({ label, hint, children }) {
  return (
    <label className="block min-w-0">
      <span className="mb-1 block text-[13px] font-medium">{label}</span>
      {children}
      {hint && <span className="mt-1 block text-xs text-muted">{hint}</span>}
    </label>
  );
}

export function Select({ options, ...props }) {
  return (
    <select className="field" {...props}>
      {options.map((option) => <option key={option.code} value={option.code}>{option.label}</option>)}
    </select>
  );
}

export function Tabs({ items, value, onChange, label }) {
  return (
    <div role="tablist" aria-label={label} className="flex gap-5 overflow-x-auto border-b border-line px-4">
      {items.map((item) => (
        <button key={item.code} type="button" role="tab" aria-selected={item.code === value} className="tab" onClick={() => onChange(item.code)}>
          {item.label}
          {item.count !== undefined && <span className="tabular-nums text-muted">{item.count}</span>}
        </button>
      ))}
    </div>
  );
}

export function PageTitle({ title, children, actions }) {
  return (
    <div className="mb-4 flex flex-wrap items-end justify-between gap-3">
      <div className="min-w-0">
        <h1 className="text-xl font-semibold">{title}</h1>
        {children && <p className="mt-0.5 text-muted">{children}</p>}
      </div>
      {actions && <div className="flex flex-wrap gap-2">{actions}</div>}
    </div>
  );
}
