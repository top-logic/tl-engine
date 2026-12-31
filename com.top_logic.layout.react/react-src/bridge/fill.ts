// The fill contract: which controls take the height their container offers, and how that request
// propagates up through nested containers.
//
// A control that fills carries FILL_CLASS on its root element, which the design system package
// (layout.css) turns into `flex: 1; min-height: 0`. That alone bounds a control only as long as its container has a
// definite height itself, so a container hosting a filling child has to fill in turn - up to the
// first box that is bounded anyway (the viewport-high mount point, a tab-content region, a split
// pane). The chain is therefore not a property of a single control but of the path
// through the control tree, which is why it is decided here rather than in a CSS selector
// enumerating the child types allowed to grow.
//
// A flow region (see FlowRegion) changes the decision of the controls inside: there, the content stands in one
// scrolling column without a height of its own, so a control that has a natural height of its own (a table as high as
// its rows, a split panel as high as its panes) takes it instead of filling.

import React, { createContext, useContext, useLayoutEffect, useMemo, useRef, useState } from 'react';

/**
 * CSS class of a control that fills the space its flex container offers, instead of growing with
 * its content: `tl-fill` of the design system package (layout.css).
 */
export const FILL_CLASS = 'tl-fill';

/**
 * The container a control reports its fill request to.
 *
 * Provided by every container taking part in the contract (see {@link useFillHost}) and reached by
 * its children through {@link useFill}.
 */
export interface FillHost {

  /**
   * Reports whether the child holding the given token fills.
   *
   * The token identifies the reporting child for the lifetime of its component, so that a
   * container with several children fills while any one of them does.
   */
  setChildFill(token: object, fills: boolean): void;
}

/**
 * The innermost enclosing {@link FillHost}, or `null` at a barrier (see {@link FillBarrier}).
 */
const FillContext = createContext<FillHost | null>(null);

/**
 * Whether the content rendered inside stands in a flow region (see {@link FlowRegion}).
 */
const FlowContext = createContext<boolean>(false);

/**
 * The visible height in pixels of the scrolling column the innermost flow region stands in, `0` where it is not known.
 */
const FlowHeightContext = createContext<number>(0);

/**
 * Reports the given fill decision to the enclosing container while this component is mounted.
 *
 * The report is made before the browser lays out the change: a control displayed again whose container did not fill yet
 * would be laid out as high as its content, which loses its scroll position.
 */
function useFillReport(fills: boolean): void {
  const host = useContext(FillContext);
  const token = useMemo(() => ({}), []);
  useLayoutEffect(() => {
    if (host === null) {
      return undefined;
    }
    host.setChildFill(token, fills);
    return () => host.setChildFill(token, false);
  }, [host, fills, token]);
}

/**
 * Takes part in the fill contract with a fixed decision: reports it to the enclosing container and
 * returns the CSS class for this control's root element.
 *
 * For a control that either fills or does not by its own configuration - a table, a control that
 * always spans its container - rather than depending on what it contains. A container whose fill
 * follows its children uses {@link useFillHost} instead.
 *
 * @param fills
 *        Whether this control fills the space its container offers.
 * @param ownHeight
 *        Whether this control has a natural height of its own - a table as high as all its rows, a
 *        split panel as high as its stacked panes - which it takes in a flow region (see
 *        {@link FlowRegion}) instead of filling. A control without one (a PDF viewer, a document
 *        frame) fills in a flow region as well.
 * @returns {@link FILL_CLASS} when filling, the empty string otherwise.
 */
export function useFill(fills: boolean, ownHeight = false): string {
  const flow = useContext(FlowContext);
  const effective = fills && !(ownHeight && flow);
  useFillReport(effective);
  return effective ? FILL_CLASS : '';
}

/**
 * Takes part in the fill contract as a container: fills while it always does or while one of its
 * children reports filling, and reports that on to its own container.
 *
 * The returned {@link FillHost} has to be provided to the children whose request should propagate
 * (see {@link FillProvider}); children behind a {@link FillBarrier} report to no container at all.
 *
 * @param alwaysFills
 *        Whether this container spans its container's height regardless of its content (a split
 *        panel, whose panes are sized proportionally; a tab bar, whose strip stays pinned while
 *        the tab content scrolls).
 * @returns The CSS class for this container's root element, and the host to provide to its
 *          children.
 */
export function useFillHost(alwaysFills = false): [string, FillHost] {
  const outerHost = useContext(FillContext);
  const token = useMemo(() => ({}), []);
  const fillingChildren = useMemo(() => new Set<object>(), []);
  // Reports to the enclosing container, `null` before the first report and after the last one.
  const report = useRef<(() => void) | null>(null);
  const [childFills, setChildFills] = useState(false);

  const host = useMemo<FillHost>(() => ({
    setChildFill(child: object, fills: boolean) {
      if (fills) {
        fillingChildren.add(child);
      } else {
        fillingChildren.delete(child);
      }
      setChildFills(fillingChildren.size > 0);
      // At once, not only when this container is rendered again: all containers around the child then change in one
      // rendering, however deep they are nested.
      report.current?.();
    },
  }), [fillingChildren]);

  // Runs after the reports of the children mounted together with this container.
  useLayoutEffect(() => {
    if (outerHost === null) {
      return undefined;
    }
    report.current = () => outerHost.setChildFill(token, alwaysFills || fillingChildren.size > 0);
    report.current();
    return () => {
      report.current = null;
      outerHost.setChildFill(token, false);
    };
  }, [outerHost, alwaysFills, token, fillingChildren]);

  return [alwaysFills || childFills ? FILL_CLASS : '', host];
}

/**
 * Provides the given {@link FillHost} to the children rendered inside, so that a filling child
 * makes its container fill.
 */
export const FillProvider: React.FC<{ host: FillHost; children?: React.ReactNode }> =
  ({ host, children }) => React.createElement(FillContext.Provider, { value: host }, children);

/**
 * Ends the fill chain for the children rendered inside: their fill request reaches no container,
 * so it neither grows this control nor leaks to one further out.
 *
 * For a region that is bounded on its own and scrolls what does not fit (a tab content area, the
 * body of a panel configured not to fill) and for a surface that is laid out apart from the page (a dialog, a window, a
 * drawer): a filling control inside it resolves its height against that region, and the page
 * behind must not react to it. It ends a flow region (see {@link FlowRegion}) as well: the content
 * resolves its height against the bounded region; a region that stands in the flow itself marks
 * its content with a {@link FlowRegion} inside the barrier.
 */
export const FillBarrier: React.FC<{ children?: React.ReactNode }> =
  ({ children }) => React.createElement(FillContext.Provider, { value: null },
    React.createElement(FlowContext.Provider, { value: false }, children));

/**
 * Whether the calling control stands in a flow region (see {@link FlowRegion}).
 */
export function useFlowRegion(): boolean {
  return useContext(FlowContext);
}

/**
 * The visible height in pixels of the scrolling column the flow region of the calling control stands in (see
 * {@link FlowRegion}): the height a filling control in the flow region is given. `0` where it is not known; outside a
 * flow region without meaning.
 */
export function useFlowHeight(): number {
  return useContext(FlowHeightContext);
}

/**
 * Marks the children rendered inside as standing in a flow region, or not.
 *
 * A flow region is a part of a column that scrolls as a whole - a pane of a split panel that
 * stacks its panes because it is too narrow for them side by side. Its content has no height of
 * its own: a control with a natural height of its own takes it instead of filling (see
 * {@link useFill}), so that a table shows all its rows and a nested split panel stacks its panes as
 * well, and the column scrolls instead of the controls in it. A control that fills nevertheless
 * gets the visible height of the scrolling column (see {@link useFlowHeight}).
 *
 * A flow region reaches through every container down to the next bounded region: a
 * {@link FillBarrier} ends it, and so does a region marked with `flowing={false}` (a pane of a split
 * panel side by side, the body of a maximized panel).
 *
 * The children stay mounted when the region starts or stops flowing and when its height is given or no longer given.
 *
 * @param flowing Whether the children stand in a flow region.
 * @param height The visible height in pixels of the scrolling column, given by the column itself; absent: the height
 *        of the column the enclosing flow region stands in.
 */
export const FlowRegion: React.FC<{ flowing: boolean; height?: number; children?: React.ReactNode }> =
  ({ flowing, height, children }) => {
    const enclosingHeight = useContext(FlowHeightContext);
    // The same elements with and without a height, so that a change of it keeps the children mounted.
    return React.createElement(FlowHeightContext.Provider, { value: height ?? enclosingHeight },
      React.createElement(FlowContext.Provider, { value: flowing }, children));
  };

/**
 * Passes the fill request of the children rendered inside on to the enclosing container while it is open, and holds it
 * back while it is closed, as a {@link FillBarrier} does.
 *
 * For a child that stays mounted while it is not displayed - a list kept behind the detail that covers it, so that it
 * keeps its state: the covered child does not decide the height of its container, the displayed one does. Opening and
 * closing keeps the children mounted, where exchanging a {@link FillProvider} for a {@link FillBarrier} would mount them
 * anew.
 *
 * @param open Whether the fill request of the children reaches the enclosing container.
 */
export const FillGate: React.FC<{ open: boolean; children?: React.ReactNode }> = ({ open, children }) => {
  const host = useContext(FillContext);
  return React.createElement(FillContext.Provider, { value: open ? host : null }, children);
};
