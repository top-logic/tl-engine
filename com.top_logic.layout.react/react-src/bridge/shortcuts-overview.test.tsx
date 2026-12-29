import { act } from 'react';
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

/** The texts the server answers for the keys of the overview. */
const TRANSLATIONS: Record<string, string> = {
  'js.shortcuts.title': 'Keyboard shortcuts',
  'js.shortcuts.page': 'Page',
  'js.shortcuts.everywhere': 'Everywhere',
  'js.shortcuts.close': 'Close',
  'js.shortcuts.none': 'There are no keyboard shortcuts on this page.',
  'js.dialog.close': 'Close',
};

/** Presses the given key on the focused element, as the browser does. */
function press(key: string, init: KeyboardEventInit = {}): KeyboardEvent {
  const event = new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true, ...init });
  act(() => {
    (document.activeElement ?? document.body).dispatchEvent(event);
  });
  return event;
}

/** Lets pending promise reactions and React updates run. */
async function settle(): Promise<void> {
  await act(async () => {
    for (let i = 0; i < 10; i++) {
      await Promise.resolve();
    }
  });
}

/**
 * The modules under test. They are loaded once: the dispatcher listens at the document for good, so a
 * second instance of it would answer the keys as well.
 */
let modules: Awaited<ReturnType<typeof loadModules>>;

/** Loads the modules and installs the overview. */
async function loadModules() {
  const dispatcher = await import('./keyboard-dispatcher');
  const shortcuts = await import('./shortcuts');
  const overview = await import('./shortcuts-overview');
  const format = await import('./gesture-format');
  const parts = await import('./parts');
  parts.registerPart('Button', (await import('../controls/button/ButtonPart')).default);
  dispatcher.initKeyboardDispatcher();
  await act(async () => overview.initShortcutsOverview());
  await settle();
  return { ...dispatcher, ...shortcuts, ...overview, formatGesture: format.formatGesture };
}

/** The modules under test. */
async function load() {
  return modules;
}

/** The dialog of the overview, if open. */
function dialog(): HTMLElement | null {
  return document.querySelector('#tl-shortcuts-host [role="dialog"]');
}

/** The rows of the dialog as keys-command pairs, per group heading. */
function rows(): Array<[string, string[]]> {
  return Array.from(dialog()!.querySelectorAll('tbody')).map(group => [
    document.getElementById(group.getAttribute('aria-labelledby')!)!.textContent ?? '',
    Array.from(group.querySelectorAll('.tl-shortcuts__row')).map(row =>
      `${row.querySelector('th')!.textContent}=${row.querySelector('td')!.textContent}`),
  ]);
}

beforeAll(async () => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  vi.stubGlobal('fetch', vi.fn(() => Promise.resolve(new Response(JSON.stringify(TRANSLATIONS), { status: 200 }))));
  modules = await loadModules();
});

beforeEach(() => {
  (document.activeElement as HTMLElement | null)?.blur();
});

afterEach(() => {
  act(() => modules.closeShortcuts());
});

afterAll(() => {
  vi.unstubAllGlobals();
});

describe('the overview of the keyboard shortcuts', () => {
  it('opens with ? and lists the keys of the page, then the keys holding everywhere', async () => {
    const { addBinding, pageScope, closeShortcuts, formatGesture } = await load();
    const remove = addBinding(pageScope(), 'F2', () => true, () => 'Edit');

    press('?', { shiftKey: true });
    await settle();

    expect(dialog()).not.toBeNull();
    expect(rows()).toEqual([
      ['Page', [`${formatGesture('F2')}=Edit`]],
      ['Everywhere', ['?=Keyboard shortcuts']],
    ]);
    act(() => closeShortcuts());
    remove();
  });

  it('opens from behind a modal scope and lists only its keys and the keys holding everywhere', async () => {
    const { addBinding, pageScope, createScope, registerScope, closeShortcuts, formatGesture } = await load();
    const removePage = addBinding(pageScope(), 'F2', () => true, () => 'Edit');
    const window = createScope(() => true, true, () => 'Settings');
    const unregister = registerScope(window);
    const removeEnter = addBinding(window, 'Enter', () => true, () => 'Done');

    press('?');
    await settle();

    expect(rows()).toEqual([
      ['Settings', [`${formatGesture('Enter')}=Done`]],
      ['Everywhere', ['?=Keyboard shortcuts']],
    ]);
    act(() => closeShortcuts());
    removeEnter();
    unregister();
    removePage();
  });

  it('stays the one overview when ? is pressed again, and closes with Escape', async () => {
    await load();

    press('?');
    await settle();
    expect(document.querySelectorAll('#tl-shortcuts-host [role="dialog"]')).toHaveLength(1);

    press('?');
    await settle();
    expect(document.querySelectorAll('#tl-shortcuts-host [role="dialog"]')).toHaveLength(1);

    press('Escape');
    await settle();
    expect(dialog()).toBeNull();
  });

  it('is a modal surface naming Escape, which closes it, by the text of closing a dialog', async () => {
    const { activeShortcuts, globalScope } = await load();
    press('?');
    await settle();

    const groups = activeShortcuts();
    expect(groups.map(group => group.scope === globalScope() ? 'global' : group.scope.label?.())).toEqual([
      'Keyboard shortcuts', 'global',
    ]);
    expect(groups[0].shortcuts).toEqual([{ gestures: ['Escape'], label: 'Close' }]);
  });

  it('lists all groups in one table, the keys of one command in one row', async () => {
    const { addBinding, pageScope, formatGesture } = await load();
    const removers = [
      addBinding(pageScope(), 'Shift+ArrowUp', () => true, () => 'Extend'),
      addBinding(pageScope(), 'Shift+ArrowDown', () => true, () => 'Extend'),
    ];

    press('?');
    await settle();

    expect(dialog()!.querySelectorAll('table')).toHaveLength(1);
    expect(rows()[0]).toEqual(
      ['Page', [`${formatGesture('Shift+ArrowUp')}, ${formatGesture('Shift+ArrowDown')}=Extend`]]);
    removers.forEach(remove => remove());
  });

  it('starts the focus on the close button of the footer, not on the surface', async () => {
    await load();

    press('?');
    await settle();

    expect(document.activeElement?.closest('.tl-button-bar')).not.toBeNull();
    expect(document.activeElement?.textContent).toBe('Close');
  });

  it('closes with its close button', async () => {
    await load();
    press('?');
    await settle();

    act(() => {
      (dialog()!.querySelector('.tl-titlebar button') as HTMLButtonElement).click();
    });
    await settle();

    expect(dialog()).toBeNull();
  });

  it('says so when no key is listed', async () => {
    const { showShortcuts, globalScope } = await load();
    // Without the binding of ?, nothing is in force.
    const bindings = new Map(globalScope().bindings);
    globalScope().bindings.clear();
    try {
      act(() => showShortcuts());
      await settle();

      expect(dialog()!.textContent).toContain('There are no keyboard shortcuts on this page.');
    } finally {
      bindings.forEach((value, key) => globalScope().bindings.set(key, value));
    }
  });
});
