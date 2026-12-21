/**
 * The overview of the keyboard shortcuts: a modal dialog listing the keys in force on the page when
 * it opened, with what they do, grouped by the area they hold in - first the innermost (an open
 * dialog, a table with the focus), then the page, then the keys that hold everywhere.
 *
 * <p>`?` opens it (a binding of the {@link globalScope global scope}, so also from a dialog; in a
 * text field `?` is typed), as do the entry "Keyboard shortcuts" of the user menu and
 * {@link showShortcuts}. Escape, the close buttons and a press beside the dialog close it. The focus
 * starts on the close button of the footer, the primary button of the dialog, as in a window without
 * fields.</p>
 *
 * <p>The keys of all groups stand in one table (design system component `shortcuts`), so that the
 * columns line up across the groups; each group is a row group named by its heading row. The keys of
 * a scope with the same description form one row ({@link activeShortcuts}).</p>
 *
 * <p>The dialog is a React root of its own, wrapped like every root of the bridge (see
 * {@link wrapRoot}), drawn with the classes of the dialog of the design system and the part
 * `Button`.</p>
 */
import React, { useRef, useSyncExternalStore } from 'react';
import { createRoot } from 'react-dom/client';
import { useFormatGesture } from './gesture-format';
import { cachedTranslations, useI18N } from './i18n';
import { ICON_CLOSE } from './icons';
import { addBinding, globalScope, pageScope, type ShortcutGroup } from './keyboard-dispatcher';
import { usePart } from './parts';
import { wrapRoot } from './root-wrapper';
import { closeShortcuts, shownShortcuts, showShortcuts, subscribeShortcuts } from './shortcuts';
import { EscapeToClose, KeyboardScopeProvider, useFocusTrap } from './tl-react-bridge';

/** The key opening the overview, a binding of the global scope. */
export const SHORTCUTS_GESTURE = '?';

/** ID of the element the overview is rendered into. */
const HOST_ID = 'tl-shortcuts-host';

/** ID of the title of the dialog, its accessible name. */
const TITLE_ID = 'tl-shortcuts-title';

/** Prefix of the IDs of the headings of the groups, followed by the ID of the group's scope. */
const GROUP_ID_PREFIX = 'tl-shortcuts-group-';

/** I18N key of the title of the overview, also the name of {@link SHORTCUTS_GESTURE} in it. */
const KEY_TITLE = 'js.shortcuts.title';

/** I18N key of the label of the button closing the overview. */
const KEY_CLOSE = 'js.shortcuts.close';

/** I18N key of the text of an overview without keys. */
const KEY_NONE = 'js.shortcuts.none';

/** I18N key of the heading of the keys of the page. */
const KEY_PAGE = 'js.shortcuts.page';

/** I18N key of the heading of the keys holding everywhere (the global scope). */
const KEY_EVERYWHERE = 'js.shortcuts.everywhere';

/** Texts of the overview; the server translates them (I18NConstants). */
const I18N_KEYS = {
  [KEY_TITLE]: 'Keyboard shortcuts',
  [KEY_CLOSE]: 'Close',
  [KEY_NONE]: 'There are no keyboard shortcuts on this page.',
  [KEY_PAGE]: 'Page',
  [KEY_EVERYWHERE]: 'Everywhere',
};

/** The element the overview is rendered into, once {@link initShortcutsOverview} ran. */
let _host: HTMLDivElement | null = null;

/** The heading of the keys of a scope, `undefined` for none. */
function groupHeading(group: ShortcutGroup, i18n: Record<string, string>): string | undefined {
  if (group.scope === pageScope()) {
    return i18n[KEY_PAGE];
  }
  if (group.scope === globalScope()) {
    return i18n[KEY_EVERYWHERE];
  }
  return group.scope.label?.() || undefined;
}

/** The table of the given groups of keys. */
const ShortcutsTable: React.FC<{ groups: readonly ShortcutGroup[]; i18n: Record<string, string> }> = (
  { groups, i18n }) => {
  const formatGesture = useFormatGesture();
  return (
    <table className="tl-shortcuts tl-type-body" aria-label={i18n[KEY_TITLE]}>
      {groups.map(group => {
        const headingId = GROUP_ID_PREFIX + group.scope.id;
        return (
          <tbody key={group.scope.id} aria-labelledby={headingId}>
            <tr>
              <th id={headingId} className="tl-shortcuts__group tl-type-body-strong" colSpan={2} scope="colgroup">
                {groupHeading(group, i18n)}
              </th>
            </tr>
            {group.shortcuts.map(shortcut => (
              <tr key={shortcut.label} className="tl-shortcuts__row">
                <th className="tl-shortcuts__keys tl-type-body" scope="row">
                  <span className="tl-shortcuts__key-list">
                    {shortcut.gestures.map((gesture, index) => (
                      <React.Fragment key={gesture}>
                        {index > 0 && ', '}
                        <span className="tl-shortcuts__key">{formatGesture(gesture)}</span>
                      </React.Fragment>
                    ))}
                  </span>
                </th>
                <td className="tl-shortcuts__command">{shortcut.label}</td>
              </tr>
            ))}
          </tbody>
        );
      })}
    </table>
  );
};

/** The dialog listing the given keys. */
const ShortcutsDialog: React.FC<{ groups: readonly ShortcutGroup[] }> = ({ groups }) => {
  const i18n = useI18N(I18N_KEYS);
  const Button = usePart('Button');
  const surfaceRef = useRef<HTMLDivElement>(null);
  // The focus starts on the close button of the footer, not on the surface.
  const closeRef = useRef<HTMLButtonElement>(null);
  useFocusTrap(true, surfaceRef, () => closeRef.current);
  return (
    // Modal: the keys of the page stay dormant while the overview is open; Escape closes it.
    <KeyboardScopeProvider modal label={i18n[KEY_TITLE]}>
      <EscapeToClose onClose={closeShortcuts} />
      <div
        className="tl-dialog"
        data-tl-state="entering"
        onClick={(e) => { if (e.target === e.currentTarget) closeShortcuts(); }}
      >
        <div
          ref={surfaceRef}
          className="tl-dialog__surface"
          role="dialog"
          aria-modal="true"
          aria-labelledby={TITLE_ID}
          tabIndex={-1}
        >
          <div className="tl-titlebar">
            <h2 className="tl-titlebar__title tl-type-heading-sm" id={TITLE_ID}>{i18n[KEY_TITLE]}</h2>
            <Button
              label={i18n[KEY_CLOSE]}
              image={ICON_CLOSE}
              display="icon-only"
              appearance="ghost"
              small
              onClick={closeShortcuts}
            />
          </div>
          <div className="tl-dialog__body">
            <div className="tl-inset">
              {groups.length === 0
                ? <p className="tl-type-body">{i18n[KEY_NONE]}</p>
                : <ShortcutsTable groups={groups} i18n={i18n} />}
            </div>
          </div>
          <div className="tl-button-bar">
            <Button ref={closeRef} label={i18n[KEY_CLOSE]} display="label-only" appearance="primary" onClick={closeShortcuts} />
          </div>
        </div>
      </div>
    </KeyboardScopeProvider>
  );
};

/** Draws {@link ShortcutsDialog} while the overview is open, nothing otherwise. */
const ShortcutsOverview: React.FC = () => {
  const groups = useSyncExternalStore(subscribeShortcuts, shownShortcuts);
  // Loads the texts before the overview opens, also the name of `?` in it.
  useI18N(I18N_KEYS);
  return groups === null ? null : <ShortcutsDialog groups={groups} />;
};

/**
 * Installs the overview of the keyboard shortcuts (idempotent): its root at the end of the page's
 * body, and `?` opening it in the {@link globalScope global scope}.
 */
export function initShortcutsOverview(): void {
  if (_host) return;
  _host = document.createElement('div');
  _host.id = HOST_ID;
  document.body.appendChild(_host);
  createRoot(_host).render(wrapRoot(<ShortcutsOverview />));

  addBinding(globalScope(), SHORTCUTS_GESTURE, () => {
    showShortcuts();
    return true;
  }, () => cachedTranslations(I18N_KEYS)[KEY_TITLE]);
}
