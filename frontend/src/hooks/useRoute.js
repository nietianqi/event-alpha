import { useCallback, useEffect, useState } from 'react';
import { queryString } from '../services/api';

const read = () => {
  const [path, search = ''] = window.location.hash.replace(/^#\/?/, '').split('?');
  return { page: path || 'today', params: Object.fromEntries(new URLSearchParams(search)) };
};

export const routeTo = (page, params = {}) => `#/${page}${queryString(params)}`;

/** The address holds the page and its filters, so views can be bookmarked and the back button works. */
export function useRoute() {
  const [route, setRoute] = useState(read);

  useEffect(() => {
    const update = () => setRoute(read());
    window.addEventListener('hashchange', update);
    return () => window.removeEventListener('hashchange', update);
  }, []);

  const go = useCallback((page, params, { replace = false } = {}) => {
    const target = routeTo(page, params);
    if (replace) {
      window.history.replaceState(null, '', target);
      setRoute(read());
    } else {
      window.location.hash = target;
    }
  }, []);

  return { ...route, go };
}
