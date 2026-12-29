import { useEffect } from 'react';
import AuthDialog from './components/AuthDialog';
import { useQuery } from './hooks/useQuery';
import { routeTo, useRoute } from './hooks/useRoute';
import { useSession } from './hooks/useSession';
import AccountPage from './pages/AccountPage';
import AlertsPage from './pages/AlertsPage';
import CalendarPage from './pages/CalendarPage';
import EventsPage from './pages/EventsPage';
import PlansPage from './pages/PlansPage';
import ReviewPage from './pages/ReviewPage';
import TodayPage from './pages/TodayPage';
import ToolsPage from './pages/ToolsPage';
import UnsubscribePage from './pages/UnsubscribePage';

const NAVIGATION = [
  { page: 'today', label: '今日' },
  { page: 'events', label: '事件' },
  { page: 'calendar', label: '日历' },
  { page: 'alerts', label: '提醒' },
  { page: 'tools', label: '工具' },
];
const PAGES = {
  today: TodayPage,
  events: EventsPage,
  calendar: CalendarPage,
  alerts: AlertsPage,
  tools: ToolsPage,
  plans: PlansPage,
  account: AccountPage,
  review: ReviewPage,
  unsubscribe: UnsubscribePage,
};
const TITLES = {
  events: '事件', calendar: '公告日历', alerts: '提醒', tools: '并购套利计算器与研究工具', plans: '套餐', account: '账户', review: '复核', unsubscribe: '停止接收邮件',
};
const HOME_TITLE = document.title;
/** Pages the backend writes for readers and search engines; plain links, so crawlers can follow them. */
const PUBLIC_LINKS = [
  ['/events', '最新公告'],
  ['/types/m-and-a', '并购与要约'],
  ['/types/buyback', '股份回购'],
  ['/types/earnings', '财报与指引'],
  ['/types/shareholder', '股东变动'],
];
const PLAN_NAMES = { free: 'Free', pro: 'Pro', desk: 'Desk' };

function NavLinks({ current, unread, className }) {
  return NAVIGATION.map(({ page, label }) => (
    <a key={page} href={routeTo(page)} aria-current={current === page ? 'page' : undefined} className={className}>
      {label}
      {page === 'alerts' && unread > 0 && (
        <span className="ml-1 rounded-full bg-hot px-1.5 text-xs font-semibold tabular-nums text-on-hot" aria-label={`${unread} 条未读`}>
          {unread > 99 ? '99+' : unread}
        </span>
      )}
    </a>
  ));
}

export default function App() {
  const { page, params, go } = useRoute();
  const { user, ready, reviewer, scope, authMode, openAuth } = useSession();
  const Page = PAGES[page] ?? TodayPage;
  const unread = useQuery(user ? '/api/v1/notifications?limit=1' : null, { refreshMs: 60000, scope });

  useEffect(() => {
    document.title = TITLES[page] ? `${TITLES[page]} | Event Alpha` : HOME_TITLE;
  }, [page]);

  // Stripe returns to /?checkout=...&order=...
  useEffect(() => {
    const search = new URLSearchParams(window.location.search);
    if (search.has('checkout')) {
      const target = routeTo('account', { checkout: search.get('checkout'), order: search.get('order') });
      window.history.replaceState(null, '', window.location.pathname);
      window.location.hash = target;
    }
  }, []);

  return (
    <div className="flex min-h-full flex-col">
      <a href="#main" onClick={(event) => { event.preventDefault(); document.getElementById('main').focus(); }} className="btn sr-only left-2 top-2 z-50 focus:not-sr-only focus:absolute">
        跳到正文
      </a>
      <header className="sticky top-0 z-20 border-b border-line bg-panel">
        <div className="mx-auto flex h-14 max-w-[1440px] items-center gap-6 px-4">
          <a href={routeTo('today')} className="whitespace-nowrap text-base font-bold tracking-tight">Event Alpha</a>
          <nav aria-label="主导航" className="hidden h-full gap-1 md:flex">
            <NavLinks
              current={page}
              unread={unread.data?.unreadCount}
              className="flex items-center border-b-2 border-transparent px-3 font-medium text-muted hover:text-ink aria-[current=page]:border-accent aria-[current=page]:text-ink"
            />
          </nav>
          <div className="ml-auto flex items-center gap-2">
            {reviewer && <a href={routeTo('review')} aria-current={page === 'review' ? 'page' : undefined} className="btn">复核</a>}
            {ready && (user ? (
              <a href={routeTo('account')} aria-current={page === 'account' ? 'page' : undefined} className="btn max-w-[14rem]">
                <span className="truncate">{user.nickname}</span>
                <span className="rounded bg-accent-soft px-1.5 text-xs text-accent">{PLAN_NAMES[user.plan]}</span>
              </a>
            ) : (
              <button type="button" className="btn" onClick={() => openAuth('login')}>登录</button>
            ))}
            {ready && (!user || user.plan === 'free') && (
              <a href={routeTo('plans', { from: 'header' })} className="btn btn-primary">套餐</a>
            )}
          </div>
        </div>
      </header>

      <main id="main" tabIndex={-1} className="mx-auto w-full max-w-[1440px] flex-1 px-3 py-4 outline-none sm:px-4 sm:py-5">
        {ready && <Page params={params} go={go} onNotificationsChange={unread.reload} />}
      </main>

      <footer className="border-t border-line px-4 py-4 pb-20 text-center text-xs text-muted md:pb-4">
        <nav aria-label="公告分类" className="mb-2 flex flex-wrap justify-center gap-x-4 gap-y-1">
          {PUBLIC_LINKS.map(([path, label]) => <a key={path} href={path} className="py-1 hover:underline">{label}</a>)}
        </nav>
        公开披露信息的整理与检索，不构成投资建议。一切以官方原文为准。 <a href="/methods" className="hover:underline">计算方法和数据来源</a>
      </footer>

      <nav aria-label="主导航" className="fixed inset-x-0 bottom-0 z-20 grid grid-cols-5 border-t border-line bg-panel pb-[env(safe-area-inset-bottom)] md:hidden">
        <NavLinks
          current={page}
          unread={unread.data?.unreadCount}
          className="flex min-h-[52px] items-center justify-center border-t-2 border-transparent font-medium text-muted aria-[current=page]:border-accent aria-[current=page]:text-ink"
        />
      </nav>
      {authMode && <AuthDialog />}
    </div>
  );
}
