import type { Chart, ChartEvent, LegendItem, Plugin } from 'chart.js';

/**
 * The elements of a chart whose click runs a command now, as the server tells them: an element is missing where its
 * dataset has no handler, and `false` while the rules of the command reject it.
 */
export interface ClickActivity {
  /** For each dataset, its data points. */
  points: boolean[][];
  /** The entries of the legend: the datasets, or the data points in a chart whose legend lists those. */
  legend: boolean[];
}

/** The cursor of the canvas over an element a click acts on. */
const CLICKABLE = 'pointer';

/** Shows the pointer cursor over the elements of one chart whose click runs a command. */
export interface ClickCursor {
  /** The plugin of the chart that follows the data point under the pointer. */
  plugin: Plugin;
  /** The `onHover` option of the legend. */
  onLegendHover(event: ChartEvent, item: LegendItem, legend: { chart: Chart }): void;
  /** The `onLeave` option of the legend. */
  onLegendLeave(event: ChartEvent, item: LegendItem, legend: { chart: Chart }): void;
  /** Takes over which elements are active, also for the element the pointer rests on. */
  update(activity: ClickActivity | null | undefined): void;
}

/** Creates the {@link ClickCursor} of a chart. */
export function createClickCursor(): ClickCursor {
  let activity: ClickActivity | null | undefined;
  let canvas: HTMLCanvasElement | null = null;
  let point: { datasetIndex: number; index: number } | undefined;
  let entry: LegendItem | undefined;

  /** Chart.js draws on the canvas, so there is no element to style: the canvas takes the cursor of what is drawn. */
  function show(): void {
    if (!canvas) return;
    const active = (point && activity?.points[point.datasetIndex]?.[point.index])
      // An entry stands for a dataset, or for a data point: only one of the two is set.
      || (entry && activity?.legend[entry.datasetIndex ?? entry.index ?? -1]);
    canvas.style.cursor = active ? CLICKABLE : '';
  }

  return {
    plugin: {
      id: 'tlClickCursor',
      afterEvent(chart, { inChartArea }) {
        // What a click runs `onClick` with: only one in the chart area does, and the handler takes the first element.
        point = inChartArea ? chart.getActiveElements()[0] : undefined;
        canvas = chart.canvas;
        show();
      },
    },
    onLegendHover(_event, item, { chart }) {
      entry = item;
      canvas = chart.canvas;
      show();
    },
    onLegendLeave() {
      entry = undefined;
      show();
    },
    update(next) {
      activity = next;
      show();
    },
  };
}
