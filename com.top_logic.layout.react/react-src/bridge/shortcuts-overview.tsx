/**
 * The overview of the keyboard shortcuts: a modal dialog listing the keys in force on the page when
 * it opened, with what they do, grouped by the area they hold in - first the innermost (an open
 * dialog, a table with the focus), then the page, then the keys that hold everywhere.
 *
 * <p>`?` opens it (a binding of the {@link globalScope global scope}, so also from a dialog; in a
 * text field `?` is typed), as do the entry "Keyboard shortcuts" of the user menu and
 * {@link showShortcuts}. Escape, the close button and a press beside the dialog close it.</p>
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

/** I18N key of the heading of the column of the keys. */
const KEY_COLUMN_KEY = 'js.shortcuts.key';

/** I18N key of the heading of the column of what the keys do. */
const KEY_COLUMN_COMMAND = 'js.shortcuts.command';

/** Texts of the overview; the server translates them (I18NConstants). */
const I18N_KEYS = {
  [KEY_TITLE]: 'Keyboard shortcuts',
  [KEY_CLOSE]: 'Close',
  [KEY_NONE]: 'There are no keyboard shortcuts on this page.',
  [KEY_PAGE]: 'Page',
  [KEY_EVERYWHERE]: 'Everywhere',
  [KEY_COLUMN_KEY]: 'Key',
  [KEY_COLUMN_COMMAND]: 'Command',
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

/** The dialog listing the given keys. */
const ShortcutsDialog: React.FC<{ groups: readonly ShortcutGroup[] }> = ({ groups }) => {
  const i18n = useI18N(I18N_KEYS);
  const formatGesture = useFormatGesture();
  const Button = usePart('Button');
  const surfaceRef = useRef<HTMLDivElement>(null);
  useFocusTrap(true, surfaceRef);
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
            <div className="tl-inset tl-prose">
              {groups.length === 0 ? <p>{i18n[KEY_NONE]}</p> : groups.map(group => {
                const heading = groupHeading(group, i18n);
                return (
                  <section key={group.scope.id} aria-label={heading}>
                    {heading && <h3>{heading}</h3>}
                    <table>
                      <thead>
                        <tr>
                          <th scope="col">{i18n[KEY_COLUMN_KEY]}</th>
                          <th scope="col">{i18n[KEY_COLUMN_COMMAND]}</th>
                        </tr>
                      </thead>
                      <tbody>
                        {group.shortcuts.map(shortcut => (
                          <tr key={shortcut.gesture}>
                            <td><kbd>{formatGesture(shortcut.gesture)}</kbd></td>
                            <td>{shortcut.label}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </section>
                );
              })}
            </div>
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
