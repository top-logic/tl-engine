// react-src/controls/TLChart.tsx
import { React, rootClassName, useFill, useI18N, usePart } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import type { Chart as ChartJS } from 'chart.js';
import { Chart } from 'react-chartjs-2';
import './chart/registerPlugins';
import { useThemeDefaults } from './chart/useThemeDefaults';
import { useChartCallbacks } from './chart/useChartCallbacks';
import type { ClickActivity } from './chart/clickCursor';
import ChartTooltip from './chart/ChartTooltip';

const I18N_KEYS = {
  'js.chart.label': 'Chart',
  'js.chart.resetZoom': 'Reset zoom',
};

/**
 * React component that renders a Chart.js chart driven by server-side state.
 *
 * The chart has no height of its own: it spans the height its container offers.
 *
 * State from server:
 *  - chartConfig: any        - Clean Chart.js config (type, data, options)
 *  - interactions: any       - Interaction descriptor per dataset
 *  - activity: any           - Which data points and legend entries run a command when they are clicked now
 *  - zoomEnabled: boolean    - Whether zoom/pan is enabled
 *  - locale: string          - Language tag the numbers are formatted with, unless the options name a `locale`
 *  - error: string | null    - Error message to display instead of chart
 *  - noDataMessage: string | null - Message when no datasets
 *  - tooltipContent: any     - Tooltip HTML, made safe by the server, + position info
 */
const TLChart: React.FC<TLCellProps> = ({ controlId, state }) => {
  const chartRef = React.useRef<ChartJS | null>(null);

  const chartConfig = state.chartConfig as any;
  const interactions = state.interactions as any;
  const activity = state.activity as ClickActivity | null | undefined;
  const zoomEnabled = state.zoomEnabled as boolean;
  const locale = state.locale as string | undefined;
  const error = state.error as string | null;
  const noDataMessage = state.noDataMessage as string | null;
  const tooltipContent = state.tooltipContent as any;
  const i18n = useI18N(I18N_KEYS);
  const Button = usePart('Button');
  const rootClass = rootClassName(state, 'tl-chart', useFill(true));

  // Merge theme defaults: the categories, the separator and the secondary text of the theme, read in the browser; the
  // scales are painted by the plugin the themed config carries.
  const themedConfig = useThemeDefaults(chartConfig);

  // Build callbacks from interaction descriptor.
  const { callbacks, hasAnyTooltip, hasTooltip, onTooltip, onTooltipHide, tooltipPos, plugins } =
    useChartCallbacks(interactions, activity);

  // Merge options: config options + callbacks + zoom.
  // Start from config options only; merge callbacks individually to avoid clobbering plugins.
  const options = React.useMemo(() => {
    if (!themedConfig) return {};

    const base: any = { ...themedConfig.options };
    base.responsive = true;
    base.maintainAspectRatio = false;
    base.locale ??= locale;

    // Apply onClick callback directly (not via spread to avoid plugin clobbering).
    if (callbacks.onClick) {
      base.onClick = callbacks.onClick;
    }

    // Deep-merge legend callback into plugins.legend.
    if (callbacks.plugins?.legend) {
      base.plugins = {
        ...base.plugins,
        legend: { ...base.plugins?.legend, ...callbacks.plugins.legend },
      };
    }

    // Zoom/pan.
    if (zoomEnabled) {
      base.plugins = {
        ...base.plugins,
        zoom: {
          zoom: { wheel: { enabled: true }, pinch: { enabled: true }, mode: 'xy' as const },
          pan: { enabled: true, mode: 'xy' as const },
        },
      };
    }

    // External tooltip for server-side content, where the dataset of the first data point under the pointer names a
    // tooltip provider. The built-in tooltip is held back there by the plugin of the callbacks.
    if (hasAnyTooltip) {
      base.plugins = {
        ...base.plugins,
        tooltip: {
          ...base.plugins?.tooltip,
          // An animated tooltip reaches its place and its opacity only after it was handed to `external`.
          animations: false,
          external: (context: any) => {
            const tooltip = context.tooltip;
            const point = tooltip.dataPoints?.[0];
            if (tooltip.opacity !== 0 && hasTooltip(point?.datasetIndex)) {
              onTooltip(point.datasetIndex, point.dataIndex, tooltip.caretX, tooltip.caretY);
            } else {
              // The pointer left the data point, or is over one with the built-in tooltip.
              onTooltipHide();
            }
          },
        },
      };
    }

    return base;
  }, [themedConfig, callbacks, zoomEnabled, locale, hasAnyTooltip, hasTooltip, onTooltip, onTooltipHide]);

  // Error state.
  if (error) {
    return (
      <div id={controlId} className={rootClass}>
        <div className="tl-status tl-type-body" role="alert">{error}</div>
      </div>
    );
  }

  // No data.
  if (!themedConfig?.data?.datasets?.length && noDataMessage) {
    return (
      <div id={controlId} className={rootClass}>
        <div className="tl-status tl-type-body" role="status">{noDataMessage}</div>
      </div>
    );
  }

  // No config yet.
  if (!themedConfig) {
    return <div id={controlId} className={rootClass} />;
  }

  return (
    <div id={controlId} className={rootClass}>
      <Chart
        ref={chartRef}
        type={themedConfig.type}
        data={themedConfig.data}
        options={options}
        plugins={[...themedConfig.plugins, ...plugins]}
        role="img"
        aria-label={i18n['js.chart.label']}
      />
      {zoomEnabled && (
        <div className="tl-chart__zoom-reset">
          <Button
            label={i18n['js.chart.resetZoom']}
            display="label-only"
            appearance="secondary"
            onClick={() => chartRef.current?.resetZoom()}
          />
        </div>
      )}
      <ChartTooltip content={tooltipContent} position={tooltipPos} />
    </div>
  );
};

export default TLChart;
