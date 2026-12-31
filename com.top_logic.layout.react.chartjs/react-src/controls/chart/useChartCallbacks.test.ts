import { beforeEach, describe, expect, it, vi } from 'vitest';
import './registerPlugins';
import { useChartCallbacks } from './useChartCallbacks';

const { sendCommand } = vi.hoisted(() => ({ sendCommand: vi.fn() }));

// The hooks of the bridge run as plain calls.
vi.mock('tl-react-bridge', () => ({
  BACKGROUND_COMMAND: {},
  React: {
    useCallback: (callback: unknown) => callback,
    useEffect: (effect: () => unknown) => void effect(),
    useMemo: (create: () => unknown) => create(),
    useRef: (value: unknown) => ({ current: value }),
    useState: (value: unknown) => [value, () => undefined],
  },
  useTLCommand: () => sendCommand,
}));

/** A chart of the given type recording what the legend handler of the library does with it. */
function chart(type: string) {
  return {
    config: { type },
    hide: vi.fn(),
    show: vi.fn(),
    isDatasetVisible: vi.fn(() => true),
    toggleDataVisibility: vi.fn(),
    update: vi.fn(),
  };
}

/** Clicks the given entry in the legend of the given chart. */
function clickLegend(chart: object, legendItem: object) {
  const interactions = { datasets: [{ clickable: false, legendClickable: true, hasTooltip: false }] };
  useChartCallbacks(interactions).callbacks.plugins.legend.onClick({}, legendItem, { chart });
}

describe('useChartCallbacks', () => {
  beforeEach(() => sendCommand.mockClear());

  it('shows by the cursor which entries of the legend a click acts on', () => {
    const interactions = { datasets: [{ clickable: false, legendClickable: true, hasTooltip: false }] };
    const { legend } = useChartCallbacks(interactions, { points: [[]], legend: [true, false] }).callbacks.plugins;
    const hovered = { canvas: { style: { cursor: '' } } };

    legend.onHover({}, { datasetIndex: 0 }, { chart: hovered });
    expect(hovered.canvas.style.cursor).toBe('pointer');
    legend.onLeave({}, { datasetIndex: 0 }, { chart: hovered });
    expect(hovered.canvas.style.cursor).toBe('');
    legend.onHover({}, { datasetIndex: 1 }, { chart: hovered });
    expect(hovered.canvas.style.cursor).toBe('');
  });

  it.each(['bar', 'line'])('hides the dataset of an entry in the legend of a %s chart', (type) => {
    const clicked = chart(type);
    clickLegend(clicked, { datasetIndex: 2 });

    expect(clicked.hide).toHaveBeenCalledWith(2);
    expect(clicked.toggleDataVisibility).not.toHaveBeenCalled();
    expect(sendCommand).toHaveBeenCalledWith('elementClick', { datasetIndex: 2, index: undefined, zone: 'legend' });
  });

  it.each(['pie', 'doughnut', 'polarArea'])('hides the data point of an entry in the legend of a %s chart', (type) => {
    const clicked = chart(type);
    clickLegend(clicked, { index: 1 });

    expect(clicked.toggleDataVisibility).toHaveBeenCalledWith(1);
    expect(clicked.update).toHaveBeenCalled();
    expect(clicked.hide).not.toHaveBeenCalled();
    expect(sendCommand).toHaveBeenCalledWith('elementClick', { datasetIndex: undefined, index: 1, zone: 'legend' });
  });
});
