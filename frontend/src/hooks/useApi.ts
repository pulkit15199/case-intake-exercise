import { useState, useEffect, useCallback } from 'react';

export type ApiState<T> =
  | { status: 'loading' }
  | { status: 'success'; data: T }
  | { status: 'error'; error: string };

/**
 * Runs `fetcher` immediately and re-runs whenever `cacheKey` changes or
 * `retry()` is called.  The `fetcher` reference is intentionally NOT in
 * the effect dependency array — `cacheKey` is the trigger.
 */
export function useApi<T>(
  cacheKey: string,
  fetcher: () => Promise<T>,
): { state: ApiState<T>; retry: () => void } {
  const [rev, setRev] = useState(0);
  const [state, setState] = useState<ApiState<T>>({ status: 'loading' });

  useEffect(() => {
    let alive = true;
    setState({ status: 'loading' });
    fetcher().then(
      data => { if (alive) setState({ status: 'success', data }); },
      (err: unknown) => {
        if (alive) {
          setState({
            status: 'error',
            error: err instanceof Error ? err.message : String(err),
          });
        }
      },
    );
    return () => { alive = false; };
    // cacheKey and rev are the intentional triggers; fetcher is captured at call time.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [cacheKey, rev]);

  const retry = useCallback(() => setRev(r => r + 1), []);
  return { state, retry };
}
