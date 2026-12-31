import { beforeEach, describe, expect, it } from 'vitest';
import { createClickCursor, type ClickCursor } from './clickCursor';

let cursor: ClickCursor;
let chart: any;

/** Moves the pointer onto the given data points, in or outside of the chart area. */
function move(elements: object[], inChartArea = true): void {
  chart.getActiveElements = () => elements;
  (cursor.plugin.afterEvent as Function)(chart, { event: { type: 'mousemove' }, inChartArea }, {});
}

function shown(): string {
  return chart.canvas.style.cursor;
}

describe('the cursor of a chart', () => {
  beforeEach(() => {
    chart = { canvas: { style: { cursor: '' } } };
    cursor = createClickCursor();
    cursor.update({ points: [[], [true, false]], legend: [false, true] });
  });

  it('is a pointer over the data points a click acts on, and nowhere else', () => {
    move([{ datasetIndex: 1, index: 0 }]);
    expect(shown()).toBe('pointer');
    move([{ datasetIndex: 1, index: 1 }]);
    expect(shown()).toBe('');
    move([{ datasetIndex: 1, index: 0 }]);
    move([{ datasetIndex: 0, index: 0 }]);
    expect(shown()).toBe('');
    move([{ datasetIndex: 1, index: 0 }]);
    move([]);
    expect(shown()).toBe('');
  });

  it('follows the first of several data points, the one a click names', () => {
    move([{ datasetIndex: 1, index: 1 }, { datasetIndex: 1, index: 0 }]);
    expect(shown()).toBe('');
    move([{ datasetIndex: 1, index: 0 }, { datasetIndex: 1, index: 1 }]);
    expect(shown()).toBe('pointer');
  });

  it('is the normal one outside of the chart area', () => {
    const point = { datasetIndex: 1, index: 0 };
    move([point]);
    move([point], false);
    expect(shown()).toBe('');
  });

  it.each([
    ['dataset', { datasetIndex: 1 }, { datasetIndex: 0 }],
    ['data point', { index: 1 }, { index: 0 }],
  ])('is a pointer over an active entry of the legend standing for a %s', (_kind, active: any, inactive: any) => {
    cursor.onLegendHover({} as any, active, { chart });
    move([], false);
    expect(shown()).toBe('pointer');
    cursor.onLegendLeave({} as any, active, { chart });
    expect(shown()).toBe('');
    cursor.onLegendHover({} as any, inactive, { chart });
    expect(shown()).toBe('');
  });

  it('follows a change of the activity while the pointer rests', () => {
    move([{ datasetIndex: 1, index: 0 }]);
    cursor.update({ points: [[], [false, false]], legend: [] });
    expect(shown()).toBe('');
    cursor.update({ points: [[], [true, false]], legend: [] });
    expect(shown()).toBe('pointer');
    cursor.update(null);
    expect(shown()).toBe('');
  });
});
