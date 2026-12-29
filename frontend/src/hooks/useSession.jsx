import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react';
import { api, getToken, setToken } from '../services/api';

const SessionContext = createContext(null);

export const useSession = () => useContext(SessionContext);

export function SessionProvider({ children }) {
  const [user, setUser] = useState(null);
  const [reviewer, setReviewer] = useState(false);
  const [ready, setReady] = useState(!getToken());
  const [authMode, setAuthMode] = useState(null);

  const refresh = useCallback(async () => {
    if (!getToken()) {
      setUser(null);
      return null;
    }
    try {
      const { user: current, reviewer: canReview } = await api.get('/api/auth/me');
      setUser(current);
      setReviewer(canReview);
      return current;
    } catch (error) {
      if (error.status === 401) {
        setToken(null);
        setUser(null);
      }
      return null;
    } finally {
      setReady(true);
    }
  }, []);

  useEffect(() => {
    refresh();
    // Picks up a plan that expired while the page stayed open.
    const timer = setInterval(refresh, 10 * 60 * 1000);
    return () => clearInterval(timer);
  }, [refresh]);

  const value = useMemo(() => ({
    user,
    ready,
    reviewer: Boolean(user) && reviewer,
    paid: Boolean(user && user.plan !== 'free'),
    /** Changes whenever the answers from the server would change. */
    scope: user ? `${user.id}:${user.plan}` : 'guest',
    setUser,
    refresh,
    authMode,
    openAuth: (mode = 'login') => setAuthMode(mode),
    closeAuth: () => setAuthMode(null),
    signIn: ({ token, user: signedIn }) => {
      setToken(token);
      setUser(signedIn);
      setAuthMode(null);
      refresh();
    },
    signOut: async () => {
      await api.logout().catch(() => {});
      setToken(null);
      setUser(null);
    },
  }), [user, ready, reviewer, refresh, authMode]);

  return <SessionContext.Provider value={value}>{children}</SessionContext.Provider>;
}
