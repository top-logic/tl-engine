import React from 'react';
import {
  type Placement,
  type ReferenceType,
  useFloating,
  autoUpdate,
  offset,
  flip,
  shift,
  arrow,
  useDismiss,
  useRole,
  useInteractions,
  FloatingPortal,
  FloatingArrow,
} from '@floating-ui/react';
import { stateAttr } from './css';

export interface TooltipData {
  /** When set, rendered as HTML. Must be sanitized by the emitter. */
  html?: string;
  /** When set, rendered as plain text. */
  text?: string;
  /** Optional caption above body. */
  caption?: string;
  /**
   * When true, the popover stays open while the pointer hovers over it — enabling
   * text selection, copy, and link navigation. Use for help pages with code snippets.
   * Default: passive, the pointer goes through the popover (tl-tooltip in the design system package).
   */
  interactive?: boolean;
}

export interface TooltipPopoverProps {
  anchor: Element;
  data: TooltipData;
  /**
   * The full text of the cut-off element the tooltip stands for, shown as the first line above
   * the content of {@link data}; absent when the element's text is fully readable.
   */
  fullText?: string;
  /** Element used as the portal target for the floating popover (e.g. the per-window tooltip host). */
  portalRoot: HTMLElement;
  onClose: () => void;
  onEnter: () => void;
  onLeave: () => void;
}

/**
 * The list of sibling entries the given anchor is an entry of - a menu, or a single-column list of
 * options - or null for an anchor standing on its own.
 *
 * A list of options laid out as a grid (an icon picker) does not count: there the neighbours of an
 * entry stand beside it, and its tooltip stays at the entry. Nor does a list of options without a box
 * of its own (`display: contents`, the events of a calendar): its entries stand in a layout it does
 * not span.
 */
export function entryList(anchor: Element): Element | null {
  const list = anchor.closest('[role="menu"], [role="listbox"]');
  if (!list || list === anchor) return null;
  if (list.getAttribute('role') === 'menu') return list;
  const entry = anchor.getBoundingClientRect();
  const all = list.getBoundingClientRect();
  return all.width > 0 && entry.width >= all.width * 0.6 ? list : null;
}

/**
 * Where a tooltip is placed, and what against.
 *
 * A tooltip of an entry of a list opens beside the list - right, or left where there is no room -
 * at the height of the entry, so that it never covers the entries above and below, which the user
 * is about to choose between. Every other tooltip opens above its anchor.
 */
function anchoring(anchor: Element): { reference: ReferenceType; placement: Placement; fallback: Placement[] } {
  const list = entryList(anchor);
  if (!list) {
    return { reference: anchor, placement: 'top', fallback: ['bottom'] };
  }
  return {
    reference: {
      // The horizontal extent of the list and the vertical one of the entry.
      getBoundingClientRect: () => {
        const outer = list.getBoundingClientRect();
        const entry = anchor.getBoundingClientRect();
        return new DOMRect(outer.left, entry.top, outer.width, entry.height);
      },
      contextElement: anchor,
    },
    placement: 'right',
    fallback: ['left'],
  };
}

export function TooltipPopover(props: TooltipPopoverProps) {
  const { anchor, data, fullText, portalRoot, onClose, onEnter, onLeave } = props;
  const arrowRef = React.useRef<SVGSVGElement>(null);
  const { reference, placement, fallback } = React.useMemo(() => anchoring(anchor), [anchor]);

  // Set the anchor synchronously during render so the first layout pass already has a reference.
  // Using useEffect would defer this by one commit, causing a visible 0,0 flash before the first
  // positioning update arrives.
  const { refs, floatingStyles, context } = useFloating({
    open: true,
    onOpenChange: (open) => { if (!open) onClose(); },
    placement,
    elements: { reference: anchor },
    middleware: [
      offset(10),
      flip({ fallbackPlacements: fallback }),
      shift({ padding: 8 }),
      arrow({ element: arrowRef }),
    ],
    whileElementsMounted: autoUpdate,
  });

  // A tooltip of a list entry is positioned against the list's extent rather than the entry's;
  // a layout effect sets that before the first paint, so the tooltip never shows at the entry first.
  React.useLayoutEffect(() => {
    if (reference !== anchor) {
      refs.setPositionReference(reference);
    }
  }, [refs, reference, anchor]);

  const dismiss = useDismiss(context, { outsidePress: true, escapeKey: true });
  const role = useRole(context, { role: 'tooltip' });
  const { getFloatingProps } = useInteractions([dismiss, role]);

  // The block tl-tooltip of the design system package draws it: surface, layer, the type of caption and
  // body, and whether the pointer goes through it - an interactive tooltip is a state, not a class. A plain
  // text body is the variant --text, which keeps the line breaks of the text; an HTML body breaks by its markup.
  // The full text of a cut-off element stands above all of it, set off from the explanation below.
  return (
    <FloatingPortal root={portalRoot}>
      <div
        ref={refs.setFloating}
        style={floatingStyles}
        className="tl-tooltip"
        data-tl-state={stateAttr(data.interactive && 'interactive')}
        {...getFloatingProps()}
        // A finger touching the tooltip is no pointer resting on it: the tooltip of a tap keeps its own
        // close rules, also an interactive one.
        onPointerEnter={(event) => { if (event.pointerType !== 'touch') onEnter(); }}
        onPointerLeave={(event) => { if (event.pointerType !== 'touch') onLeave(); }}
      >
        {fullText ? <div className="tl-tooltip__full-text tl-type-label-strong">{fullText}</div> : null}
        {data.caption ? <div className="tl-tooltip__caption tl-type-label-strong">{data.caption}</div> : null}
        {data.html != null ? (
          <div
            className="tl-tooltip__body tl-type-label"
            dangerouslySetInnerHTML={{ __html: data.html }}
          />
        ) : (
          <div className="tl-tooltip__body tl-tooltip__body--text tl-type-label">{data.text ?? ''}</div>
        )}
        <FloatingArrow
          ref={arrowRef}
          context={context}
          className="tl-tooltip__arrow"
          width={12}
          height={6}
        />
      </div>
    </FloatingPortal>
  );
}
