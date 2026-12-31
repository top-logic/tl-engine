import { beforeEach, describe, expect, it, vi } from 'vitest';
import { Chart } from 'react-chartjs-2';
import TLChart from './TLChart';

const { sendCommand, setState } = vi.hoisted(() => ({ sendCommand: vi.fn(), setState: vi.fn() }));

// What the chart hands to the chart library needs no rendering: the hooks of the bridge run as plain calls, an element
// is its type with its properties.
vi.mock('tl-react-bridge', () => ({
  BACKGROUND_COMMAND: {},
  React: {
    createElement: (type: unknown, props: object, ...children: unknown[]) => ({ type, props: { ...props, children } }),
    useCallback: (callback: unknown) => callback,
    useEffect: () => undefined,
    useLayoutEffect: () => undefined,
    useMemo: (create: () => unknown) => create(),
    useRef: (value: unknown) => ({ current: value }),
    useState: (value: unknown) => [value, setState],
  },
  rootClassName: (_state: unknown, ...classes: string[]) => classes.filter(Boolean).join(' '),
  useFill: (fills: boolean) => (fills ? 'filling' : ''),
  useI18N: (texts: unknown) => texts,
  usePart: () => 'button',
  useTLCommand: () => sendCommand,
  useTokenSwitch: (read: () => unknown) => read(),
}));
vi.mock('react-chartjs-2', () => ({ Chart: () => null }));

/** The root element of a chart with the given options. */
function root(options: object = {}, interactions?: object): any {
  const chartConfig = { type: 'bar', data: { labels: ['a'], datasets: [{ data: [1] }] }, options };
  const state = { locale: 'de-DE', chartConfig, interactions };
  return (TLChart as (props: object) => unknown)({ controlId: 'chart', state });
}

/** The options the chart library draws the chart with. */
function drawnOptions(options: object = {}, interactions?: object): any {
  return [root(options, interactions).props.children].flat().find((child: any) => child?.type === Chart).props.options;
}

/** The plugins the chart library draws the chart with. */
function plugins(interactions?: object): any[] {
  return [root({}, interactions).props.children].flat().find((child: any) => child?.type === Chart).props.plugins;
}

describe('TLChart', () => {
  it('shows by the cursor what a click acts on, beside the colours of the theme', () => {
    expect(plugins().map((plugin) => plugin.id)).toEqual([expect.any(String), 'tlClickCursor', 'tlServerTooltip']);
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

describe('the tooltip of a chart where only the second dataset names a provider', () => {
  const interactions = { datasets: [false, true].map((hasTooltip) => ({ clickable: false, legendClickable: false, hasTooltip })) };

  /** The tooltip of the chart library standing at the given data points. */
  const at = (...datasets: number[]) =>
    ({ tooltip: { opacity: 1, caretX: 5, caretY: 6, dataPoints: datasets.map((datasetIndex) => ({ datasetIndex, dataIndex: 0 })) } });
  const tooltip = (options: object = {}) => drawnOptions(options, interactions).plugins.tooltip;

  /** The position of the tooltip of the server after the last change, starting from a visible one. */
  const position = () => {
    const change = setState.mock.lastCall![0];
    return typeof change === 'function' ? change({ visible: true, datasetIndex: 1, index: 0 }) : change;
  };

  beforeEach(() => {
    vi.useFakeTimers();
    vi.stubGlobal('window', globalThis);
    sendCommand.mockClear();
    setState.mockClear();
    return () => {
      vi.useRealTimers();
      vi.unstubAllGlobals();
    };
  });

  /** Whether the chart library draws its own tooltip. */
  const builtIn = (standing: object) => {
    const plugin = plugins(interactions).find(({ id }) => id === 'tlServerTooltip');
    return plugin.beforeTooltipDraw(null, standing) !== false;
  };

  it('is the built-in one for the other dataset', () => {
    expect(builtIn(at(0))).toBe(true);
    expect(builtIn(at(1))).toBe(false);

    tooltip().external(at(0));
    vi.runAllTimers();
    expect(sendCommand).not.toHaveBeenCalled();
  });

  it('is decided by the first of several data points', () => {
    expect(builtIn(at(0, 1))).toBe(true);
    expect(builtIn(at(1, 0))).toBe(false);
  });

  it('leaves it to the options whether there is a built-in one', () => {
    expect(tooltip().enabled).toBeUndefined();
    expect(tooltip({ plugins: { tooltip: { enabled: false } } }).enabled).toBe(false);
  });

  it('is asked for at the server for the dataset with the provider', () => {
    tooltip().external(at(1));
    expect(position()).toMatchObject({ visible: true, datasetIndex: 1, index: 0, x: 5, y: 6 });
    vi.runAllTimers();
    expect(sendCommand).toHaveBeenCalledWith('tooltip', { datasetIndex: 1, index: 0 }, expect.anything());
  });

  it.each([['another dataset', at(0)], ['no data point', { tooltip: { ...at(1).tooltip, opacity: 0 } }]])(
    'of the server goes when the pointer moves to %s', (_place, next) => {
      tooltip().external(at(1));
      tooltip().external(next);
      expect(position().visible).toBe(false);
    });
});
