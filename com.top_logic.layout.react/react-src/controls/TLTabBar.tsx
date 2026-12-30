import {
  React, useTLState, useTLCommand, TLChild, useFill, FillBarrier, rootClassName, ThemeIcon, useTabList, TabStrip, StateBadge,
  contentFocusTarget, useEntryFocus,
} from 'tl-react-bridge';
import type { ChildDescriptor, TLCellProps, TabBarStateJson } from 'tl-react-bridge';

/** A tab as the server describes it, always with its ID and label. */
type TabInfo = Partial<TabBarStateJson.Tab> & Required<Pick<TabBarStateJson.Tab, 'id' | 'label'>>;

const { useCallback, useRef } = React;

/**
 * A tab strip above the content of the selected tab (tl-tabs).
 *
 * Always fills its container, so the strip stays pinned and only the tab content scrolls. Tabs wider
 * than the strip scroll inside it (TabStrip), keeping the selected tab in view. The content region is
 * bounded by that (tl-region) and ends the fill chain: it stretches a content of its own size to its
 * height, and a filling control inside a tab resolves its height against the region and scrolls
 * internally. The content of each tab is a component instance of its own (its key is the control ID), so
 * that a tab never shows the scroll position or an inner state of the tab left.
 *
 * While the user sees no tab, there is no strip, and the content region shows what the server sends
 * for this case.
 *
 * The badge of a tab is drawn through the part `Badge` after its label, as text of the tab read with
 * the label; a dot is an image named by the label of the badge.
 *
 * Keyboard: roving tabindex - only the selected tab is in the tab order. The arrow keys, Home and
 * End move the focus and select the tab reached in one step, through the same command a click
 * sends; a tab holding unsaved changes may refuse to be left, and then the selection stays where
 * it was. When a tab disappears while it, or something in its content, has the focus, the selected
 * tab takes it, without any tab the display in the content region or the region
 * itself (useEntryFocus).
 */
const TLTabBar: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState<Partial<TabBarStateJson>>();
  const sendCommand = useTLCommand();
  const fillClass = useFill(true);
  // A hidden tab is left out of the strip; the server never keeps it selected.
  const tabs = ((state.tabs ?? []) as TabInfo[]).filter(tab => !tab.hidden);
  const activeTabId = state.activeTabId;
  const ids = tabs.map(tab => tab.id);

  const select = useCallback((tabId: string) => {
    if (tabId !== activeTabId) {
      sendCommand('selectTab', { tabId });
    }
  }, [sendCommand, activeTabId]);

  // One panel serves all tabs: it belongs to the selected tab. While none is selected, it shows what is
  // configured for this case, which no tab names; without tabs, it is no tab panel at all.
  const list = useTabList({ idPrefix: controlId, ids, selected: activeTabId ?? '', onSelect: select });
  const selected = ids.includes(activeTabId ?? '');
  const panelKey = selected ? activeTabId! : ids[0];
  const panel = panelKey === undefined ? undefined : list.panelProps(panelKey);

  const rootRef = useRef<HTMLDivElement>(null);
  const panelRef = useRef<HTMLDivElement>(null);
  const entryFocus = useEntryFocus(controlId, rootRef, ids, () => tabs.length > 0
    ? rootRef.current?.querySelector<HTMLElement>(':scope > .tl-tabs__strip [role="tab"][tabindex="0"]') ?? null
    : contentFocusTarget(panelRef.current));

  return (
    <div id={controlId} ref={rootRef} className={rootClassName(state, 'tl-tabs ' + fillClass)} {...entryFocus}>
      {tabs.length > 0 && (
        <TabStrip selected={activeTabId ?? ''} onKeyDown={list.onListKeyDown}>
          {tabs.map(tab => (
            <button
              key={tab.id}
              {...list.tabProps(tab.id, panel && { controls: panel.id })}
              className="tl-tabs__tab tl-type-body"
            >
              {tab.icon && <ThemeIcon encoded={tab.icon} className="tl-icon-sm" />}
              <span>{tab.label}</span>
              {/* The space separates label and count in the accessible name; the flex layout does not draw it. */}
              {tab.badge && <>{' '}<StateBadge badge={tab.badge} alone={false} /></>}
            </button>
          ))}
        </TabStrip>
      )}
      <div
        ref={panelRef}
        {...panel}
        aria-labelledby={selected ? panel?.['aria-labelledby'] : undefined}
        hidden={false}
        className="tl-tabs__panel tl-region"
      >
        <FillBarrier>
          {!!state.activeContent && (
            <TLChild key={(state.activeContent as ChildDescriptor).controlId} control={state.activeContent} />
          )}
        </FillBarrier>
      </div>
    </div>
  );
};

export default TLTabBar;
