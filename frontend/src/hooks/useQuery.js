import { useCallback, useEffect, useRef, useState } from 'react';
import { api } from '../services/api';

/** Loads a path and keeps the previous data on screen while a newer request runs. Pass null to skip. */
export function useQuery(path, { refreshMs, scope } = {}) {
  const [state, setState] = useState({ data: null, error: null, loading: Boolean(path) });
  const [round, setRound] = useState(0);
  const reload = useCallback(() => setRound((value) => value + 1), []);
  const lastScope = useRef(scope);

  useEffect(() => {
    if (!path) {
      setState({ data: null, error: null, loading: false });
      return undefined;
    }
    // Data that belongs to another account must not stay visible.
    const keep = lastScope.current === scope;
    lastScope.current = scope;
    const controller = new AbortController();
    setState((current) => ({ data: keep ? current.data : null, error: null, loading: true }));
    api.get(path, controller.signal).then(
      (data) => setState({ data, error: null, loading: false }),
      (error) => {
        if (!controller.signal.aborted) setState((current) => ({ ...current, error, loading: false }));
      },
    );
    return () => controller.abort();
  }, [path, round, scope]);

  useEffect(() => {
    if (!refreshMs || !path) return undefined;
    const timer = setInterval(() => {
      if (!document.hidden) reload();
    }, refreshMs);
    return () => clearInterval(timer);
  }, [refreshMs, path, reload]);

  const setData = useCallback((data) => setState({ data, error: null, loading: false }), []);
  return { ...state, reload, setData };
}
