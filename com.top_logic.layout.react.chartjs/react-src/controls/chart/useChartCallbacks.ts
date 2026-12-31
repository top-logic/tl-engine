// react-src/controls/chart/useChartCallbacks.ts
import { Chart as ChartJS, type Plugin } from 'chart.js';
import { BACKGROUND_COMMAND, React, useTLCommand } from 'tl-react-bridge';
import { createClickCursor, type ClickActivity } from './clickCursor';

interface DatasetInteraction {
  clickable: boolean;
  legendClickable: boolean;
  hasTooltip: boolean;
}

interface Interactions {
  datasets: DatasetInteraction[];
}

export interface TooltipPosition {
  x: number;
  y: number;
  visible: boolean;
  datasetIndex: number;
  index: number;
}

/**
 * What a click on an entry of the legend does in a chart of the given type without a handler: it hides or shows the
 * dataset, or the data point in a chart type whose legend lists the data points.
 */
function defaultLegendClick(type: string): (this: unknown, event: any, legendItem: any, legend: any) => void {
  const override = (ChartJS.overrides as any)[type]?.plugins?.legend?.onClick;
  return override ?? (ChartJS.defaults.plugins.legend.onClick as any);
}

/**
 * Creates Chart.js callback options based on the interaction descriptor, and the plugins showing by the cursor which
 * elements a click acts on now, and choosing between the built-in tooltip and the one of the server.
 */
export function useChartCallbacks(interactions: Interactions | null, activity?: ClickActivity | null) {
  const sendCommand = useTLCommand();

  const clickCursor = React.useMemo(createClickCursor, []);
  React.useEffect(() => clickCursor.update(activity), [clickCursor, activity]);

  const hasAnyClick = interactions?.datasets.some(d => d.clickable) ?? false;
  const hasAnyLegendClick = interactions?.datasets.some(d => d.legendClickable) ?? false;
  const hasAnyTooltip = interactions?.datasets.some(d => d.hasTooltip) ?? false;

  /** Whether the server provides the tooltips of the given dataset. */
  const hasTooltip = React.useCallback(
    (datasetIndex?: number) => interactions?.datasets[datasetIndex ?? -1]?.hasTooltip ?? false, [interactions]);

  // Holds the built-in tooltip back where the server provides one. The chart takes its plugins once, when it is created.
  const served = React.useRef(hasTooltip);
  React.useEffect(() => { served.current = hasTooltip; }, [hasTooltip]);
  const tooltipPlugin = React.useMemo<Plugin>(() => ({
    id: 'tlServerTooltip',
    beforeTooltipDraw: (_chart, { tooltip }) => !served.current(tooltip.dataPoints?.[0]?.datasetIndex),
  }), []);
  const plugins = React.useMemo(() => [clickCursor.plugin, tooltipPlugin], [clickCursor, tooltipPlugin]);

  // Local tooltip position state (updated by Chart.js external tooltip callback).
  const [tooltipPos, setTooltipPos] = React.useState<TooltipPosition>({ x: 0, y: 0, visible: false, datasetIndex: -1, index: -1 });

  const onClick = React.useCallback((_event: any, elements: any[]) => {
    if (elements.length > 0) {
      const { datasetIndex, index } = elements[0];
      sendCommand('elementClick', { datasetIndex, index, zone: 'datapoint' });
    }
  }, [sendCommand]);

  const onLegendClick = React.useCallback((event: any, legendItem: any, legend: any) => {
    defaultLegendClick(legend.chart.config.type).call(legend, event, legendItem, legend);

    // An entry stands for a dataset, or for a data point: only one of the two is set.
    const { datasetIndex, index } = legendItem;
    sendCommand('elementClick', { datasetIndex, index, zone: 'legend' });
  }, [sendCommand]);

  // Debounce tooltip requests.
  const tooltipTimer = React.useRef<number | null>(null);
  const onTooltip = React.useCallback((datasetIndex: number, dataIndex: number, x: number, y: number) => {
    // Update position and current data point immediately (no debounce for position).
    setTooltipPos({ x, y, visible: true, datasetIndex, index: dataIndex });

    if (tooltipTimer.current != null) {
      clearTimeout(tooltipTimer.current);
    }
    tooltipTimer.current = window.setTimeout(() => {
      sendCommand('tooltip', { datasetIndex, index: dataIndex }, BACKGROUND_COMMAND);
      tooltipTimer.current = null;
    }, 200);
  }, [sendCommand]);

  const onTooltipHide = React.useCallback(() => {
    if (tooltipTimer.current != null) {
      clearTimeout(tooltipTimer.current);
      tooltipTimer.current = null;
    }
    setTooltipPos(prev => (prev.visible ? { ...prev, visible: false } : prev));
  }, []);

  // Clean up pending tooltip timer when the component unmounts.
  React.useEffect(() => {
    return () => {
      if (tooltipTimer.current != null) {
        clearTimeout(tooltipTimer.current);
      }
    };
  }, []);

  const result = React.useMemo(() => {
    const callbacks: any = {};

    if (hasAnyClick) {
      callbacks.onClick = onClick;
    }

    if (hasAnyLegendClick) {
      callbacks.plugins = {
        legend: { onClick: onLegendClick, onHover: clickCursor.onLegendHover, onLeave: clickCursor.onLegendLeave },
      };
    }

    return { callbacks, hasAnyTooltip, hasTooltip, onTooltip, onTooltipHide };
  }, [hasAnyClick, hasAnyLegendClick, hasAnyTooltip, hasTooltip, onClick, onLegendClick, onTooltip, onTooltipHide, clickCursor]);

  // tooltipPos is returned separately so position changes don't
  // trigger re-creation of callbacks (which would re-render the chart).
  return { ...result, tooltipPos, plugins };
}
