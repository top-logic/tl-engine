import { React, useTLState, useTLCommand, useI18N, TLChild, rootClassName, ThemeIcon, ICON_PREVIOUS, FillGate, stateAttr, focusIfLost, isEditorTarget, tabStops } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import { buttonClassName } from './button/buttonClassName';
import { useCommandFocus, useNotedFocus } from './barFocus';
import { DrawerFocusByContainerContext, DrawerFocusFallbackContext, DrawerSubjectContext, drawerFocus } from './TLDrawer';

const { createContext, useCallback, useContext, useEffect, useLayoutEffect, useRef } = React;

const I18N_KEYS = {
  'js.adaptiveDetail.back': 'Back to {0}',
};

interface Crumb {
  depth: number;
  label: string;
}

/**
 * The link back in the bar of the outermost element, for the elements nested in its detail: they have no bar of their
 * own.
 */
const BackLinkContext = createContext<() => HTMLElement | null>(() => null);

/** The elements showing the objects of a list, which the arrow keys work in: a table, a tree, a card grid. */
const LIST_SELECTOR = ['grid', 'treegrid', 'tree', 'listbox'].map(role => `[role="${role}"]`).join(',');

/**
 * The element in the region of a list where the keyboard continues: its table or tree, otherwise the first stop of the
 * Tab key that is neither a command of a toolbar nor an input, which would open the keyboard of a phone over the list;
 * `null` for none.
 */
function focusInList(pane: HTMLElement): HTMLElement | null {
  const stops = tabStops(pane).filter(stop => !isEditorTarget(stop) && !stop.closest('[role="toolbar"]'));
  return stops.find(stop => stop.closest(LIST_SELECTOR)) ?? stops[0] ?? null;
}

/** The ID of the given child control, empty for none. */
function idOf(control: unknown): string {
  return (control as { controlId?: string } | null | undefined)?.controlId ?? '';
}

/**
 * The region displaying the given child, identified by the child's control, covered while the child is parked. Only the
 * child that is displayed reports its fill to the container of the element.
 *
 * @param onFocus told the ID of the displayed control and the element in it that takes the focus.
 */
function region(control: unknown, isParked: boolean,
    onFocus: (controlId: string, focused: HTMLElement) => void): React.ReactElement {
  const controlId = idOf(control);
  return (
    <div
      key={controlId}
      className="tl-adaptive-detail__pane tl-region"
      data-tl-state={stateAttr(isParked && 'covered')}
      onFocus={event => {
        // An event of an overlay reaches the region it is anchored in, too.
        if (event.target !== event.currentTarget && event.currentTarget.contains(event.target)) {
          onFocus(controlId, event.target as HTMLElement);
        }
      }}
    >
      <FillGate open={!isParked}><TLChild control={control} /></FillGate>
    </div>
  );
}

/**
 * Renders the current presentation of a responsive master-detail (`<adaptive-detail>`).
 *
 * The server decides which presentation to build (a split or a full-width selector with a drawer for
 * wide viewports, or the selector/detail toggle for narrow ones) and pushes it as the `content`
 * child. A presentation that overlays the content rather than dividing it pushes the overlaying part
 * as the `overlay` child, positioned inside this element's own area. In compact mode the outermost
 * (coordinator) control also pushes the `breadcrumb` of all nested levels. The bar above the detail
 * shows only a link back to the previous level: on a phone the full path wraps over several lines,
 * and the shown level names itself. The link sends a `navigate` command that clears the selections
 * from that level down. At the end of the bar stands the `toolbar` with the commands of the hidden
 * list that work on the shown object. Where the row is short of room, the commands first show their
 * icons alone, then the name in the link is cut off. The commands take at most half of the bar, the
 * rest of them goes into the overflow menu of the toolbar.
 *
 * When the detail opens in place of the list, the focus goes to the link back, whatever opened it:
 * what had it is hidden with the list, or gone. Only a field in the detail that has taken the focus
 * keeps it. The focus never lands on a command, and it leaves the command it is on when the commands
 * begin to work on another object: it goes to the link back, in a drawer to the close button.
 *
 * Going back - by the link, or by a command that deletes the shown object - removes what had the
 * focus. The focus then returns to where it was in the selector (see {@link focusIfLost}), so that
 * the keyboard continues in the list. This holds as well in a nested element, where the link stays and
 * leads to the level before from then on. The focus returns there as well when a drawer closes and the element it was opened from
 * is gone.
 *
 * When the width crosses the threshold, the server builds the other presentation, and what had the focus in the element
 * is gone. The focus then stays in the element: on the close button of an open drawer, in the list where that is
 * displayed, otherwise on the link back. A focus outside the element stays where it is, also when a drawer comes or goes.
 *
 * The content area below the bar is a bounded region (tl-region) that holds a region of its own per child, both
 * in its one cell: it gives the child its height, so that a filling detail ends at the bottom of the screen and scrolls
 * inside itself. It does not end the fill chain: the fill request of the displayed child reaches the container of the
 * element. Each child has a region of its own, so the selector and the detail that replaces it never share a scroll
 * position.
 *
 * While the compact presentation displays the detail, the server keeps the selector as the `parked` child. Its region
 * stays mounted in the same place, before the one of the detail, and is only covered (`data-tl-state~="covered"`):
 * invisible and laid out apart from the cell, so that it decides neither the height of the area nor, behind a closed
 * {@link FillGate}, whether the element fills, while its control tree and every scroll position inside are kept. When
 * the selection is dropped, the same selector becomes the `content` again and shows as the user left it.
 *
 * State:
 * - content:    ChildDescriptor        - the active presentation control (split, selector, or detail)
 * - parked:     ChildDescriptor | null - the selector kept hidden while the compact presentation shows the detail
 * - overlay:    ChildDescriptor | null - the part overlaying the content (the detail drawer)
 * - breadcrumb: Crumb[] | null         - the levels from the first one to the shown one (compact, coordinator only)
 * - toolbar:    ChildDescriptor | null - the commands on the shown object, present only if there are any
 * - subject:    number                 - changes whenever the commands, also those of the overlay, begin to work on another
 *                                        object; absent before the first change
 */
const TLAdaptiveDetail: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState();
  const sendCommand = useTLCommand();
  const i18n = useI18N(I18N_KEYS);

  const content = state.content as unknown;
  const parked = state.parked as unknown;
  const overlay = state.overlay as unknown;
  const toolbar = state.toolbar as unknown;
  const crumbs = (state.breadcrumb as Crumb[] | null) ?? [];
  // The last crumb is the shown level itself.
  const previous = crumbs.length > 1 ? crumbs[crumbs.length - 2] : null;

  const rootRef = useRef<HTMLDivElement>(null);
  const contentRef = useRef<HTMLDivElement>(null);
  const ownLinkRef = useRef<HTMLButtonElement>(null);
  const outerLink = useContext(BackLinkContext);
  /** The link leading back from this level. */
  const backLink = useCallback((): HTMLElement | null => ownLinkRef.current ?? outerLink(), [outerLink]);
  const commandFocus = useCommandFocus(controlId, state.subject, !!toolbar, backLink);
  // The element focused last in each region, by the control the region displays.
  const lastFocusedRef = useRef(new Map<string, HTMLElement>());
  const noteFocus = (id: string, focused: HTMLElement) => {
    lastFocusedRef.current.set(id, focused);
  };

  const contentId = idOf(content);
  const parkedId = idOf(parked);

  /**
   * The element in the displayed list taking the focus: the one that had it last, otherwise the table or tree (see
   * {@link focusInList}), and the region of the list if it has nothing that takes the focus.
   */
  const focusInContent = useCallback((): HTMLElement | null => {
    const pane = contentRef.current?.querySelector<HTMLElement>(':scope > .tl-adaptive-detail__pane') ?? null;
    const last = lastFocusedRef.current.get(contentId);
    // Not into an input: that would open the keyboard of a phone over the list.
    if (last?.isConnected && !isEditorTarget(last)) return last;
    const target = pane && focusInList(pane);
    if (target) return target;
    if (pane && !pane.hasAttribute('tabindex')) pane.setAttribute('tabindex', '-1');
    return pane;
  }, [contentId]);

  /**
   * The element taking the focus in a presentation built anew: the close button of an open drawer, the displayed list,
   * where only the detail is displayed the link back.
   */
  const focusInPresentation = useCallback((): HTMLElement | null => {
    const drawer = rootRef.current?.querySelector<HTMLElement>(':scope > .tl-drawer:not([inert])');
    if (drawer) return drawerFocus(drawer);
    return parkedId ? backLink() : focusInContent();
  }, [parkedId, backLink, focusInContent]);

  // The selector parked in the former rendering, `null` in the first one.
  const wasParkedRef = useRef<string | null>(null);
  // What of this element has the focus, or had it before its presentation was exchanged.
  const { notedRef, onFocus, onBlur } = useNotedFocus(controlId, rootRef);
  // The control displayed in the former rendering, empty for none, and whether a drawer lay over it.
  const hasOverlay = !!overlay;
  const formerRef = useRef({ controlId, contentId, hasOverlay });
  // Whether the presentation was exchanged in the rendering whose effects are running: known before the ones of a
  // drawer that comes or goes with it.
  const isExchangedRef = useRef(false);
  const isFocusByContainer = useCallback(() => isExchangedRef.current, []);
  useLayoutEffect(() => {
    const former = formerRef.current;
    formerRef.current = { controlId, contentId, hasOverlay };
    isExchangedRef.current = former.controlId === controlId && former.contentId !== '' && former.contentId !== contentId
      && (former.hasOverlay !== hasOverlay
        || (former.contentId !== parkedId && wasParkedRef.current !== contentId));
  }, [controlId, contentId, parkedId, hasOverlay]);

  useEffect(() => {
    const wasParked = wasParkedRef.current;
    const isBack = !!wasParked && wasParked === contentId;
    const isOpened = wasParked !== null && parkedId !== '' && parkedId !== wasParked;
    wasParkedRef.current = parkedId;
    const lastFocused = lastFocusedRef.current;
    for (const id of [...lastFocused.keys()]) {
      if (id !== contentId && id !== parkedId) lastFocused.delete(id);
    }
    const isExchanged = isExchangedRef.current;
    isExchangedRef.current = false;
    if (isExchanged) {
      if (notedRef.current?.controlId !== controlId) return;
      return focusIfLost(focusInPresentation);
    }
    if (isBack) {
      // The link the user has pressed stays where a level above is left to go back to.
      // The toolbar beside it only has the focus of a command that is gone.
      return focusIfLost(focusInContent, active => {
        const link = backLink();
        const isBarToolbar = active.getAttribute('role') === 'toolbar' && !!link?.parentElement?.contains(active);
        return active === link || isBarToolbar || !!active.closest('[inert]');
      });
    }
    if (isOpened) {
      return focusIfLost(backLink, active => {
        const pane = contentRef.current?.querySelector(':scope > .tl-adaptive-detail__pane:last-child');
        const isInField = !!pane?.contains(active) && isEditorTarget(active);
        return !!rootRef.current?.contains(active) && !isInField;
      });
    }
  }, [controlId, contentId, parkedId, focusInContent, focusInPresentation, backLink, notedRef]);

  return (
    <BackLinkContext.Provider value={backLink}>
      <div id={controlId} ref={rootRef} className={rootClassName(state, 'tl-adaptive-detail')} onFocus={onFocus} onBlur={onBlur}>
        {previous && (
          <div className="tl-adaptive-detail__bar">
            <button
              ref={ownLinkRef}
              type="button"
              className={buttonClassName({ appearance: 'link', extra: 'tl-adaptive-detail__back' })}
              aria-label={i18n['js.adaptiveDetail.back'].replace('{0}', () => previous.label)}
              onClick={() => sendCommand('navigate', { depth: previous.depth })}
            >
              <ThemeIcon encoded={ICON_PREVIOUS} className="tl-button__icon tl-icon-sm" />
              <span className="tl-button__label">{previous.label}</span>
            </button>
            {!!toolbar && (
              <div className="tl-adaptive-detail__commands" {...commandFocus}>
                <TLChild control={toolbar} />
              </div>
            )}
          </div>
        )}
        <div ref={contentRef} className="tl-adaptive-detail__content tl-region">
          {/* The parked selector first: it keeps its place when it is parked and when it is shown again, since moving its
              element in the document would lose its scroll positions. */}
          {!!parked && region(parked, true, noteFocus)}
          {!!content && region(content, false, noteFocus)}
        </div>
        {overlay ? (
          <DrawerFocusFallbackContext.Provider value={focusInContent}>
            <DrawerSubjectContext.Provider value={state.subject}>
              <DrawerFocusByContainerContext.Provider value={isFocusByContainer}>
                <TLChild control={overlay} />
              </DrawerFocusByContainerContext.Provider>
            </DrawerSubjectContext.Provider>
          </DrawerFocusFallbackContext.Provider>
        ) : null}
      </div>
    </BackLinkContext.Provider>
  );
};

export default TLAdaptiveDetail;
