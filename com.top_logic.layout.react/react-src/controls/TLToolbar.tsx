import { React, useTLState, TLChild, useI18N, rootClassName, createPortal, usePopupSurface, usePopupTrigger, anchoredOverlayProps, ButtonDefaults, useButtonDefaults, usePart, tokenPx, useChildStates, focusIfLost, isBehindTrap } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import { MenuSeparator, useRovingMenu } from 'tl-react-bridge';

const { createContext, useCallback, useContext, useRef, useState, useEffect, useLayoutEffect, useMemo } = React;

/**
 * Whether the toolbars inside keep the labels of their buttons when short of room: they then move
 * buttons into the overflow menu at once, without showing them as icons first. Set by a button bar
 * (the footer of a window, the button bar of a panel), whose buttons say what they do in words - a
 * row of bare icons there leaves the user guessing which one confirms and which one deletes.
 */
export const ToolbarKeepsLabels = createContext(false);

const I18N_KEYS = {
  'js.toolbar.label': 'Toolbar',
  'js.toolbar.overflow': 'More actions',
};

/**
 * The class of the divider between two groups. The toolbar reads the width of a divider by it,
 * whichever implementation of the part draws it.
 */
const SEPARATOR_CLASS = 'tl-toolbar__separator';

/** Icon of the overflow menu trigger. */
const OVERFLOW_ICON = 'css:bi bi-three-dots';

/** The groups of a toolbar without any: one array, so that it is the same in every render. */
const NO_GROUPS: CliqueGroup[] = [];

/** Tolerance (px) against sub-pixel rounding when comparing measured widths. */
const EPSILON = 0.5;

/** The end at which the toolbar collapses; mirrors the server-side `ToolbarOverflow`. */
type OverflowEnd = 'none' | 'trailing' | 'leading';

interface CliqueGroup {
  name: string;
  display: 'inline' | 'menu';
  label?: string;
  icon?: string;
  items: unknown[];
  subGroups?: CliqueGroup[];
}

/**
 * The smallest part of a toolbar that can be moved into the overflow menu on its own: a single
 * item of an inline group, or a whole menu group (which keeps its items together as one section).
 */
interface ToolbarUnit {
  /** Position of the owning group in the visible groups. */
  groupIndex: number;

  /** The item of an inline group; absent when the unit is a whole menu group. */
  item?: unknown;
}

/** A unit together with its position in the unit sequence, which is also its measurement key. */
interface PlacedUnit {
  index: number;
  unit: ToolbarUnit;
}

/** Widths measured while every unit is laid out inline, in both presentations. */
interface Metrics {
  /** Per-unit width with labels shown. */
  full: number[];

  /** Per-unit width in the compact (icon-only) presentation. */
  compact: number[];

  /** Gap between the flex children of the toolbar. */
  gap: number;

  /** Gap between the items of an inline group. */
  itemGap: number;

  /** Width of a group separator. */
  separator: number;

  /** Width of the overflow trigger. */
  trigger: number;
}

/** The presentation the toolbar currently renders in. */
interface ToolbarLayout {
  /** Whether buttons show their icon alone. */
  compact: boolean;

  /** How many units sit in the overflow menu. */
  overflowCount: number;

  /** The toolbar's full natural width, which it states as its own width. */
  width: number | null;
}

/**
 * The custom property a collapsing toolbar sets on its host: the width it needs to show every command in its narrowest
 * presentation. A host that shares its row with a text - a title, a link back - keeps this much for the toolbar, up to a
 * share of the row, so that the text is cut off before the commands disappear in the overflow menu. The value does not
 * depend on what the toolbar currently shows.
 */
export const COMPACT_WIDTH_PROPERTY = '--tl-size-toolbar-compact';

const INITIAL_LAYOUT: ToolbarLayout = { compact: false, overflowCount: 0, width: null };

/**
 * The pass of the measurement a render belongs to: `full` lays every unit out inline with labels,
 * `compact` lays them out inline as icon buttons. Absent once the widths of the current groups are
 * known.
 */
type MeasurePhase = 'full' | 'compact' | null;

/** The widths read in the `full` pass, with the groups they were read for. */
interface FullWidths {
  groups: CliqueGroup[];
  widths: number[];
}

/**
 * The key an item is rendered with: the control it shows. The element of a button never becomes the one of another
 * command, so that the focus on it does not end up on a command the user has not chosen.
 */
function itemKey(item: unknown, index: number): string {
  return (item as { controlId?: string } | null | undefined)?.controlId ?? String(index);
}

/** The command of a toolbar that has the focus, or had it before a modal surface took it. */
interface FocusedCommand {
  /** The toolbar showing the command: a component is reused for the toolbar of another page. */
  controlId: string;

  element: HTMLElement;
}

/**
 * Keeps the focus at the toolbar when the command having it disables or removes itself: the toolbar element
 * takes it, so that Tab continues there. Never a command beside it, which the next Enter would run.
 *
 * <p>Whoever else moves the focus wins: the hand-over runs after the updates arriving together have rendered,
 * and only takes a focus that has no other place. While a modal surface is open it waits (see
 * {@link focusIfLost}). A toolbar that is gone itself takes nothing.</p>
 *
 * @returns The handlers for the toolbar element.
 */
function useKeepFocus(controlId: string, rootRef: React.RefObject<HTMLDivElement | null>) {
  const focusedRef = useRef<FocusedCommand | null>(null);

  // The focus has gone elsewhere: what becomes of the command does not matter any more. A modal surface
  // gives the focus back.
  useEffect(() => {
    const onFocusIn = (e: FocusEvent) => {
      const root = rootRef.current;
      if (focusedRef.current && root && !root.contains(e.target as Node) && !isBehindTrap(root)) {
        focusedRef.current = null;
      }
    };
    document.addEventListener('focusin', onFocusIn);
    return () => document.removeEventListener('focusin', onFocusIn);
  }, [rootRef]);

  // After each render, since a command changes with the state of its own, which the toolbar follows.
  useEffect(() => {
    const focused = focusedRef.current;
    if (!focused) return;
    if (!rootRef.current || focused.controlId !== controlId) {
      focusedRef.current = null;
      return;
    }
    if (isOperable(focused.element)) return;

    let stop = () => {};
    const timer = setTimeout(() => {
      stop = focusIfLost(() => {
        const root = rootRef.current;
        root?.setAttribute('tabindex', '-1');
        return root;
      }, active => active === focused.element);
    }, 0);
    return () => {
      clearTimeout(timer);
      stop();
    };
  });

  const onFocus = useCallback((e: React.FocusEvent) => {
    const element = e.target as HTMLElement;
    const root = rootRef.current;
    // The entries of a menu are children in React, but not in the document.
    if (root?.contains(element)) {
      focusedRef.current = element === root ? null : { controlId, element };
    }
  }, [controlId, rootRef]);

  const onBlur = useCallback((e: React.FocusEvent) => {
    const root = rootRef.current;
    if (!root || document.activeElement === e.target) return;
    if (e.target === focusedRef.current?.element && isOperable(focusedRef.current.element) && !isBehindTrap(root)) {
      focusedRef.current = null;
    }
  }, [rootRef]);

  // Once the focus has gone on, a press beside the commands does not focus the toolbar. Until then it stays
  // focusable, so that a dialog can give the focus back to it.
  const onMouseDown = useCallback((e: React.MouseEvent) => {
    const root = rootRef.current;
    if (root?.contains(e.target as Node) && document.activeElement !== root) {
      root.removeAttribute('tabindex');
    }
  }, [rootRef]);

  return { onFocus, onBlur, onMouseDown };
}

/** Whether the element is on the page and not disabled. */
function isOperable(element: HTMLElement): boolean {
  return element.isConnected && !element.matches(':disabled');
}

/**
 * Renders the given items of a clique group inline (side by side).
 */
const InlineGroup: React.FC<{ units: PlacedUnit[] }> = ({ units }) => {
  if (units.length === 0) return null;

  return (
    <div className="tl-toolbar__group">
      {units.map(placed => (
        <span key={itemKey(placed.unit.item, placed.index)} data-tlunit={placed.index}>
          <TLChild control={placed.unit.item} />
        </span>
      ))}
    </div>
  );
};

/**
 * Renders a clique group as a dropdown menu: the part `MenuTrigger` opening a tl-menu, whose
 * entries are the group's buttons, presented as menu items (ButtonDefaults `menu-item`). The menu
 * is in the shell of every floating surface (usePopupSurface) and stays mounted while closed; the
 * shell binds Escape, the focus trap and the outside press to the open state only.
 */
const MenuGroup: React.FC<{ group: CliqueGroup; align?: 'start' | 'end'; unitIndex?: number }> =
    ({ group, align = 'end', unitIndex }) => {
  const [open, setOpen] = useState(false);
  const triggerRef = useRef<HTMLButtonElement>(null);
  // The trigger looks like the buttons beside it.
  const inheritedAppearance = useButtonDefaults().appearance ?? 'ghost';
  const MenuTrigger = usePart('MenuTrigger');

  const close = useCallback(() => setOpen(false), []);

  const trigger = usePopupTrigger(open, setOpen, 'menu');

  // Placed at the trigger edge the group grows away from: a trailing group opens to the left of its
  // right edge, a leading one to the right of its left edge. While open, the focus is trapped in the
  // dropdown (on its first item) and returns when it closes, so keystrokes can't leak to the background.
  const { surfaceRef, setRefs, style } = usePopupSurface({
    open,
    anchor: triggerRef.current,
    placement: align === 'start' ? 'bottom-start' : 'bottom-end',
    onClose: close,
    initialFocus: 'first',
    // A press on the trigger is no press outside the dropdown: the trigger toggles it on its click.
    inside: [triggerRef],
  });

  // Arrows, Home, End move between the entries.
  const { onKeyDown } = useRovingMenu(surfaceRef, open);

  const visibleItems = group.items.filter(item => item != null);
  const sections = (group.subGroups ?? [])
    .map(sub => sub.items.filter(item => item != null))
    .filter(items => items.length > 0);
  if (visibleItems.length === 0 && sections.length === 0) return null;

  // Single item: render directly without dropdown. An icon-triggered menu (e.g. the
  // burger overflow) always stays a menu, so its trigger icon remains stable regardless
  // of how many items are currently enabled.
  if (visibleItems.length === 1 && sections.length === 0 && !group.icon) {
    return (
      <div className="tl-toolbar__group" data-tlunit={unitIndex}>
        <span>
          <TLChild control={visibleItems[0]} />
        </span>
      </div>
    );
  }

  // An icon (e.g. a burger "☰") renders as a compact icon-only trigger; the label is kept
  // as the accessible name instead of visible text (which would not be internationalized).
  const label = group.label ?? group.name;

  return (
    <div className="tl-toolbar__group" data-tlunit={unitIndex}>
      <MenuTrigger
        ref={triggerRef}
        appearance={inheritedAppearance}
        expanded={trigger.expanded}
        haspopup={trigger.haspopup}
        label={label}
        icon={group.icon}
        // Don't steal focus from the content (e.g. a table) on mouse-open: the menu acts on the
        // current selection, so focus should return there after a command's dialog closes. The
        // menu's own focus trap still moves focus into the dropdown while it is open.
        onMouseDown={(e) => e.preventDefault()}
        onClick={trigger.onClick}
      />
      {/* The dropdown stays mounted (only hidden when closed) so its item controls keep
          their live SSE subscription. If items were mounted lazily on open, they would read
          the toolbar's build-time snapshot and miss any executability change (e.g. a row
          getting selected) that happened while the menu was closed - showing stale
          (disabled) entries. It is portaled to document.body so a clipping ancestor cannot
          cut it off; React context (and thus the child controls) propagates through the
          portal. */}
      {createPortal(
        <div
          ref={setRefs}
          className="tl-popover tl-menu"
          role="menu"
          hidden={!open}
          style={open ? style : undefined}
          onClick={close}
          onKeyDown={onKeyDown}
          {...anchoredOverlayProps}
        >
          <ButtonDefaults appearance="menu-item" iconOnly={false} small={false}>
            {visibleItems.map((item, i) => <TLChild key={itemKey(item, i)} control={item} />)}
            {sections.map((items, si) => (
              <React.Fragment key={`sub-${si}`}>
                {(visibleItems.length > 0 || si > 0) && <MenuSeparator />}
                {items.map((item, i) => <TLChild key={itemKey(item, i)} control={item} />)}
              </React.Fragment>
            ))}
          </ButtonDefaults>
        </div>,
        document.body
      )}
    </div>
  );
};

/**
 * A toolbar that renders clique groups with separators and dropdown menus.
 *
 * State:
 * - groups: CliqueGroup[]
 * - overflow: 'none' | 'trailing' | 'leading' (the end at which commands that do not fit collapse)
 *
 * A collapsing toolbar states its full natural width as its own width, so what its host offers
 * it - the host sizes itself from that stated width - does not depend on what it currently shows.
 * Granted less, it first drops the labels of the buttons that carry an icon, then moves the units
 * that still do not fit - single items of an inline group, whole menu groups - into an overflow
 * menu at the collapsing end. It also tells its host the width it needs without labels
 * ({@link COMPACT_WIDTH_PROPERTY}). In a button bar ({@link ToolbarKeepsLabels}) the buttons keep their
 * labels: the units that do not fit go into the overflow menu at once.
 *
 * A group whose entries are all hidden offers nothing: it shows no trigger, no divider and takes no
 * place, until one of its entries is shown again. A toolbar without any other group renders nothing.
 *
 * When the command having the focus disables or removes itself, the toolbar element takes the focus.
 *
 * The buttons drop their labels themselves: the toolbar tells them through ButtonDefaults
 * (`iconOnly`). The widths of both presentations are therefore read in two passes, one render
 * each: first with labels, then compact. The toolbar measures again when the groups change, or when
 * a unit changes its width for another reason than the toolbar's own switch between the
 * presentations - a button that shows or hides itself or changes its label, or a toolbar that was
 * measured in a hidden host and is shown.
 */
const TLToolbar: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState();
  const groups = (state.groups as CliqueGroup[] | undefined) ?? NO_GROUPS;
  const overflowEnd = (state.overflow as OverflowEnd) ?? 'none';
  const collapsible = overflowEnd !== 'none';
  const i18n = useI18N(I18N_KEYS);
  const Divider = usePart('Divider');

  // The buttons of a toolbar are ghost unless the container the toolbar sits in has chosen
  // otherwise: a window footer or a panel button bar says secondary, an app bar says ghost.
  const inherited = useButtonDefaults();
  const appearance = inherited.appearance ?? 'ghost';
  // A button bar (a window footer, the button bar of a panel) keeps the labels of its buttons.
  const keepLabels = useContext(ToolbarKeepsLabels);

  const rootRef = useRef<HTMLDivElement>(null);
  const keepFocus = useKeepFocus(controlId, rootRef);
  const metricsRef = useRef<Metrics | null>(null);
  const measuredRef = useRef<CliqueGroup[] | null>(null);
  const fullRef = useRef<FullWidths | null>(null);
  const [measurePhase, setMeasurePhase] = useState<MeasurePhase>(null);
  const [layout, setLayout] = useState<ToolbarLayout>(INITIAL_LAYOUT);
  const [, setResizeTick] = useState(0);

  // The unit widths the settled toolbar shows (those of its current presentation); absent while it
  // measures or has nothing measured. Read by the unit observer, which outlives the renders.
  const shownWidthsRef = useRef<number[] | null>(null);
  const unitObserverRef = useRef<ResizeObserver | null>(null);
  const observedUnitsRef = useRef<Set<Element>>(new Set());

  // The host that was told the compact width.
  const hostRef = useRef<HTMLElement | null>(null);
  const tellHost = useCallback((host: HTMLElement | null, compactWidth: number) => {
    if (hostRef.current !== host) hostRef.current?.style.removeProperty(COMPACT_WIDTH_PROPERTY);
    hostRef.current = host;
    host?.style.setProperty(COMPACT_WIDTH_PROPERTY, compactWidth + 'px');
  }, []);
  useLayoutEffect(() => () => tellHost(null, 0), [tellHost]);

  // The live states of the entries: a group whose entries are all hidden offers nothing. The entries
  // of such a group are not rendered, so the toolbar reads their states itself.
  const entries = useMemo(() => groups.flatMap(g => g.items.filter(item => item != null)), [groups]);
  const entryStates = useChildStates(entries);
  // Keyed by which entries are hidden, so that another change of an entry (e.g. its enablement)
  // leaves the groups shown - and with them the measurement - as they are.
  const hiddenKey = entryStates.map(entryState => (entryState.hidden === true ? '1' : '0')).join('');
  const hiddenEntries = useMemo(() => {
    const hidden = new Set<unknown>();
    entries.forEach((entry, i) => {
      if (hiddenKey[i] === '1') hidden.add(entry);
    });
    return hidden;
  }, [entries, hiddenKey]);

  // Groups with at least one item offered, and the unit sequence they decompose into. An inline
  // group with another button shown keeps its hidden buttons, which take no width (see widthOf).
  const { visibleGroups, units } = useMemo(() => {
    const shown = groups.filter(g => g.items.some(item => item != null && !hiddenEntries.has(item)));
    const sequence: ToolbarUnit[] = [];
    shown.forEach((group, groupIndex) => {
      if (group.display === 'menu') {
        sequence.push({ groupIndex });
      } else {
        group.items.filter(item => item != null)
          .forEach(item => sequence.push({ groupIndex, item }));
      }
    });
    return { visibleGroups: shown, units: sequence };
  }, [groups, hiddenEntries]);

  // The widths of the current groups are not known yet: this render lays everything out inline,
  // with labels (`full`) or compact, which is what the measuring effect below reads. The first
  // render after a change of the groups shown is already the `full` pass.
  const phase: MeasurePhase = collapsible && measuredRef.current !== visibleGroups
    ? (measurePhase ?? 'full')
    : null;
  const measuring = phase !== null;
  const settled = collapsible && !measuring && metricsRef.current != null;
  const compact = settled && layout.compact;
  const overflowCount = settled ? layout.overflowCount : 0;

  /** The width the toolbar occupies when it shows the units of the given range. */
  const widthOf = useCallback((metrics: Metrics, widths: number[], from: number, to: number,
      withTrigger: boolean) => {
    let content = 0;
    let groupCount = 0;
    let previousGroup = -1;
    let shownInGroup = 0;
    for (let i = from; i < to; i++) {
      const unit = units[i];
      if (unit.groupIndex !== previousGroup) {
        groupCount++;
        previousGroup = unit.groupIndex;
        shownInGroup = 0;
      }
      const width = widths[i];
      if (width <= 0) {
        // The button of this unit is hidden, so the item is dropped from the layout altogether:
        // it takes neither width nor a gap.
        continue;
      }
      if (shownInGroup > 0) {
        content += metrics.itemGap;
      }
      content += width;
      shownInGroup++;
    }
    const separators = Math.max(0, groupCount - 1);
    // Flex children of the toolbar: the groups, the separators between them, the trigger.
    const children = groupCount + separators + (withTrigger ? 1 : 0);
    return content + separators * metrics.separator + Math.max(0, children - 1) * metrics.gap
      + (withTrigger ? metrics.trigger : 0);
  }, [units]);

  useLayoutEffect(() => {
    const root = rootRef.current;
    shownWidthsRef.current = settled
      ? (compact ? metricsRef.current!.compact : metricsRef.current!.full)
      : null;
    if (!root || !collapsible) {
      // Nothing to measure: a pass begun before must not leave the buttons compact.
      if (measurePhase !== null) setMeasurePhase(null);
      tellHost(null, 0);
      return;
    }

    // Whether this render has just read the widths of the current groups.
    let measured = false;
    if (phase === 'full') {
      const widths = readUnits(root, units.length);
      if (keepLabels) {
        // No compact presentation: the buttons keep their labels, so the full widths are the only ones.
        metricsRef.current = metricsOf(root, widths, widths);
        measuredRef.current = visibleGroups;
        setMeasurePhase(null);
        measured = true;
      } else {
        fullRef.current = { groups: visibleGroups, widths };
        setMeasurePhase('compact');
        return;
      }
    }
    if (phase === 'compact') {
      const full = fullRef.current;
      if (!full || full.groups !== visibleGroups) {
        // The groups changed between the passes: the widths read do not belong together.
        setMeasurePhase('full');
        return;
      }
      metricsRef.current = metricsOf(root, full.widths, readUnits(root, units.length));
      measuredRef.current = visibleGroups;
      fullRef.current = null;
      setMeasurePhase(null);
      measured = true;
    }
    const metrics = metricsRef.current;
    if (!metrics) return;

    const natural = widthOf(metrics, metrics.full, 0, units.length, false);
    const stated = Math.ceil(natural);
    if (measured) {
      // The measuring render leaves the toolbar unconstrained, so that the widths just read are
      // the natural ones. State the width the settled render gives it before asking how much is
      // granted - a stated width is what the host sizes itself from, a flex base size is not.
      root.style.width = stated + 'px';
      root.style.flexShrink = '';
    }
    tellHost(root.parentElement, Math.ceil(widthOf(metrics, metrics.compact, 0, units.length, false)));
    const available = root.getBoundingClientRect().width;
    // A toolbar of a hidden host measures zero - keep the presentation it has.
    if (available <= 0) return;

    let nextCompact = false;
    let nextOverflow = 0;
    if (available + EPSILON < natural) {
      nextCompact = !keepLabels;
      if (available + EPSILON < widthOf(metrics, metrics.compact, 0, units.length, false)) {
        // Collapse units from the collapsing end until the rest fits beside the trigger.
        nextOverflow = units.length;
        for (let collapsed = 1; collapsed <= units.length; collapsed++) {
          const from = overflowEnd === 'leading' ? collapsed : 0;
          const to = overflowEnd === 'leading' ? units.length : units.length - collapsed;
          if (widthOf(metrics, metrics.compact, from, to, true) <= available + EPSILON) {
            nextOverflow = collapsed;
            break;
          }
        }
      }
    }
    if (layout.compact !== nextCompact || layout.overflowCount !== nextOverflow
        || layout.width !== stated) {
      setLayout({ compact: nextCompact, overflowCount: nextOverflow, width: stated });
    }
  });

  // The available width is what the host grants, so the presentation follows the host's size.
  useEffect(() => {
    const root = rootRef.current;
    if (!root || !collapsible || typeof ResizeObserver === 'undefined') return;
    const observer = new ResizeObserver(() => setResizeTick(tick => tick + 1));
    observer.observe(root);
    return () => observer.disconnect();
  }, [collapsible]);

  // A unit that changes its width on its own (a button showing or hiding itself, a changed label)
  // invalidates the measurement. The root is observed as well, so that a toolbar shown again checks
  // its units even if none of them changes its width on the way.
  useEffect(() => {
    if (!collapsible || typeof ResizeObserver === 'undefined') return;
    const observed = observedUnitsRef.current;
    const observer = new ResizeObserver(() => {
      const shown = shownWidthsRef.current;
      const root = rootRef.current;
      // During a measuring pass the widths change by design.
      if (!shown || !root) return;
      // A toolbar of a hidden host measures zero - nothing to compare.
      if (root.getBoundingClientRect().width <= 0) return;
      for (const element of observed) {
        if (element === root) continue;
        const index = Number((element as HTMLElement).dataset.tlunit);
        const width = element.getBoundingClientRect().width;
        // The toolbar's own switch between the presentations keeps the widths of the presentation
        // shown; units moved to the overflow menu are not rendered inline and thus not observed.
        if (Math.abs(width - (shown[index] ?? 0)) > EPSILON) {
          measuredRef.current = null;
          shownWidthsRef.current = null;
          setResizeTick(tick => tick + 1);
          return;
        }
      }
    });
    unitObserverRef.current = observer;
    return () => {
      observer.disconnect();
      observed.clear();
      unitObserverRef.current = null;
    };
  }, [collapsible]);

  // Observes the root and the units rendered inline, whatever render added or removed them.
  useEffect(() => {
    const observer = unitObserverRef.current;
    if (!observer) return;
    const root = rootRef.current;
    const observed = observedUnitsRef.current;
    const current = new Set<Element>(root ? [root, ...root.querySelectorAll('[data-tlunit]')] : []);
    for (const element of observed) {
      if (!current.has(element)) {
        observer.unobserve(element);
        observed.delete(element);
      }
    }
    for (const element of current) {
      if (!observed.has(element)) {
        observer.observe(element);
        observed.add(element);
      }
    }
  });

  if (visibleGroups.length === 0) return null;

  const firstShown = overflowEnd === 'leading' ? overflowCount : 0;
  const afterShown = overflowEnd === 'leading' ? units.length : units.length - overflowCount;

  // The units still laid out inline, cut into the groups they belong to.
  const shownGroups: { group: CliqueGroup; units: PlacedUnit[] }[] = [];
  for (let i = firstShown; i < afterShown; i++) {
    const unit = units[i];
    const last = shownGroups[shownGroups.length - 1];
    if (last && last.group === visibleGroups[unit.groupIndex]) {
      last.units.push({ index: i, unit });
    } else {
      shownGroups.push({ group: visibleGroups[unit.groupIndex], units: [{ index: i, unit }] });
    }
  }

  // The collapsed units, each group contributing one section of the overflow menu.
  const overflowSections: CliqueGroup[] = [];
  const collapsedFrom = overflowEnd === 'leading' ? 0 : units.length - overflowCount;
  const collapsedTo = overflowEnd === 'leading' ? overflowCount : units.length;
  for (let i = collapsedFrom; i < collapsedTo; i++) {
    const unit = units[i];
    const group = visibleGroups[unit.groupIndex];
    const items = unit.item !== undefined ? [unit.item] : group.items.filter(item => item != null);
    const last = overflowSections[overflowSections.length - 1];
    if (last && last.name === group.name) {
      last.items.push(...items);
    } else {
      overflowSections.push({ name: group.name, display: 'inline', items });
    }
  }

  const overflowGroup: CliqueGroup = {
    name: 'overflow',
    display: 'menu',
    label: i18n['js.toolbar.overflow'],
    icon: OVERFLOW_ICON,
    items: [],
    subGroups: overflowSections,
  };
  const trigger = overflowCount > 0
    ? <MenuGroup group={overflowGroup} align={overflowEnd === 'leading' ? 'start' : 'end'} />
    : null;

  // While measuring, the toolbar takes the width it needs, so that the widths read from it are
  // the natural ones of its units. Afterwards it states that natural width as its own width and
  // gives it up again down to its overflow trigger.
  let toolbarStyle: React.CSSProperties | undefined;
  if (measuring) {
    toolbarStyle = { width: 'auto', flexShrink: 0 };
  } else if (settled && layout.width != null) {
    toolbarStyle = { width: layout.width };
  }

  return (
    <ButtonDefaults appearance={appearance} iconOnly={collapsible && !keepLabels && (phase === 'compact' || compact)}>
      <div
        id={controlId}
        ref={rootRef}
        className={rootClassName(state, 'tl-toolbar')}
        role="toolbar"
        aria-label={i18n['js.toolbar.label']}
        data-tl-overflow={collapsible ? overflowEnd : undefined}
        data-tl-compact={compact ? '' : undefined}
        style={toolbarStyle}
        {...keepFocus}
      >
        {overflowEnd === 'leading' && trigger}
        {shownGroups.map((shown, i) => (
          <React.Fragment key={shown.group.name}>
            {i > 0 && <Divider orientation="vertical" className={SEPARATOR_CLASS} />}
            {shown.group.display === 'menu'
              ? <MenuGroup group={shown.group} unitIndex={shown.units[0].index} />
              : <InlineGroup units={shown.units} />
            }
          </React.Fragment>
        ))}
        {overflowEnd === 'trailing' && trigger}
      </div>
    </ButtonDefaults>
  );
};

/**
 * Reads the width of every unit in the presentation the toolbar currently renders, while all
 * units are laid out inline. A unit whose button is hidden reads zero.
 */
function readUnits(root: HTMLElement, unitCount: number): number[] {
  const widths = new Array<number>(unitCount).fill(0);
  root.querySelectorAll<HTMLElement>('[data-tlunit]').forEach(element => {
    const index = Number(element.dataset.tlunit);
    if (index >= 0 && index < unitCount) {
      widths[index] = element.getBoundingClientRect().width;
    }
  });
  return widths;
}

/**
 * The metrics of the toolbar: the unit widths of both passes, with the gaps and the separator
 * width read from the stylesheet and the width of the overflow trigger.
 */
function metricsOf(root: HTMLElement, full: number[], compact: number[]): Metrics {
  const rootStyle = getComputedStyle(root);
  const gap = parseFloat(rootStyle.columnGap) || 0;
  const groupElement = root.querySelector('.tl-toolbar__group');
  const itemGap = groupElement ? (parseFloat(getComputedStyle(groupElement).columnGap) || gap) : gap;
  const separatorElement = root.querySelector('.' + SEPARATOR_CLASS);
  const separator = separatorElement ? separatorElement.getBoundingClientRect().width : 1;
  // The trigger is rendered only once something overflows; it is an icon button, whose width is the
  // size-control token - read, not guessed.
  return { full, compact, gap, itemGap, separator, trigger: tokenPx(root, '--tl-size-control', 32) };
}

export default TLToolbar;
