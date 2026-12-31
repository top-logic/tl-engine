import {
  React, useTLState, useTLCommand, useI18N, usePart, TLChild, rootClassName, ThemeIcon, ICON_ROW_MENU,
  isInteractiveTarget, VisibleText, visibleString, isContextMenuKey, stateAttr, useMenuTarget, MENU_TARGET_STATE, REPORTS_CONTEXT_MENU,
  useFileDrop, dropItemAt, DROP_MODE_ONTO, useFill, FillBarrier,
  keyboardEntryProps,
} from 'tl-react-bridge';
import type { TLCellProps, DataListStateJson, ChildControlJson, FileDropPlace } from 'tl-react-bridge';
import { SearchField } from './SearchField';
import { useEntryKey } from './entryKey';
import { useRevealSelected } from './revealSelected';

const { useEffect, useMemo, useRef, useState } = React;

/** The command selecting a row, see DataListStateJson. */
export const CMD_SELECT = 'select';

/** The command opening the commands of a row, see DataListStateJson. */
export const CMD_ROW_MENU = 'rowMenu';

/** The command telling the context menu around the list the row it is opened on (`DataListControl.CMD_CONTEXT_MENU`). */
export const CMD_CONTEXT_MENU = 'contextMenu';

/** Argument of {@link CMD_SELECT}, {@link CMD_ROW_MENU} and {@link CMD_CONTEXT_MENU}: the ID of the row. */
export const ARG_ID = 'id';

/** Argument of {@link CMD_ROW_MENU}: the client x coordinate to open the menu at. */
export const ARG_X = 'x';

/** Argument of {@link CMD_ROW_MENU}: the client y coordinate to open the menu at. */
export const ARG_Y = 'y';

const I18N_KEYS = {
  'js.dataList.search': 'Search',
  'js.dataList.empty': 'Nothing to show.',
  'js.dataList.noMatch': 'No matching entries.',
  'js.dataList.rowActions': 'Actions',
};

type Labels = Record<keyof typeof I18N_KEYS, string>;

type Row = DataListStateJson.Row;
type Line = DataListStateJson.Line;

interface RowGroup {
  label: string;
  rows: Row[];
}

/** Buckets rows by their server-computed group label, groups in first-appearance order. */
function groupRows(rows: Row[]): RowGroup[] {
  const order: string[] = [];
  const groups = new Map<string, Row[]>();
  for (const row of rows) {
    const label = row.group ?? '';
    let bucket = groups.get(label);
    if (!bucket) {
      bucket = [];
      groups.set(label, bucket);
      order.push(label);
    }
    bucket.push(row);
  }
  return order.map((label) => ({ label, rows: groups.get(label)! }));
}

/**
 * The text of the first line of a row, its name in tooltips and in the name of its trigger, with its
 * invisible characters named where the line names them.
 */
function firstText(row: Row): string {
  const line = row.lines?.[0];
  const text = line?.text ?? '';
  return line?.markInvisible ? visibleString(text) : text;
}

/**
 * Options of a focus moved by the list itself to where the user's place in it is now: shown with
 * its ring whatever device moved it there (the `focusVisible` option of the HTML standard, which the
 * DOM types of TypeScript do not know yet).
 */
const FOCUS_VISIBLE = { focusVisible: true } as FocusOptions;

/** The word of the state attribute of an entry that cannot be selected. */
const STATE_LOCKED = 'locked';

/** Where on the list the event is: on a row, if files are dropped onto a row, or beside the rows. */
function placeAt(event: React.DragEvent, modes: readonly string[]): FileDropPlace {
  const key = modes.includes(DROP_MODE_ONTO)
    ? dropItemAt(event, '.tl-list__item', '.tl-list')?.dataset.dropRow
    : undefined;
  return key === undefined ? { key: null, zone: 'none' } : { key, zone: 'middle' };
}

/** Selects the selected entry within the body of the list. */
const SELECTED_ENTRY = '.tl-list__main[aria-current="true"]';

/** What the parts of the list need. */
interface ListPartsProps {
  labels: Labels;
  title: string;
  buttons: ChildControlJson[];
  search: boolean;
  query: string;
  onQuery: (query: string) => void;
  groups: RowGroup[];
  emptyText: string;
  /** Whether the row is displayed as selected. */
  isSelected: (row: Row) => boolean;
  /** The entry the keyboard enters the list at; `undefined` in a list without entries, which takes the focus itself. */
  entryId: string | undefined;
  onSelect: (row: Row) => void;
  /**
   * The menu requested on a row by the mouse or the keyboard, before the event goes on to a context menu region
   * around the list.
   */
  onRowContextMenu: (row: Row, event: React.SyntheticEvent) => void;
  /** Whether the context menu around the list is open on the row. */
  isMenuTarget: (row: Row) => boolean;
  /** The state of the row as target of the files dragged over the list. */
  dropState: (row: Row) => string | undefined;
  showRowMenu: boolean;
  revealRowMenu: boolean;
  onRowMenu: (row: Row, event: React.MouseEvent<HTMLElement>) => void;
  triggerRef: (row: Row, node: HTMLButtonElement | null) => void;
  bodyRef?: React.Ref<HTMLDivElement>;
}

/** Header, commands, search and body of the list (design system: tl-list). */
function ListParts(props: ListPartsProps) {
  const MenuTrigger = usePart('MenuTrigger');
  const Avatar = usePart('Avatar');
  const Badge = usePart('Badge');
  const { labels, title, query } = props;

  return (
    <>
      {/* A header without a title is an empty bar; leave it out. */}
      <div className="tl-list__header" hidden={!title}>
        {title ? <span className="tl-list__title tl-type-heading-sm">{title}</span> : null}
      </div>

      {/*
        * A command is the engine's command button: it shows its command's state - hidden, disabled
        * with the reason as tooltip - and runs the command itself.
        */}
      {props.buttons.length > 0 ? (
        <div className="tl-list__commands">
          {props.buttons.map((button) => (
            <TLChild key={button.controlId} control={button} />
          ))}
        </div>
      ) : null}

      {props.search ? (
        <SearchField
          className="tl-list__search"
          value={query}
          onChange={props.onQuery}
          label={labels['js.dataList.search']}
          placeholder={labels['js.dataList.search']}
        />
      ) : null}

      {
        <div className="tl-list__body" aria-live="polite" tabIndex={-1} ref={props.bodyRef}
          {...keyboardEntryProps(props.entryId === undefined)}>
          {props.groups.length === 0 ? (
            <p className="tl-list__message tl-type-label">
              {query ? labels['js.dataList.noMatch'] : props.emptyText}
            </p>
          ) : null}
          {/*
            * One list for all groups, the head of a group an item of its own among the entries: an entry that moves
            * to another group stays the same element, and React gives an element it moves the focus back without
            * scrolling. The entry, its trigger and the content of its template so keep the focus, and a menu
            * opened from the entry finds the element it returns the focus to.
            */}
          {props.groups.length > 0 ? (
            <ul className="tl-list__items" aria-label={title || undefined}>
              {props.groups.flatMap((group, index) => [
                group.label ? (
                  <li key={`group:${group.label}`} className="tl-list__group">
                    <h2 className="tl-list__subheader tl-type-label-strong">{group.label}</h2>
                  </li>
                ) : index > 0 ? (
                  // Entries without a group: only the gap to the group before them.
                  <li key="group:" className="tl-list__group" role="presentation" />
                ) : null,
                ...group.rows.map((row) => (
                  <li
                    key={`row:${row.id}`}
                    className={['tl-list__item', row.cssClass].filter(Boolean).join(' ')}
                    data-drop-row={row.id}
                    data-tl-state={stateAttr(row.locked && STATE_LOCKED, props.isMenuTarget(row) && MENU_TARGET_STATE,
                      props.dropState(row))}
                    onContextMenu={(event) => props.onRowContextMenu(row, event)}
                    onKeyDown={(event) => {
                      if (isContextMenuKey(event)) props.onRowContextMenu(row, event);
                    }}
                  >
                    <button
                      type="button"
                      className="tl-list__main"
                      aria-current={props.isSelected(row) ? 'true' : undefined}
                      aria-disabled={row.locked ? 'true' : undefined}
                      title={firstText(row)}
                      {...keyboardEntryProps(row.id === props.entryId)}
                      onClick={() => props.onSelect(row)}
                    >
                      {row.leading ? (
                        <span className="tl-list__leading">
                          {row.leading.icon ? (
                            <ThemeIcon encoded={row.leading.icon} className="tl-icon-md" />
                          ) : (
                            // The name of the avatar is what the lines say; the button reads it once.
                            <Avatar name={row.leading.name || null} src={row.leading.image || null} decorative />
                          )}
                        </span>
                      ) : null}
                      <span className="tl-list__text">
                        {(row.lines ?? []).map((line: Line, index: number) => {
                          // A line whose value is empty for this row - a state the row is not in - is
                          // not drawn, so it leaves no gap.
                          if (index > 0 && !line.text) return null;
                          const emphasis = line.emphasis ?? (index === 0 ? 'primary' : 'secondary');
                          const shown = line.markInvisible ? <VisibleText text={line.text ?? ''} /> : line.text;
                          return emphasis === 'primary' ? (
                            <span key={index} className="tl-list__primary tl-type-body">{shown}</span>
                          ) : (
                            <span key={index} className="tl-list__secondary tl-type-label">{shown}</span>
                          );
                        })}
                      </span>
                      {row.trailing && !row.trailing.control ? (
                        row.trailing.badge ? (
                          <span className="tl-list__trailing"><Badge content={row.trailing.text} /></span>
                        ) : (
                          <span className="tl-list__trailing tl-type-label">{row.trailing.text}</span>
                        )
                      ) : null}
                    </button>
                    {row.trailing?.control ? (
                      // Content of the application's template: beside the button of the entry, not
                      // in it, since it may hold interactive elements of its own. A click on such an
                      // element is left to it; a click on anything else selects the entry, like a
                      // click on the button.
                      <span
                        className="tl-list__trailing"
                        onClick={(event) => {
                          if (!isInteractiveTarget(event.target)) props.onSelect(row);
                        }}
                      >
                        <FillBarrier><TLChild control={row.trailing.control} /></FillBarrier>
                      </span>
                    ) : null}
                    {props.showRowMenu ? (
                      <MenuTrigger
                        appearance="ghost"
                        small
                        expanded={false}
                        icon={ICON_ROW_MENU}
                        label={`${labels['js.dataList.rowActions']}: ${firstText(row)}`}
                        className={props.revealRowMenu ? 'tl-reveal-on-hover' : undefined}
                        ref={(node: HTMLButtonElement | null) => props.triggerRef(row, node)}
                        onClick={(event) => props.onRowMenu(row, event)}
                      />
                    ) : null}
                  </li>
                )),
              ])}
            </ul>
          ) : null}
        </div>
      }
    </>
  );
}

/**
 * A selectable, groupable, searchable list of objects in the style of a contact or message list
 * (design system: tl-list), the client of the element `<data-list>`.
 *
 * The state is described by DataListStateJson. The rows come from the server; search is
 * client-side, a row click sends {@link CMD_SELECT}, the trigger of a row {@link CMD_ROW_MENU}.
 * In front of the lines a row shows an icon or an avatar (part `Avatar`), after them metadata text, a
 * badge (part `Badge`), or the control of the application's template for the row, beside the button of
 * the entry. A right click or the context menu key on a row tells the row to a context menu region
 * (`<context-menu>`) around the list ({@link CMD_CONTEXT_MENU}), which opens its menu then; the selection stays.
 *
 * Files dragged from outside the browser are dropped on the list or on one of its rows, a locked one included, as its
 * state offers ({@link useFileDrop}).
 *
 * The list takes the height its container has left and scrolls its rows itself; in a flow region it is as high as all
 * its rows ({@link useFill}).
 *
 * A locked row cannot be selected: a click on it does nothing. Its own trigger, the control of its template
 * and the menu of a region around the list stay available.
 */
const TLDataList: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState<Partial<DataListStateJson> & { [REPORTS_CONTEXT_MENU]?: boolean }>();
  const command = useTLCommand();
  const { openedOn: menuOpenedOn, announce: announceMenuTarget } = useMenuTarget();
  const labels = useI18N(I18N_KEYS) as Labels;
  const fileDrop = useFileDrop(placeAt);
  const fillClass = useFill(state.hidden !== true, true);

  const rows = useMemo(() => (Array.isArray(state.rows) ? state.rows : []), [state.rows]);
  const buttons = useMemo(() => (Array.isArray(state.buttons) ? state.buttons : []), [state.buttons]);
  const selectedId = state.selectedId ?? '';
  const alsoSelectedIds = state.alsoSelectedIds ?? [];
  const search = state.search === true;
  const title = state.title ?? '';
  const emptyText = state.emptyText || labels['js.dataList.empty'];
  /*
   * Row actions. The server says whether there is a menu to open at all - it is off without row
   * commands, and off where the frame has no menu to open (a list outside an `<app-shell>`) - and
   * when the trigger is shown. `hover` is the reveal of tl-reveal-on-hover; on a touch device, where
   * there is no hover, the same rule shows it permanently.
   */
  const rowActions = state.rowActions ?? 'hover';
  const showRowMenu = state.hasRowMenu === true && rowActions !== 'none';

  const [query, setQuery] = useState('');
  const groups = useMemo(() => {
    const normalized = search ? query.trim().toLocaleLowerCase() : '';
    const visible = normalized
      ? rows.filter((row) => (row.lines ?? []).some((line) => (line.text ?? '').toLocaleLowerCase().includes(normalized)))
      : rows;
    return groupRows(visible);
  }, [query, rows, search]);

  /*
   * Where focus goes when the row whose menu was open disappears - which is what a Delete in that
   * menu does. Left alone, focus falls back to <body> and a keyboard user loses their place in the
   * list; it moves to the neighbouring row's trigger instead (the one before, else the one after,
   * else the list itself).
   */
  const triggers = useRef(new Map<string, HTMLButtonElement>());
  const menuRow = useRef('');
  const previousIds = useRef<string[]>([]);
  const body = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    const ids = rows.map((row) => row.id);
    const before = previousIds.current;
    previousIds.current = ids;
    const opened = menuRow.current;
    if (!opened || ids.includes(opened)) return;
    menuRow.current = '';
    const gone = before.indexOf(opened);
    if (gone < 0) return;
    const neighbour =
      [...before.slice(0, gone)].reverse().find((id) => ids.includes(id)) ??
      before.slice(gone + 1).find((id) => ids.includes(id));
    // The trigger is revealed only while it shows the focus ring (tl-reveal-on-hover): moved here by
    // code after a Delete chosen with the mouse, the focus would otherwise land on an invisible button.
    const target = neighbour ? triggers.current.get(neighbour) : null;
    if (target) target.focus(FOCUS_VISIBLE);
    else body.current?.focus(FOCUS_VISIBLE);
  }, [rows]);

  const isEntry = (id: string) => groups.some((group) => group.rows.some((row) => row.id === id));
  const entryId = useEntryKey(selectedId || undefined, isEntry) ?? groups[0]?.rows[0]?.id;
  const revealed = useMemo(() => ({}), [rows, selectedId]);
  useRevealSelected(body, revealed, { selected: SELECTED_ENTRY, isFiltered: search && query.trim() !== '' });

  const menuTargetKey = (row: Row) => `${controlId}:${row.id}`;

  const shared = {
    labels,
    title,
    buttons,
    search,
    query,
    onQuery: setQuery,
    groups,
    emptyText,
    isSelected: (row: Row) => row.id === selectedId || alsoSelectedIds.includes(row.id),
    entryId,
    onSelect: (row: Row) => {
      if (row.locked) return;
      void command(CMD_SELECT, { [ARG_ID]: row.id });
    },
    /*
     * The event is left alone, so that it reaches the menu region; the commands of the page go
     * through one FIFO channel, so the row reaches the server before the region asks for its menu.
     */
    onRowContextMenu: (row: Row, event: React.SyntheticEvent) => {
      if (state[REPORTS_CONTEXT_MENU] !== true || !event.currentTarget.contains(event.target as Node)) return;
      announceMenuTarget(menuTargetKey(row));
      void command(CMD_CONTEXT_MENU, { [ARG_ID]: row.id });
    },
    isMenuTarget: (row: Row) => menuOpenedOn === menuTargetKey(row),
    dropState: (row: Row) => fileDrop.itemState(row.id),
    showRowMenu,
    revealRowMenu: rowActions !== 'always',
    onRowMenu: (row: Row, event: React.MouseEvent<HTMLElement>) => {
      menuRow.current = row.id;
      void command(CMD_ROW_MENU, {
        [ARG_ID]: row.id,
        [ARG_X]: Math.round(event.clientX),
        [ARG_Y]: Math.round(event.clientY),
      });
    },
    triggerRef: (row: Row, node: HTMLButtonElement | null) => {
      if (node) triggers.current.set(row.id, node);
      else triggers.current.delete(row.id);
    },
  };

  return (
    <div
      id={controlId}
      className={rootClassName(state, 'tl-list', fillClass)}
      aria-label={title || undefined}
      aria-busy={fileDrop.busy || undefined}
      data-tl-state={fileDrop.rootState}
      onDragOver={fileDrop.onDragOver}
      onDragLeave={fileDrop.onDragLeave}
      onDrop={fileDrop.onDrop}
    >
      {fileDrop.overlay}
      <ListParts {...shared} bodyRef={body} />
    </div>
  );
};

export default TLDataList;
