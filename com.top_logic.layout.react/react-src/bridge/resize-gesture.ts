/**
 * Resizing a surface by dragging its edges and corners: a window, a docked panel.
 *
 * {@link useResizeGesture} holds the gesture, so a control contributes only its own rendering: the
 * handle elements it draws with the props the hook hands out, the size the hook holds while the user
 * drags, and the reaction to a finished drag or to the request to go back to the configured size.
 *
 * A drag starts from the size the surface is rendered at. The edge under the pointer follows it, the
 * size stays between the given minimum and maximum, and the surface stays where its anchor puts it:
 * with the {@link ResizeAnchor} `opposite`, the edge opposite the dragged one stays where it is; with
 * `center`, the center stays and the surface grows on both sides, twice as fast, so that the dragged
 * edge stays under the pointer. Where the surface is placed is the control's business: the hook
 * reports how far its top left corner moves, which is nothing where the stylesheet anchors the surface
 * at its opposite edge.
 *
 * A double click on a handle drops the size of the drag and asks the control to return to its
 * configured size.
 */

import React, { useCallback, useRef, useState } from 'react';
import type { PointerEvent as ReactPointerEvent } from 'react';
import { startPointerDrag } from './pointer-drag';

/** An edge or corner of a surface, by compass direction (`n` is the top edge, `nw` the top left corner). */
export type ResizeEdge = 'n' | 'ne' | 'e' | 'se' | 's' | 'sw' | 'w' | 'nw';

/** All edges and corners of a surface. */
export const RESIZE_EDGES: readonly ResizeEdge[] = ['n', 'ne', 'e', 'se', 's', 'sw', 'w', 'nw'];

/**
 * The attribute naming the edge of a handle (a {@link ResizeEdge}), by which the stylesheet places
 * the handle and gives it its cursor.
 */
export const RESIZE_EDGE_ATTR = 'data-tl-edge';

/** The cursor a handle of an edge shows, kept for the whole gesture by the drag shield. */
export const RESIZE_CURSORS: Record<ResizeEdge, string> = {
  n: 'ns-resize', s: 'ns-resize',
  e: 'ew-resize', w: 'ew-resize',
  ne: 'nesw-resize', sw: 'nesw-resize',
  nw: 'nwse-resize', se: 'nwse-resize',
};

/** A size in pixels. */
export interface ResizeSize {
  width: number;
  height: number;
}

/** How far the top left corner of a surface moved during a drag, in pixels. */
export interface ResizeOffset {
  x: number;
  y: number;
}

/**
 * What stays in place while a surface is resized: the edge opposite the dragged one, or the center
 * of the surface.
 */
export type ResizeAnchor = 'opposite' | 'center';

/** What {@link useResizeGesture} needs from the control that resizes a surface. */
export interface ResizeGestureOptions {
  /** The surface the handles resize; its rendered size is where a drag starts. */
  surface: React.RefObject<HTMLElement | null>;

  /** The edges and corners that have a handle. */
  edges: readonly ResizeEdge[];

  /**
   * The smallest size the surface can be dragged to; a function where it depends on the edge that is
   * dragged, asked at every move.
   */
  minSize: ResizeSize | ((edge: ResizeEdge) => ResizeSize);

  /**
   * The largest size the surface can be dragged to, asked for at every move: it may depend on the
   * size of the browser window, on the stylesheet and on the edge that is dragged.
   */
  maxSize: (edge: ResizeEdge) => ResizeSize;

  /** What stays in place, as it is when a drag starts. Default: `opposite`. */
  anchor?: ResizeAnchor;

  /**
   * Called when a drag starts, before the first move.
   *
   * @param rect The place and size the surface is rendered at.
   * @param anchor The anchor of this drag.
   */
  onStart?: (rect: DOMRect, anchor: ResizeAnchor) => void;

  /**
   * Called for every move of the drag, after the size the hook holds is updated.
   *
   * @param size The size of the surface.
   * @param offset How far the top left corner of the surface moves from where it was when the drag
   *        started, for the anchor of the drag.
   */
  onMove?: (size: ResizeSize, offset: ResizeOffset) => void;

  /**
   * Called when the user releases a drag that changed the size: the size to report and remember. A
   * press without a drag reports nothing.
   */
  onResize: (size: ResizeSize) => void;

  /**
   * Called when the pointer goes away without a release, after the hook returned to the size the
   * surface had when the drag started.
   */
  onCancel?: () => void;

  /**
   * Called on a double click on a handle, after the hook dropped its size: the surface returns to its
   * configured size, and the size the user gave it is forgotten.
   */
  onReset: () => void;
}

/** The props of the element that is the handle of one edge. */
export interface ResizeHandleProps {
  [RESIZE_EDGE_ATTR]: ResizeEdge;
  onPointerDown: (event: ReactPointerEvent) => void;
  onDoubleClick: () => void;
}

/** What {@link useResizeGesture} hands back to the control. */
export interface ResizeGesture {
  /**
   * The size the user dragged the surface to, or `null` while it has none (the surface takes its
   * configured or remembered size).
   */
  size: ResizeSize | null;

  /** Replaces the size the hook holds, e.g. when a window is maximized and restored. */
  setSize: (size: ResizeSize | null) => void;

  /** One handle per edge of {@link ResizeGestureOptions.edges}, in that order. */
  handles: Array<{ edge: ResizeEdge; props: ResizeHandleProps }>;
}

/** What a running drag remembers of its start. */
interface DragStart {
  edge: ResizeEdge;
  anchor: ResizeAnchor;
  x: number;
  y: number;
  width: number;
  height: number;
}

/** Limits the given value to the range from min to max; the minimum wins where they cross. */
function clamp(value: number, min: number, max: number): number {
  return Math.max(min, Math.min(max, value));
}

/**
 * The size a surface takes when the given edge is dragged by the given distance, before limiting.
 */
function draggedSize(start: DragStart, dx: number, dy: number): ResizeSize {
  const factor = start.anchor === 'center' ? 2 : 1;
  let { width, height } = start;
  if (start.edge.includes('e')) width = start.width + factor * dx;
  if (start.edge.includes('w')) width = start.width - factor * dx;
  if (start.edge.includes('s')) height = start.height + factor * dy;
  if (start.edge.includes('n')) height = start.height - factor * dy;
  return { width, height };
}

/** How far the top left corner moves when the surface takes the given size. */
function cornerOffset(start: DragStart, size: ResizeSize): ResizeOffset {
  if (start.anchor === 'center') {
    // The center stays: the corner moves by half the change of the size.
    return { x: (start.width - size.width) / 2, y: (start.height - size.height) / 2 };
  }
  // The opposite edge stays, also where the size hit its minimum or maximum.
  return {
    x: start.edge.includes('w') ? start.width - size.width : 0,
    y: start.edge.includes('n') ? start.height - size.height : 0,
  };
}

/**
 * Lets the user resize a surface by dragging the handles of its edges and corners.
 *
 * The control draws one element per entry of {@link ResizeGesture.handles} with the props given
 * there, and renders the surface with {@link ResizeGesture.size} where that is set.
 */
export function useResizeGesture(options: ResizeGestureOptions): ResizeGesture {
  const [size, setSizeState] = useState<ResizeSize | null>(null);

  // The size as the event handlers see it, without waiting for a render.
  const sizeRef = useRef<ResizeSize | null>(null);

  // The options of the last render, so the handlers stay the same across renders.
  const optionsRef = useRef(options);
  optionsRef.current = options;

  const setSize = useCallback((next: ResizeSize | null) => {
    sizeRef.current = next;
    setSizeState(next);
  }, []);

  const startResize = useCallback((edge: ResizeEdge, event: ReactPointerEvent) => {
    event.preventDefault();
    const surface = optionsRef.current.surface.current;
    if (!surface) return;
    const rect = surface.getBoundingClientRect();
    const start: DragStart = {
      edge,
      anchor: optionsRef.current.anchor ?? 'opposite',
      x: event.clientX,
      y: event.clientY,
      width: rect.width,
      height: rect.height,
    };
    optionsRef.current.onStart?.(rect, start.anchor);

    startPointerDrag(event, {
      cursor: RESIZE_CURSORS[edge],

      onMove: (ev) => {
        const opts = optionsRef.current;
        const dragged = draggedSize(start, ev.clientX - start.x, ev.clientY - start.y);
        const min = typeof opts.minSize === 'function' ? opts.minSize(edge) : opts.minSize;
        const max = opts.maxSize(edge);
        const next = {
          width: clamp(dragged.width, min.width, max.width),
          height: clamp(dragged.height, min.height, max.height),
        };
        setSize(next);
        opts.onMove?.(next, cornerOffset(start, next));
      },

      onEnd: (_ev, dragged) => {
        // A press that stayed where it was leaves the surface as it is: the size still holds what
        // an earlier drag gave it, and reporting it again says nothing new.
        const current = sizeRef.current;
        if (dragged && current != null) {
          optionsRef.current.onResize({ width: Math.round(current.width), height: Math.round(current.height) });
        }
      },

      onCancel: () => {
        // Nothing is reported, so the surface returns to the size it had before the drag.
        setSize({ width: start.width, height: start.height });
        optionsRef.current.onCancel?.();
      },
    });
  }, [setSize]);

  const reset = useCallback(() => {
    setSize(null);
    optionsRef.current.onReset();
  }, [setSize]);

  const handles = options.edges.map(edge => ({
    edge,
    props: {
      [RESIZE_EDGE_ATTR]: edge,
      onPointerDown: (event: ReactPointerEvent) => startResize(edge, event),
      onDoubleClick: reset,
    },
  }));

  return { size, setSize, handles };
}
