import {
  BACKGROUND_REPORT,
  React, useTLState, useTLCommand, useI18N, TLChild, useFill, useFillHost, FillProvider, FillBarrier, FlowRegion,
  useFlowRegion, useFlowHeight, startPointerDrag, rootClassName, stateAttr,
  separatorMove, separatorStep, movedSize, useElementWidth, useElementHeight, useElementMeasurement, useTokenPx,
  useDisplayClass, useTouchOnly, HeadOffer, useOfferedHead,
} from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';

const { useCallback, useRef } = React;

/** Command sending the sizes of the open panes after a splitter was moved, each in the unit of its pane. */
const UPDATE_SIZES_COMMAND = 'updateSizes';

/** Argument of {@link UPDATE_SIZES_COMMAND}: map of the control IDs of the open panes to their sizes. */
const SIZES_ARG = 'sizes';

/** Command giving the panes their configured sizes back. */
const RESET_SIZES_COMMAND = 'resetSizes';

/** The unit of a pane whose size is given in pixels; any other pane is sized in percent. */
const UNIT_PX = 'px';

/** The token giving the thickness of a handle (split.css). */
const HANDLE_TOKEN = '--tl-space-xs';

/** The thickness of a handle without a design system. */
const HANDLE_FALLBACK_PX = 8;

/** The token giving the height of a handle between panes below each other where a finger is the only pointer (split.css). */
const TOUCH_HANDLE_TOKEN = '--tl-size-touch-target';

/** The height of a handle for a finger without a design system. */
const TOUCH_HANDLE_FALLBACK_PX = 44;

/** The token giving the usable minimum height of filling content (layout.css), the height an open pane needs. */
const USABLE_HEIGHT_TOKEN = '--tl-size-11';

/** The height an open pane needs without a design system. */
const USABLE_HEIGHT_FALLBACK_PX = 160;

/** The state word of a collapsed pane that is a low row between the other panes (split.contract.md). */
const COLLAPSED_ROW = 'collapsed-row';

const I18N_KEYS = {
  'js.splitPanel.handle': 'Change the size of the areas',
};

interface ChildDescriptor {
  control: unknown;
  size: number;
  unit: string;
  minSize: number;
  scrolling: string;
  collapsed: boolean;
  /** Whether the pane left the layout, e.g. because its panel is shown in a window of its own; absent for false. */
  hidden?: boolean;
}

/**
 * The share of the area before a handle, in percent of the two areas beside it, as the weights of the server state
 * give it; `null` where the two are given in different units and no share can be read from them.
 */
function share(before: ChildDescriptor, after: ChildDescriptor): number | null {
  if (before.unit !== after.unit || before.size + after.size <= 0) {
    return null;
  }
  return Math.round((100 * before.size) / (before.size + after.size));
}

/**
 * The `flex` value a pane is rendered with.
 *
 * A pane sized in pixels keeps its size while there is room for it and shrinks in a container too small for it (down
 * to its minimum size, set as minimum width or height). The panes sized in percent share the rest, their sizes acting
 * as weights among each other.
 *
 * @param allCollapsed Whether all panes of the split panel are collapsed.
 * @param effectiveHorizontal Whether the panes are laid out side by side.
 */
function paneFlex(child: ChildDescriptor, allCollapsed: boolean, effectiveHorizontal: boolean): string {
  if (child.collapsed) {
    // All collapsed, one below the other: the collapsed panes share the height equally.
    return allCollapsed && !effectiveHorizontal ? '1 0 0%' : '0 0 auto';
  }
  return child.unit === UNIT_PX ? `0 1 ${child.size}px` : `${child.size} 1 0%`;
}

/**
 * Whether two neighbouring panes are separated by a handle: in a resizable split panel between two open panes.
 */
function hasHandle(resizable: boolean, before: ChildDescriptor, after: ChildDescriptor | undefined): boolean {
  return resizable && after !== undefined && !before.collapsed && !after.collapsed;
}

/**
 * The room in pixels the open panes of a split panel need along its axis: what each of them needs and the handles
 * between them.
 *
 * @param handleSize The thickness of a handle in pixels.
 * @param paneSize The room an open pane needs in pixels.
 */
function requiredSize(children: ChildDescriptor[], resizable: boolean, handleSize: number,
  paneSize: (child: ChildDescriptor) => number): number {
  let size = 0;
  children.forEach((child, i) => {
    if (!child.collapsed) {
      size += paneSize(child);
    }
    if (hasHandle(resizable, child, children[i + 1])) {
      size += handleSize;
    }
  });
  return size;
}

/** The minimum size of a pane in pixels, whether it is sized in pixels or in percent. */
function minimumSize(child: ChildDescriptor): number {
  return Math.max(0, child.minSize || 0);
}

/**
 * The height in pixels an open pane of a vertical split panel needs: the usable height of filling content, less for a
 * pane given a smaller size in pixels, but never less than its minimum size.
 */
function neededHeight(child: ChildDescriptor, usableHeight: number): number {
  return Math.max(minimumSize(child), child.unit === UNIT_PX ? Math.min(child.size, usableHeight) : usableHeight);
}

/** The summed height in pixels the collapsed panes of the given split panel are laid out with as rows. */
function collapsedHeight(split: HTMLElement): number {
  return [...split.querySelectorAll<HTMLElement>(`:scope > .tl-split__pane[data-tl-state~="${COLLAPSED_ROW}"]`)]
    .reduce((height, pane) => height + pane.offsetHeight, 0);
}

/**
 * The panes with the sizes measured in pixels, each converted to the unit of its pane: a pane in pixels gets its
 * measured size, a pane in percent its share of the summed sizes of the open panes in percent, scaled to a sum of
 * 100. A collapsed pane keeps its descriptor.
 *
 * @param pixels The size of each pane in pixels, in the order of the panes.
 */
function resized(children: ChildDescriptor[], pixels: number[]): ChildDescriptor[] {
  let percentPixels = 0;
  children.forEach((child, i) => {
    if (!child.collapsed && child.unit !== UNIT_PX) {
      percentPixels += pixels[i] ?? 0;
    }
  });
  return children.map((child, i) => {
    if (child.collapsed) {
      return child;
    }
    if (child.unit === UNIT_PX) {
      return { ...child, size: Math.round(pixels[i] ?? child.size) };
    }
    if (percentPixels <= 0) {
      return child;
    }
    return { ...child, size: Math.round((10000 * (pixels[i] ?? 0)) / percentPixels) / 100 };
  });
}

/**
 * A pane of a split panel: a bounded region (tl-region) that ends the fill chain. Rendered inside a FillBarrier, so
 * that the fill request of its content, which it follows, reaches no container.
 */
const SplitPane: React.FC<{
  id: string;
  /** Whether the pane is collapsed: to a narrow strip beside the other panes or to a low row between them. */
  collapsed: 'strip' | 'row' | false;
  style: React.CSSProperties;
  /** Whether the content of the pane stands in a flow region: the panes are stacked. */
  flowing: boolean;
  /** The visible height of the pane's split panel where it is the scrolling column, given to its flow region. */
  columnHeight: number | undefined;
  /**
   * The height in pixels the pane takes while its content fills, `0` for the height the design system gives it: in a
   * split panel stacked in a flow region the visible height of the scrolling column.
   */
  fillHeight: number;
  control: unknown;
}> = ({ id, collapsed, style, flowing, columnHeight, fillHeight, control }) => {
  const [fillClass, fillHost] = useFillHost();
  const paneStyle = fillClass !== '' && fillHeight > 0 ? { ...style, flex: `0 0 ${fillHeight}px` } : style;
  return (
    <div
      id={id}
      className="tl-split__pane tl-region"
      data-tl-state={stateAttr(collapsed === 'strip' && 'collapsed', collapsed === 'row' && COLLAPSED_ROW)}
      style={paneStyle}
    >
      <FillProvider host={fillHost}>
        <FlowRegion flowing={flowing} height={columnHeight}>
          <TLChild control={control} />
        </FlowRegion>
      </FillProvider>
    </div>
  );
};

/**
 * A split panel that arranges children along a single axis with resizable handles between them (tl-split).
 *
 * State:
 * - orientation: "horizontal" | "vertical"
 * - resizable: boolean
 * - children: ChildDescriptor[]
 *
 * A handle is a separator (role="separator"): dragged with the pointer, moved with the arrow keys by one step, with
 * Home and End to the smallest and the largest size of the pane before it, reset to the configured sizes by a double
 * click. The sizes of the open panes reach the server, each in the unit of its pane, when a drag ends and when a key
 * is released.
 *
 * Fills its container outside a flow region (see below): a pane sized in pixels keeps its size while there is room for
 * it, the panes sized in percent share the rest, and the handle between them has to span the available extent. Each
 * pane is a bounded region (tl-region) that ends the fill chain: it stretches a child of its own size to its height,
 * holds a filling child to exactly that height, and scrolls what does not fit into it.
 *
 * Where the room does not suffice for its panes, the split panel stacks them (`data-tl-state~="stacked"`): each pane
 * spans the full width, the split panel scrolls vertically from pane to pane, and there are no handles. This is the
 * case
 *
 * - in the compact display class (a phone), whatever the orientation, while at least two panes are open,
 * - for a horizontal split panel whose own width is less than its open panes need side by side: their minimum sizes and
 *   the handles between them,
 * - for a vertical split panel with at least two open panes whose own height is less than its panes need below each
 *   other: for an open pane the usable height of filling content (`--tl-size-11`) - or its size in pixels, where that
 *   is smaller - but at least its minimum size, the handles between the open panes, and the collapsed panes.
 *
 * A single open pane beside collapsed ones takes the room they leave, also on a phone. The panes are flow regions
 * (see FlowRegion): all their content stands in this one scrolling column. A split panel inside such a pane, at any
 * depth and of either orientation, stacks its panes as well (`data-tl-state~="stacked flowing"`): it does not fill,
 * is as high as its panes, and neither scrolls nor has handles. A table in the column shows all its rows. A pane
 * whose content fills (tl-fill) even so - a PDF viewer, a document frame, content without a natural height of its
 * own - is exactly as high as the visible area of the scrolling split panel (see useFlowHeight), any other pane as
 * high as its content. A collapsed pane stays collapsed and is as high as its content. The sizes of the panes stay
 * as they are: the panes get them back as soon as the room suffices again.
 *
 * A pane that left the layout (`hidden`) - its panel is shown in a browser window of its own - is not rendered: the
 * other panes share its room, as if it were not there. A split panel whose panes all left is not displayed and takes no
 * place (the server reports it hidden).
 *
 * A head offered to the split panel (see useHeadBar) goes to the pane that adjoins it at the top over the full width:
 * the first pane of panes below each other - in the scrolling column it names the page, the heads of the panes below
 * stay with them - and the only open pane beside collapsed ones. Of several panes side by side, none takes it.
 *
 * A split panel whose panes are all collapsed (`data-tl-state~="all-collapsed"`) is collapsed in the pane around it and
 * places its panes one below the other, sharing the height. A collapsed pane of a horizontal split panel is a narrow
 * strip (`data-tl-state~="collapsed"`): a minimized panel in it shows its title turned by 90 degrees and its restore
 * button, and so does every panel of a split panel collapsed into the strip - the panels of a vertical split panel
 * that are all minimized become the parts of one strip. Any other collapsed pane is a row as high as the title bar of its
 * minimized panel (`data-tl-state~="collapsed-row"`).
 */
const TLSplitPanel: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState();
  const sendCommand = useTLCommand();
  const i18n = useI18N(I18N_KEYS);
  // In a flow region, the split panel is as high as its stacked panes instead of filling.
  const flowing = useFlowRegion();
  // A split panel that is not displayed - all its panes left the layout - occupies no space and asks for none.
  const fillClass = useFill(state.hidden !== true, true);

  const orientation = state.orientation as string;
  const resizable = state.resizable === true;
  // A pane that left the layout takes no part in it: neither in the sizes, nor in the handles, nor in the collapse
  // state of the split panel.
  const children = ((state.children as ChildDescriptor[]) ?? []).filter(child => child.hidden !== true);
  const isHorizontal = orientation === 'horizontal';
  const allCollapsed = children.length > 0 && children.every(c => c.collapsed);
  // All collapsed, the split panel is itself collapsed in the pane around it: its panes stand one below the other,
  // whatever its orientation. In the narrow strip of a horizontal split panel around it, each is a part of the strip
  // with its title turned by 90 degrees (split.css); in the low row of a vertical one, each is its title bar.
  const effectiveHorizontal = !allCollapsed && isHorizontal;

  const containerRef = useRef<HTMLDivElement>(null);
  const width = useElementWidth(containerRef);
  const handleSize = useTokenPx(containerRef, HANDLE_TOKEN, HANDLE_FALLBACK_PX);
  const touchHandleSize = useTokenPx(containerRef, TOUCH_HANDLE_TOKEN, TOUCH_HANDLE_FALLBACK_PX);
  const usableHeight = useTokenPx(containerRef, USABLE_HEIGHT_TOKEN, USABLE_HEIGHT_FALLBACK_PX);
  const touchOnly = useTouchOnly();
  const compact = useDisplayClass() === 'compact';

  // A single open pane takes the room the collapsed ones leave. Stacked, it would be as high as the whole split panel
  // where its content fills, and push the collapsed ones out of sight.
  const severalOpen = children.filter(child => !child.collapsed).length > 1;

  // A width or height of 0 is no measurement (not laid out, hidden).
  const tooNarrow = isHorizontal && width > 0
    && width < requiredSize(children, resizable, handleSize, minimumSize);
  // The height of the split panel comes from its container, stacked or not, so the decision does not change what it is
  // made by. A collapsed pane is as high as its content in both arrangements.
  const tooLow = useElementMeasurement(containerRef, split => split.clientHeight > 0
    && split.clientHeight < collapsedHeight(split) + requiredSize(children, resizable,
      touchOnly ? touchHandleSize : handleSize, child => neededHeight(child, usableHeight)),
    false, !isHorizontal && severalOpen && !flowing && !compact);

  // In a flow region, the panes stack whatever the orientation and the room.
  const stacked = !allCollapsed && (flowing || tooNarrow || (severalOpen && (compact || tooLow)));

  // The scrolling column, a split panel stacked outside a flow region, gives its visible height to the flow regions of
  // its panes.
  const scrolling = stacked && !flowing;
  const columnHeight = useElementHeight(containerRef, scrolling);
  const flowHeight = useFlowHeight();

  /** The sizes moved by keys and not yet sent, in pixels per pane. */
  const keySizes = useRef<number[] | null>(null);

  const paneId = (index: number) => `${controlId}-pane-${index}`;

  const panes = useCallback((): HTMLElement[] => {
    const container = containerRef.current;
    return container ? [...container.querySelectorAll<HTMLElement>(':scope > .tl-split__pane')] : [];
  }, []);

  const measure = useCallback((): number[] =>
    panes().map(el => (isHorizontal ? el.offsetWidth : el.offsetHeight)), [panes, isHorizontal]);

  /**
   * Sends the sizes the panes have after a move, given in pixels, and gives the panes the sizing they are rendered
   * with for these sizes: the move wrote pixel sizes onto the elements, past the React rendering, which keeps them
   * wherever the sizes the server answers with render as before.
   */
  const commitSizes = useCallback((pixels: number[]) => {
    const sized = resized(children, pixels);
    const map: Record<string, number> = {};
    sized.forEach(child => {
      const ctrl = child.control as { controlId: string };
      if (!child.collapsed && ctrl?.controlId) {
        map[ctrl.controlId] = child.size;
      }
    });
    sendCommand(UPDATE_SIZES_COMMAND, { [SIZES_ARG]: map }, BACKGROUND_REPORT);
    const els = panes();
    sized.forEach((child, i) => {
      if (els[i]) els[i].style.flex = paneFlex(child, allCollapsed, effectiveHorizontal);
    });
  }, [children, sendCommand, panes, allCollapsed, effectiveHorizontal]);

  const computeChildStyle = (child: ChildDescriptor): React.CSSProperties => {
    if (stacked) {
      // The height comes from the design system (split.css): the visible height of the split panel for a pane with
      // filling content, the height of the content otherwise. A collapsed pane is as high as its content whatever it
      // holds: the title bar of its minimized panel.
      return child.collapsed
        ? { overflow: child.scrolling || 'auto', flex: '0 0 auto' }
        : { overflow: child.scrolling || 'auto' };
    }
    const style: React.CSSProperties = {
      overflow: child.scrolling || 'auto',
      flex: paneFlex(child, allCollapsed, effectiveHorizontal),
    };
    if (child.minSize > 0 && !child.collapsed) {
      style.minWidth = isHorizontal ? child.minSize : undefined;
      style.minHeight = !isHorizontal ? child.minSize : undefined;
    }
    return style;
  };

  const handlePointerDown = useCallback((e: React.PointerEvent, index: number) => {
    e.preventDefault();
    const els = panes();
    const sizes = measure();
    const before = els[index];
    const after = els[index + 1];
    // The sizing the panes are rendered with, to fall back on when the gesture is cancelled: the drag writes pixel
    // sizes onto the elements, past the React rendering.
    const flexBefore = before?.style.flex ?? '';
    const flexAfter = after?.style.flex ?? '';
    const startPos = isHorizontal ? e.clientX : e.clientY;
    const total = sizes[index] + sizes[index + 1];
    // The size of the pane before the handle at the press: each move places the handle at the pointer's distance from
    // the press position, measured from this size.
    const startBefore = sizes[index];
    const minBefore = children[index].minSize || 0;
    const minAfter = children[index + 1].minSize || 0;

    startPointerDrag(e, {
      cursor: isHorizontal ? 'col-resize' : 'row-resize',
      onMove: (moveEvent) => {
        const delta = (isHorizontal ? moveEvent.clientX : moveEvent.clientY) - startPos;
        const size = Math.min(total - minAfter, Math.max(minBefore, startBefore + delta));
        sizes[index] = size;
        sizes[index + 1] = total - size;
        if (before) before.style.flex = `0 0 ${size}px`;
        if (after) after.style.flex = `0 0 ${total - size}px`;
      },
      // A press that stayed where it was leaves the panes alone.
      onEnd: (_event, dragged) => {
        if (dragged) {
          commitSizes(sizes);
        }
      },
      onCancel: () => {
        if (before) before.style.flex = flexBefore;
        if (after) after.style.flex = flexAfter;
      },
    });
  }, [panes, measure, isHorizontal, children, commitSizes]);

  const handleKeyDown = useCallback((e: React.KeyboardEvent<HTMLElement>, index: number) => {
    const handle = e.currentTarget;
    const move = separatorMove(e.key, isHorizontal ? 'vertical' : 'horizontal', handle);
    if (!move) {
      return;
    }
    e.preventDefault();
    e.stopPropagation();
    const sizes = keySizes.current ?? measure();
    const total = sizes[index] + sizes[index + 1];
    const minBefore = children[index].minSize || 0;
    const maxBefore = Math.max(minBefore, total - (children[index + 1].minSize || 0));
    const size = movedSize(sizes[index], move, minBefore, maxBefore, separatorStep(handle));
    sizes[index] = size;
    sizes[index + 1] = total - size;
    keySizes.current = sizes;
    const els = panes();
    if (els[index]) els[index].style.flex = `0 0 ${size}px`;
    if (els[index + 1]) els[index + 1].style.flex = `0 0 ${total - size}px`;
    if (total > 0) {
      handle.setAttribute('aria-valuenow', String(Math.round((100 * size) / total)));
    }
  }, [isHorizontal, measure, panes, children]);

  /** Sends the sizes moved by keys; a lost key-up (focus left the handle) must not leave them behind. */
  const flushKeySizes = useCallback(() => {
    const sizes = keySizes.current;
    keySizes.current = null;
    if (sizes) {
      commitSizes(sizes);
    }
  }, [commitSizes]);

  const handleReset = useCallback(() => {
    sendCommand(RESET_SIZES_COMMAND);
  }, [sendCommand]);

  // A head offered to the split panel (see useHeadBar) belongs to the pane that adjoins it over the full width: the
  // first one of panes below each other, beside collapsed panes the only open one, whose strips have no head.
  const offered = useOfferedHead(controlId);
  const openPanes = children.filter(child => !child.collapsed);
  const topPane = stacked || !effectiveHorizontal ? children[0]
    : openPanes.length === 1 ? openPanes[0] : undefined;
  const topControl = (topPane?.control as { controlId?: string } | undefined)?.controlId ?? '';

  const elements: React.ReactElement[] = [];
  children.forEach((child, i) => {
    elements.push(
      <FillBarrier key={`child-${i}`}>
        <SplitPane
          id={paneId(i)}
          collapsed={child.collapsed && (effectiveHorizontal && !stacked ? 'strip' : 'row')}
          style={computeChildStyle(child)}
          flowing={stacked}
          columnHeight={scrolling ? columnHeight : undefined}
          fillHeight={flowing && stacked && !child.collapsed ? flowHeight : 0}
          control={child.control}
        />
      </FillBarrier>
    );

    // A handle between two panes that are both open, as long as they are side by side.
    if (!stacked && hasHandle(resizable, child, children[i + 1])) {
      elements.push(
        <div
          key={`handle-${i}`}
          className="tl-split__handle"
          role="separator"
          tabIndex={0}
          aria-orientation={isHorizontal ? 'vertical' : 'horizontal'}
          aria-controls={paneId(i)}
          aria-valuenow={share(child, children[i + 1]) ?? 50}
          aria-valuemin={0}
          aria-valuemax={100}
          aria-label={i18n['js.splitPanel.handle']}
          onPointerDown={e => handlePointerDown(e, i)}
          onKeyDown={e => handleKeyDown(e, i)}
          onKeyUp={flushKeySizes}
          onBlur={flushKeySizes}
          onDoubleClick={handleReset}
        />
      );
    }
  });

  return (
    <div
      ref={containerRef}
      id={controlId}
      className={rootClassName(state, 'tl-split', `tl-split--${orientation}`, fillClass)}
      data-tl-state={stateAttr(allCollapsed && 'all-collapsed', stacked && 'stacked', flowing && 'flowing')}
      style={state.hidden === true ? { display: 'none' } : undefined}
    >
      <HeadOffer head={offered} to={topControl}>{elements}</HeadOffer>
    </div>
  );
};

export default TLSplitPanel;
