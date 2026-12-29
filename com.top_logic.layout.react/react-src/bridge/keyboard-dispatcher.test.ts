import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import {
  activeShortcuts, addBinding, createScope, globalScope, type GestureHandler, initKeyboardDispatcher, isCompositionKey,
  type KeyboardScope, normalizeGesture, pageScope, registerScope,
} from './keyboard-dispatcher';
import { APPLE_PLATFORM_NAME, WINDOWS_PLATFORM_NAME, setPlatform } from './platform-testing';

/** Presses the given key on the focused element, as the browser does, bubbling to the document. */
function press(key: string): KeyboardEvent {
  const event = new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true });
  (document.activeElement ?? document.body).dispatchEvent(event);
  return event;
}

describe('keyboard dispatcher', () => {
  let handler: ReturnType<typeof vi.fn<GestureHandler>>;
  let removers: Array<() => void>;

  beforeEach(() => {
    initKeyboardDispatcher();
    document.body.innerHTML = '';
    handler = vi.fn<GestureHandler>(() => true);
    removers = [addBinding(pageScope(), 'Delete', handler), addBinding(pageScope(), 'Backspace', handler)];
  });

  afterEach(() => {
    removers.forEach(r => r());
    document.body.innerHTML = '';
  });

  it.each(['Delete', 'Backspace'])('leaves %s in a text field to the field', key => {
    const field = document.createElement('input');
    field.type = 'text';
    document.body.appendChild(field);
    field.focus();

    const event = press(key);

    expect(handler).not.toHaveBeenCalled();
    expect(event.defaultPrevented).toBe(false);
  });

  it('leaves Delete in a multi-line text to the text', () => {
    const area = document.createElement('textarea');
    document.body.appendChild(area);
    area.focus();

    press('Delete');

    expect(handler).not.toHaveBeenCalled();
  });

  it('runs the binding of Delete outside a text field', () => {
    const button = document.createElement('button');
    document.body.appendChild(button);
    button.focus();

    const event = press('Delete');

    expect(handler).toHaveBeenCalledTimes(1);
    expect(event.defaultPrevented).toBe(true);
  });

  it('runs the binding of Delete in a checkbox', () => {
    const checkbox = document.createElement('input');
    checkbox.type = 'checkbox';
    document.body.appendChild(checkbox);
    checkbox.focus();

    press('Delete');

    expect(handler).toHaveBeenCalledTimes(1);
  });
});

/** The key code of the Enter key. */
const KEY_CODE_ENTER = 13;

/** The key code a browser reports for a key that an input method processes. */
const KEY_CODE_INPUT_METHOD = 229;

describe('Enter after a composition of an input method', () => {
  let field: HTMLInputElement;
  let submit: ReturnType<typeof vi.fn<GestureHandler>>;
  let removeBinding: () => void;

  /** What the field's own key handler decided for each keydown: whether it was a composition key. */
  let decisions: boolean[];

  beforeEach(() => {
    initKeyboardDispatcher();
    document.body.innerHTML = '';
    field = document.createElement('input');
    field.type = 'text';
    document.body.appendChild(field);
    field.focus();
    decisions = [];
    // A control's own handler on the field, as a React handler would run it (before the dispatcher).
    field.addEventListener('keydown', event => decisions.push(isCompositionKey(event)));
    submit = vi.fn<GestureHandler>(() => true);
    removeBinding = addBinding(pageScope(), 'ENTER', submit);
  });

  afterEach(() => {
    removeBinding();
    // Releases a key, so that no ended composition leaks into the next test.
    keyup(document.body);
    document.body.innerHTML = '';
  });

  /** Ends a composition in the given element with the given text. */
  function compositionEnd(target: Element, data: string): void {
    target.dispatchEvent(new CompositionEvent('compositionend', { data, bubbles: true }));
  }

  /** Presses Enter in the given element. */
  function enter(target: Element, keyCode: number, isComposing = false): KeyboardEvent {
    const event = new KeyboardEvent('keydown',
      { key: 'Enter', keyCode, isComposing, bubbles: true, cancelable: true });
    target.dispatchEvent(event);
    return event;
  }

  /** Releases Enter in the given element. */
  function keyup(target: Element): void {
    target.dispatchEvent(new KeyboardEvent('keyup', { key: 'Enter', keyCode: KEY_CODE_ENTER, bubbles: true }));
  }

  it('submits with a plain Enter without a composition', () => {
    enter(field, KEY_CODE_ENTER);

    expect(decisions).toEqual([false]);
    expect(submit).toHaveBeenCalledTimes(1);
  });

  it('leaves a key with the key code of an input method without a composition to the input method', () => {
    enter(field, KEY_CODE_INPUT_METHOD);

    expect(decisions).toEqual([true]);
    expect(submit).not.toHaveBeenCalled();
  });

  describe('Chromium and Firefox: the Enter is reported while composing, before compositionend', () => {
    it.each([['Japanese', '日本'], ['Chinese', '中文']])('%s: the Enter confirms, the next Enter submits', (_, text) => {
      enter(field, KEY_CODE_INPUT_METHOD, true);
      compositionEnd(field, text);
      keyup(field);

      expect(decisions).toEqual([true]);
      expect(submit).not.toHaveBeenCalled();

      enter(field, KEY_CODE_ENTER);
      keyup(field);

      expect(decisions).toEqual([true, false]);
      expect(submit).toHaveBeenCalledTimes(1);
    });

    it('Korean: the Enter ends the syllable and the Enter after it submits', () => {
      enter(field, KEY_CODE_INPUT_METHOD, true);
      compositionEnd(field, '한');
      enter(field, KEY_CODE_ENTER);
      keyup(field);

      expect(decisions).toEqual([true, false]);
      expect(submit).toHaveBeenCalledTimes(1);
    });
  });

  describe('Safari: compositionend before the Enter, which has the key code of an input method', () => {
    it.each([['Japanese', '日本'], ['Chinese', '中文'], ['Katakana', 'カタカナ'], ['Bopomofo', 'ㄓㄨ']])(
      '%s: the Enter confirms, the next Enter submits', (_, text) => {
        compositionEnd(field, text);
        enter(field, KEY_CODE_INPUT_METHOD);
        keyup(field);

        expect(decisions).toEqual([true]);
        expect(submit).not.toHaveBeenCalled();

        enter(field, KEY_CODE_ENTER);
        keyup(field);

        expect(decisions).toEqual([true, false]);
        expect(submit).toHaveBeenCalledTimes(1);
      });

    it('Korean: the first Enter submits', () => {
      compositionEnd(field, '한');
      enter(field, KEY_CODE_INPUT_METHOD);
      keyup(field);

      expect(decisions).toEqual([false]);
      expect(submit).toHaveBeenCalledTimes(1);
    });
  });

  describe('Android: compositionend before the Enter, which has the key code of Enter', () => {
    it.each([['Japanese', 'にほん'], ['Chinese', '中文']])('%s: the Enter confirms, the next Enter submits', (_, text) => {
      compositionEnd(field, text);
      enter(field, KEY_CODE_ENTER);
      keyup(field);

      expect(decisions).toEqual([true]);
      expect(submit).not.toHaveBeenCalled();

      enter(field, KEY_CODE_ENTER);
      keyup(field);

      expect(decisions).toEqual([true, false]);
      expect(submit).toHaveBeenCalledTimes(1);
    });

    it('Latin word suggestion: the first Enter submits', () => {
      compositionEnd(field, 'hello');
      enter(field, KEY_CODE_ENTER);

      expect(decisions).toEqual([false]);
      expect(submit).toHaveBeenCalledTimes(1);
    });

    it('Korean: the first Enter submits', () => {
      compositionEnd(field, '한');
      enter(field, KEY_CODE_ENTER);

      expect(decisions).toEqual([false]);
      expect(submit).toHaveBeenCalledTimes(1);
    });

    it('the second Enter without a keyup in between submits: the first keydown takes the composition', () => {
      compositionEnd(field, 'にほん');
      enter(field, KEY_CODE_ENTER);
      enter(field, KEY_CODE_ENTER);

      expect(decisions).toEqual([true, false]);
      expect(submit).toHaveBeenCalledTimes(1);
    });
  });

  describe('a key in another element than the composition', () => {
    let other: HTMLInputElement;

    beforeEach(() => {
      other = document.createElement('input');
      other.type = 'text';
      document.body.appendChild(other);
      other.addEventListener('keydown', event => decisions.push(isCompositionKey(event)));
    });

    it('submits with Enter after a Japanese composition in another element', () => {
      compositionEnd(field, '日本');
      other.focus();
      enter(other, KEY_CODE_ENTER);

      expect(decisions).toEqual([false]);
      expect(submit).toHaveBeenCalledTimes(1);
    });

    it('leaves a key with the key code of an input method to the input method after a Korean composition in another element', () => {
      compositionEnd(field, '한');
      other.focus();
      enter(other, KEY_CODE_INPUT_METHOD);

      expect(decisions).toEqual([true]);
      expect(submit).not.toHaveBeenCalled();
    });

    it('consumes the composition: the field sees none afterwards', () => {
      compositionEnd(field, '日本');
      other.focus();
      enter(other, KEY_CODE_ENTER);
      field.focus();
      enter(field, KEY_CODE_ENTER);

      expect(decisions).toEqual([false, false]);
      expect(submit).toHaveBeenCalledTimes(2);
    });
  });

  it('a keyup after compositionend forgets the composition', () => {
    compositionEnd(field, '日本');
    keyup(field);
    enter(field, KEY_CODE_ENTER);

    expect(decisions).toEqual([false]);
    expect(submit).toHaveBeenCalledTimes(1);
  });
});

/** Presses a key with modifiers on the focused element, bubbling to the document. */
function pressWith(key: string, modifiers: KeyboardEventInit): KeyboardEvent {
  const event = new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true, ...modifiers });
  (document.activeElement ?? document.body).dispatchEvent(event);
  return event;
}

describe.each([
  ['an Apple platform', APPLE_PLATFORM_NAME, { metaKey: true }, { ctrlKey: true }],
  ['another platform', WINDOWS_PLATFORM_NAME, { ctrlKey: true }, { metaKey: true }],
])('Ctrl on %s', (_, platform, commandKey, otherKey) => {
  let save: ReturnType<typeof vi.fn<GestureHandler>>;
  let selectAll: ReturnType<typeof vi.fn<GestureHandler>>;
  let removers: Array<() => void>;

  beforeEach(() => {
    setPlatform(platform);
    initKeyboardDispatcher();
    document.body.innerHTML = '';
    save = vi.fn<GestureHandler>(() => true);
    selectAll = vi.fn<GestureHandler>(() => true);
    removers = [addBinding(pageScope(), 'Ctrl+S', save), addBinding(pageScope(), 'Ctrl+A', selectAll)];
  });

  afterEach(() => {
    removers.forEach(r => r());
    document.body.innerHTML = '';
    setPlatform(null);
  });

  it('runs the binding Ctrl+S with the command key of the platform', () => {
    const event = pressWith('s', commandKey);

    expect(save).toHaveBeenCalledTimes(1);
    expect(event.defaultPrevented).toBe(true);
  });

  it('does not run the binding Ctrl+S with the other key', () => {
    const event = pressWith('s', otherKey);

    expect(save).not.toHaveBeenCalled();
    expect(event.defaultPrevented).toBe(false);
  });

  it('leaves Ctrl+A in a text field to the field', () => {
    const field = document.createElement('input');
    field.type = 'text';
    document.body.appendChild(field);
    field.focus();

    const event = pressWith('a', commandKey);

    expect(selectAll).not.toHaveBeenCalled();
    expect(event.defaultPrevented).toBe(false);
  });

  it('runs the binding Ctrl+A outside a text field', () => {
    pressWith('a', commandKey);

    expect(selectAll).toHaveBeenCalledTimes(1);
  });
});

describe('Meta on an Apple platform', () => {
  let handler: ReturnType<typeof vi.fn<GestureHandler>>;
  let remove: () => void;

  beforeEach(() => {
    setPlatform(APPLE_PLATFORM_NAME);
    initKeyboardDispatcher();
    document.body.innerHTML = '';
    handler = vi.fn<GestureHandler>(() => true);
    remove = addBinding(pageScope(), 'Meta+S', handler);
  });

  afterEach(() => {
    remove();
    setPlatform(null);
  });

  it('is the command key, as Ctrl is', () => {
    pressWith('s', { metaKey: true });

    expect(handler).toHaveBeenCalledTimes(1);
  });

  it('is not the control key', () => {
    pressWith('s', { ctrlKey: true });

    expect(handler).not.toHaveBeenCalled();
  });
});

describe.each([
  ['an Apple platform', APPLE_PLATFORM_NAME, true],
  ['another platform', WINDOWS_PLATFORM_NAME, false],
])('Alt with a letter on %s', (_, platform, apple) => {
  let handler: ReturnType<typeof vi.fn<GestureHandler>>;
  let remove: () => void;

  beforeEach(() => {
    setPlatform(platform);
    initKeyboardDispatcher();
    document.body.innerHTML = '';
    handler = vi.fn<GestureHandler>(() => true);
    remove = addBinding(pageScope(), 'Alt+S', handler);
  });

  afterEach(() => {
    remove();
    setPlatform(null);
  });

  it('takes the key of the letter from the key code where Option changes the character', () => {
    pressWith('\u00DF', { altKey: true, code: 'KeyS' });

    expect(handler).toHaveBeenCalledTimes(apple ? 1 : 0);
  });

  it('runs the binding when the character is the letter', () => {
    pressWith('s', { altKey: true, code: 'KeyS' });

    expect(handler).toHaveBeenCalledTimes(1);
  });
});

describe('Shift with a character that is neither a letter nor a digit', () => {
  let question: ReturnType<typeof vi.fn<GestureHandler>>;
  let shiftA: ReturnType<typeof vi.fn<GestureHandler>>;
  let removers: Array<() => void>;

  beforeEach(() => {
    initKeyboardDispatcher();
    document.body.innerHTML = '';
    question = vi.fn<GestureHandler>(() => true);
    shiftA = vi.fn<GestureHandler>(() => true);
    removers = [addBinding(pageScope(), '?', question), addBinding(pageScope(), 'Shift+A', shiftA)];
  });

  afterEach(() => removers.forEach(r => r()));

  it('is not part of the gesture: ? typed with Shift runs the binding ?', () => {
    pressWith('?', { shiftKey: true });
    pressWith('?', {});

    expect(question).toHaveBeenCalledTimes(2);
  });

  it('names the same gesture in a binding spec', () => {
    expect(normalizeGesture('Shift+?')).toBe(normalizeGesture('?'));
    expect(normalizeGesture('Ctrl+Shift+/')).toBe('Ctrl+/');
  });

  it('stays part of the gesture of a letter or a digit', () => {
    expect(normalizeGesture('Shift+A')).not.toBe(normalizeGesture('A'));
    expect(normalizeGesture('Shift+1')).toBe('Shift+1');

    pressWith('a', {});
    expect(shiftA).not.toHaveBeenCalled();
    pressWith('A', { shiftKey: true });
    expect(shiftA).toHaveBeenCalledTimes(1);
  });
});

describe('a key pressed in a text field', () => {
  let question: ReturnType<typeof vi.fn<GestureHandler>>;
  let f2: ReturnType<typeof vi.fn<GestureHandler>>;
  let save: ReturnType<typeof vi.fn<GestureHandler>>;
  let removers: Array<() => void>;

  beforeEach(() => {
    initKeyboardDispatcher();
    document.body.innerHTML = '';
    question = vi.fn<GestureHandler>(() => true);
    f2 = vi.fn<GestureHandler>(() => true);
    save = vi.fn<GestureHandler>(() => true);
    removers = [
      addBinding(pageScope(), '?', question),
      addBinding(pageScope(), 'F2', f2),
      addBinding(pageScope(), 'Ctrl+S', save),
    ];
  });

  afterEach(() => {
    removers.forEach(r => r());
    document.body.innerHTML = '';
  });

  /** Focuses a new element of the given kind. */
  function focusField(kind: string): HTMLElement {
    let field: HTMLElement;
    if (kind === 'contenteditable') {
      field = document.createElement('div');
      field.setAttribute('contenteditable', 'true');
      field.tabIndex = 0;
      // jsdom does not compute isContentEditable.
      Object.defineProperty(field, 'isContentEditable', { value: true });
    } else if (kind === 'select') {
      field = document.createElement('select');
    } else {
      field = document.createElement(kind);
    }
    document.body.appendChild(field);
    field.focus();
    return field;
  }

  it.each(['input', 'textarea', 'contenteditable', 'select'])('leaves ? typed in %s to the field', kind => {
    focusField(kind);

    const event = pressWith('?', { shiftKey: true });

    expect(question).not.toHaveBeenCalled();
    expect(event.defaultPrevented).toBe(false);
  });

  it.each(['input', 'textarea', 'contenteditable', 'select'])('runs F2 and Ctrl+S from %s', kind => {
    focusField(kind);

    pressWith('F2', {});
    pressWith('s', { ctrlKey: true });

    expect(f2).toHaveBeenCalledTimes(1);
    expect(save).toHaveBeenCalledTimes(1);
  });

  it('runs ? outside a text field', () => {
    const button = document.createElement('button');
    document.body.appendChild(button);
    button.focus();

    pressWith('?', { shiftKey: true });

    expect(question).toHaveBeenCalledTimes(1);
  });
});

describe('the global scope and the overview of the keys in force', () => {
  let cleanups: Array<() => void>;

  beforeEach(() => {
    initKeyboardDispatcher();
    document.body.innerHTML = '';
    cleanups = [];
  });

  afterEach(() => {
    cleanups.forEach(c => c());
  });

  /** Registers a scope for the test. */
  function scope(modal = false, active = true): KeyboardScope {
    const result = createScope(() => active, modal);
    cleanups.push(registerScope(result));
    return result;
  }

  /** Binds a gesture for the test. */
  function bind(target: KeyboardScope, gesture: string, handler: GestureHandler,
      describe?: () => string | null): void {
    cleanups.push(addBinding(target, gesture, handler, describe));
  }

  /** The overview as gesture-label pairs per group, the global group named "global". */
  function overview(): Array<[string, string[]]> {
    return activeShortcuts().map(group => [
      group.scope === globalScope() ? 'global' : group.scope === pageScope() ? 'page' : 'scope' + group.scope.id,
      group.shortcuts.map(s => `${s.gestures.join(',')}=${s.label}`),
    ]);
  }

  it('reaches the global binding of ? from behind a modal scope', () => {
    const global = vi.fn<GestureHandler>(() => true);
    bind(globalScope(), '?', global, () => 'Overview');
    const dialog = scope(true);
    bind(dialog, 'Escape', () => true, () => 'Close');

    const event = pressWith('?', { shiftKey: true });

    expect(global).toHaveBeenCalledTimes(1);
    expect(event.defaultPrevented).toBe(true);
  });

  it('lets a binding of ? in a dialog or on the page win over the global one', () => {
    const global = vi.fn<GestureHandler>(() => true);
    const page = vi.fn<GestureHandler>(() => true);
    const inDialog = vi.fn<GestureHandler>(() => true);
    bind(globalScope(), '?', global);
    bind(pageScope(), '?', page);

    pressWith('?', {});
    expect(page).toHaveBeenCalledTimes(1);

    const dialog = scope(true);
    bind(dialog, '?', inDialog);
    pressWith('?', {});
    expect(inDialog).toHaveBeenCalledTimes(1);
    expect(global).not.toHaveBeenCalled();
  });

  it('lists the described keys from the innermost scope outward, the global group last', () => {
    bind(globalScope(), '?', () => true, () => 'Overview');
    bind(pageScope(), 'F2', () => true, () => 'Edit');
    bind(pageScope(), 'F8', () => true, () => 'Archive');
    const table = scope();
    bind(table, 'ArrowDown', () => true, () => 'Next row');
    // Covers the key of the page: the page's F2 is not listed.
    bind(table, 'F2', () => true, () => 'Rename row');
    // Without a description, a binding is not listed.
    bind(table, 'Home', () => true);

    expect(overview()).toEqual([
      ['scope' + table.id, ['ArrowDown=Next row', 'F2=Rename row']],
      ['page', ['F8=Archive']],
      ['global', ['?=Overview']],
    ]);
  });

  it('leaves out a binding not in force, whose key then belongs to the scope outward', () => {
    bind(pageScope(), 'F2', () => true, () => 'Edit');
    const table = scope();
    bind(table, 'F2', () => false, () => null);

    expect(overview()).toEqual([['page', ['F2=Edit']]]);
  });

  it('lists the keys of a scope with the same description as one command, in the order they were bound', () => {
    bind(pageScope(), 'Shift+ArrowUp', () => true, () => 'Extend');
    bind(pageScope(), 'F2', () => true, () => 'Edit');
    bind(pageScope(), 'Shift+ArrowDown', () => true, () => 'Extend');
    const table = scope();
    // The same description in another scope is a command of its own.
    bind(table, 'Shift+Home', () => true, () => 'Extend');

    expect(overview()).toEqual([
      ['scope' + table.id, ['Shift+Home=Extend']],
      ['page', ['Shift+ArrowUp,Shift+ArrowDown=Extend', 'F2=Edit']],
    ]);
  });

  it('lists the binding of a key that would run: the one bound last, else the one bound before', () => {
    bind(pageScope(), 'F2', () => true, () => 'Edit');
    let renameEnabled = true;
    bind(pageScope(), 'F2', () => renameEnabled, () => (renameEnabled ? 'Rename' : null));

    expect(overview()).toEqual([['page', ['F2=Rename']]]);

    renameEnabled = false;
    expect(overview()).toEqual([['page', ['F2=Edit']]]);
  });

  it('lists the key in the scope outward when no binding of the scope would run', () => {
    bind(pageScope(), 'F2', () => true, () => 'Edit');
    const table = scope();
    bind(table, 'F2', () => false, () => null);
    bind(table, 'F2', () => false, () => null);

    expect(overview()).toEqual([['page', ['F2=Edit']]]);
  });

  it('ends at a modal scope, followed by the global group, and skips inactive scopes', () => {
    bind(globalScope(), '?', () => true, () => 'Overview');
    bind(pageScope(), 'F2', () => true, () => 'Edit');
    const dialog = scope(true);
    bind(dialog, 'Enter', () => true, () => 'Done');
    bind(dialog, 'Escape', () => true, () => 'Close');
    const unfocusedTable = scope(false, false);
    bind(unfocusedTable, 'ArrowDown', () => true, () => 'Next row');

    expect(overview()).toEqual([
      ['scope' + dialog.id, ['Enter=Done', 'Escape=Close']],
      ['global', ['?=Overview']],
    ]);
  });
});

describe('two bindings of one key in one scope', () => {
  let cleanups: Array<() => void>;

  beforeEach(() => {
    initKeyboardDispatcher();
    document.body.innerHTML = '';
    cleanups = [];
  });

  afterEach(() => cleanups.forEach(c => c()));

  /** Binds a gesture for the test. */
  function bind(target: KeyboardScope, gesture: string, handler: GestureHandler): void {
    cleanups.push(addBinding(target, gesture, handler));
  }

  /** A registered scope for the test. */
  function scope(modal = false): KeyboardScope {
    const result = createScope(() => true, modal);
    cleanups.push(registerScope(result));
    return result;
  }

  it('runs the one bound last', () => {
    const inner = scope();
    const first = vi.fn<GestureHandler>(() => true);
    const last = vi.fn<GestureHandler>(() => true);
    bind(inner, 'F2', first);
    bind(inner, 'F2', last);

    press('F2');

    expect(last).toHaveBeenCalledTimes(1);
    expect(first).not.toHaveBeenCalled();
  });

  it('runs the one bound first when the last declines', () => {
    const inner = scope();
    const first = vi.fn<GestureHandler>(() => true);
    const outer = vi.fn<GestureHandler>(() => true);
    bind(pageScope(), 'F2', outer);
    bind(inner, 'F2', first);
    bind(inner, 'F2', () => false);

    const event = press('F2');

    expect(first).toHaveBeenCalledTimes(1);
    expect(outer).not.toHaveBeenCalled();
    expect(event.defaultPrevented).toBe(true);
  });

  it('runs the binding of the scope outward when both decline', () => {
    const inner = scope();
    const outer = vi.fn<GestureHandler>(() => true);
    bind(pageScope(), 'F2', outer);
    bind(inner, 'F2', () => false);
    bind(inner, 'F2', () => false);

    press('F2');

    expect(outer).toHaveBeenCalledTimes(1);
  });

  it('runs the global binding when both decline in a modal scope, never the page behind it', () => {
    const dialog = scope(true);
    const page = vi.fn<GestureHandler>(() => true);
    const global = vi.fn<GestureHandler>(() => true);
    bind(pageScope(), '?', page);
    bind(globalScope(), '?', global);
    bind(dialog, '?', () => false);
    bind(dialog, '?', () => false);

    press('?');

    expect(page).not.toHaveBeenCalled();
    expect(global).toHaveBeenCalledTimes(1);
  });
});
