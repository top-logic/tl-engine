// react-src/controls/chart/ChartTooltip.tsx
import { React } from 'tl-react-bridge';
import type { TooltipPosition } from './useChartCallbacks';

interface TooltipContent {
  /** HTML that is safe to insert: a text is escaped, markup has passed the safety check of the server. */
  html: string;
  datasetIndex: number;
  index: number;
}

interface ChartTooltipProps {
  content: TooltipContent | null;
  position: TooltipPosition;
}

/**
 * Renders server-provided tooltip HTML on the surface of a popover (`tl-chart__tooltip`, chart.contract.md).
 * Position is tracked locally from Chart.js caret coordinates;
 * HTML content arrives asynchronously from the server via SSE.
 */
const ChartTooltip: React.FC<ChartTooltipProps> = ({ content, position }) => {
  if (!position.visible || !content || !content.html) return null;

  // Hide tooltip while waiting for server data for the new data point.
  if (content.datasetIndex !== position.datasetIndex || content.index !== position.index) return null;

  return (
    <div
      className="tl-popover tl-chart__tooltip tl-type-label"
      role="tooltip"
      style={{ left: position.x + 'px', top: (position.y - 10) + 'px' }}
      dangerouslySetInnerHTML={{ __html: content.html }}
    />
  );
};

export default ChartTooltip;
