import { describe, expect, it, vi } from 'vitest';
import { Chart } from 'react-chartjs-2';
import TLChart from './TLChart';

// What the chart hands to the chart library needs no rendering: the hooks of the bridge run as plain calls, an element
// is its type with its properties.
vi.mock('tl-react-bridge', () => ({
  React: {
    createElement: (type: unknown, props: object, ...children: unknown[]) => ({ type, props: { ...props, children } }),
    useCallback: (callback: unknown) => callback,
    useEffect: () => undefined,
    useLayoutEffect: () => undefined,
    useMemo: (create: () => unknown) => create(),
    useRef: (value: unknown) => ({ current: value }),
    useState: (value: unknown) => [value, () => undefined],
  },
  rootClassName: (_state: unknown, ...classes: string[]) => classes.filter(Boolean).join(' '),
  useFill: (fills: boolean) => (fills ? 'filling' : ''),
  useI18N: (texts: unknown) => texts,
  usePart: () => 'button',
  useTLCommand: () => () => undefined,
  useTokenSwitch: (read: () => unknown) => read(),
}));
vi.mock('react-chartjs-2', () => ({ Chart: () => null }));

/** The root element of a chart with the given options. */
function root(options: object = {}): any {
  const state = { locale: 'de-DE', chartConfig: { type: 'bar', data: { labels: ['a'], datasets: [{ data: [1] }] }, options } };
  return (TLChart as (props: object) => unknown)({ controlId: 'chart', state });
}

/** The options the chart library draws the chart with. */
function drawnOptions(options: object = {}): any {
  return [root(options).props.children].flat().find((child: any) => child?.type === Chart).props.options;
}

/** The plugins the chart library draws the chart with. */
function plugins(): any[] {
  return [root().props.children].flat().find((child: any) => child?.type === Chart).props.plugins;
}

describe('TLChart', () => {
  it('shows by the cursor what a click acts on, beside the colours of the theme', () => {
    expect(plugins().map((plugin) => plugin.id)).toEqual([expect.any(String), 'tlClickCursor']);
  });

  it('fills the height its container offers', () => {
    expect(root().props.className).toBe('tl-chart filling');
  });

  it('writes numbers in the format of the locale of the user', () => {
    expect(drawnOptions().locale).toBe('de-DE');
  });

  it('leaves the locale the options name', () => {
    expect(drawnOptions({ locale: 'en' }).locale).toBe('en');
  });
});
