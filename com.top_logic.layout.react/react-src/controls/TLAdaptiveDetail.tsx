import { React, useTLState, useTLCommand, useI18N, TLChild, rootClassName, ThemeIcon, ICON_PREVIOUS, FillGate, stateAttr, focusIfLost, useNotedFocus, isEditorTarget, ChoiceReplacesSelector, useBarFocus, tooltipProps, useHeadBar, HeadBar, HeadOffer, useOfferedHead, headBarOf } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import { buttonClassName } from './button/buttonClassName';
import { useCommandFocus } from './barFocus';
import { returnFocus } from './listFocus';
import { DrawerFocusByContainerContext, DrawerFocusFallbackContext, DrawerSubjectContext, drawerFocus } from './TLDrawer';

const { createContext, useCallback, useContext, useEffect, useLayoutEffect, useRef, useState } = React;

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

/** The ID of the given child control, empty for none. */
function idOf(control: unknown): string {
  return (control as { controlId?: string } | null | undefined)?.controlId ?? '';
}

/**
 * The region displaying the given child, identified by the child's control. Only the child that is not parked reports
 * its fill to the container of the element.
 *
 * @param isCovered whether the region is hidden behind the one of the detail: while the child is parked, and until its
 *        fill has reached the containers around the element when it is displayed again.
 * @param isReplaced whether the child is a selector the detail replaces, see {@link ChoiceReplacesSelector}.
 * @param onFocus told the ID of the displayed control and the element in it that takes the focus.
 */
function region(control: unknown, isParked: boolean, isCovered: boolean, isReplaced: boolean,
    onFocus: (controlId: string, focused: HTMLElement) => void): React.ReactElement {
  const controlId = idOf(control);
  return (
    <div
      key={controlId}
      className="tl-adaptive-detail__pane tl-region"
      data-tl-state={stateAttr(isCovered && 'covered')}
      onFocus={event => {
        // An event of an overlay reaches the region it is anchored in, too.
        if (event.target !== event.currentTarget && event.currentTarget.contains(event.target)) {
          onFocus(controlId, event.target as HTMLElement);
        }
      }}
    >
      <ChoiceReplacesSelector value={isReplaced}>
        <FillGate open={!isParked}><TLChild control={control} /></FillGate>
      </ChoiceReplacesSelector>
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
 * is the one head of what is shown (see {@link useHeadBar}): an arrow back to the previous level, a
 * title and the commands. The arrow sends a `navigate` command that clears the selections from that
 * level down; its name, "Back to ...", is its tooltip. The displayed child puts its own head into the
 * bar, where it has one directly below it (a panel); without a title from there, the bar shows the
 * name of the shown object, the last level. At the end of the bar stands the `toolbar` with the
 * commands of the hidden list that work on the shown object, behind the commands of the detail. Where
 * the row is short of room, the title is cut off first, then the commands show their icons alone, and
 * the rest of them goes into the overflow menu of their toolbar.
 *
 * Where the element itself is offered a head - directly below the head of the chat dock - its bar
 * stands there, and while it shows the selector it passes the offer on to it. A nested element has no
 * bar and passes on the one of the outermost.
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
 * - replacing:  boolean                - whether the detail replaces the selector (compact) instead of standing beside or
 *                                        above it: choosing an entry then takes Enter, Space or a click, while the arrow
 *                                        keys only move the cursor, see {@link ChoiceReplacesSelector}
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
  const isReplacing = state.replacing === true;
  const crumbs = (state.breadcrumb as Crumb[] | null) ?? [];
  // The last crumb is the shown level itself: the name of the shown object.
  const previous = crumbs.length > 1 ? crumbs[crumbs.length - 2] : null;
  const shownName = crumbs.length > 1 ? crumbs[crumbs.length - 1].label : null;

  const rootRef = useRef<HTMLDivElement>(null);
  const contentRef = useRef<HTMLDivElement>(null);
  const ownLinkRef = useRef<HTMLButtonElement>(null);
  const outerLink = useContext(BackLinkContext);
  /** The link leading back from this level. */
  const backLink = useCallback((): HTMLElement | null => ownLinkRef.current ?? outerLink(), [outerLink]);
  const commandFocus = useCommandFocus(controlId, state.subject, !!toolbar, backLink);
  const barFocus = useBarFocus(controlId, () => ownLinkRef.current);
  // The bar above the detail, in the head offered from around this element where there is one.
  const bar = useHeadBar();
  const outerHead = useOfferedHead(controlId);
  // The element focused last in each region, by the control the region displays.
  const lastFocusedRef = useRef(new Map<string, HTMLElement>());
  const noteFocus = (id: string, focused: HTMLElement) => {
    lastFocusedRef.current.set(id, focused);
  };

  const contentId = idOf(content);
  const parkedId = idOf(parked);

  // The selector whose region is covered, empty for none. A selector displayed again stays covered for the one rendering
  // in which it reports its fill: it is uncovered together with the containers around this element that fill for it.
  // Uncovered before, it would be laid out as high as its content, and a list in it would lose its scroll position.
  const [coveredId, setCoveredId] = useState(parkedId);
  useLayoutEffect(() => setCoveredId(parkedId), [parkedId]);
  const isUncovering = contentId !== '' && contentId === coveredId;

  /**
   * The element in the displayed list taking the focus, see {@link returnFocus}.
   */
  const focusInContent = useCallback((): HTMLElement | null => {
    const pane = contentRef.current?.querySelector<HTMLElement>(':scope > .tl-adaptive-detail__pane') ?? null;
    return returnFocus(pane, lastFocusedRef.current.get(contentId));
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
  const { notedRef, onFocus, onBlur } = useNotedFocus(controlId, rootRef, bar.contains);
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
    // A region that is still covered takes no focus.
    if (isUncovering) return;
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
        const isBarToolbar = active.getAttribute('role') === 'toolbar' && !!headBarOf(link)?.contains(active);
        return active === link || isBarToolbar || !!active.closest('[inert]');
      });
    }
    if (isOpened) {
      return focusIfLost(backLink, active => {
        const pane = contentRef.current?.querySelector(':scope > .tl-adaptive-detail__pane:last-child');
        const isInField = !!pane?.contains(active) && isEditorTarget(active);
        return (!!rootRef.current?.contains(active) || bar.contains(active)) && !isInField;
      });
    }
  }, [controlId, contentId, parkedId, isUncovering, focusInContent, focusInPresentation, backLink, notedRef, bar.contains]);

  const backLabel = previous ? i18n['js.adaptiveDetail.back'].replace('{0}', () => previous.label) : '';

  return (
    <BackLinkContext.Provider value={backLink}>
      <div id={controlId} ref={rootRef} className={rootClassName(state, 'tl-adaptive-detail')} onFocus={onFocus} onBlur={onBlur}>
        {previous && (
          <HeadBar
            bar={bar}
            within={outerHead}
            barRef={barFocus}
            className="tl-adaptive-detail__bar"
            start={
              <button
                ref={ownLinkRef}
                type="button"
                className={buttonClassName({ appearance: 'ghost', icon: true, extra: 'tl-adaptive-detail__back' })}
                aria-label={backLabel}
                {...tooltipProps(backLabel)}
                onClick={() => sendCommand('navigate', { depth: previous.depth })}
              >
                <ThemeIcon encoded={ICON_PREVIOUS} className="tl-button__icon tl-icon-sm" />
              </button>
            }
            title={shownName}
            end={!!toolbar && (
              <div className="tl-adaptive-detail__commands" {...commandFocus}>
                <TLChild control={toolbar} />
              </div>
            )}
          />
        )}
        <div ref={contentRef} className="tl-adaptive-detail__content tl-region">
          {/* The parked selector first: it keeps its place when it is parked and when it is shown again, since moving its
              element in the document would lose its scroll positions. */}
          <HeadOffer head={previous ? bar.head : outerHead} to={contentId}>
            {!!parked && region(parked, true, true, isReplacing, noteFocus)}
            {!!content && region(content, false, isUncovering, isReplacing && !parked, noteFocus)}
          </HeadOffer>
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
