/**
 * Global keyboard-gesture dispatcher.
 *
 * <p>A single {@code keydown} listener walks a stack of registered keyboard scopes
 * from the innermost (deepest in the React tree / most recently opened) outward; the
 * first active scope that binds the pressed gesture handles it. The individual
 * gesture-&gt;handler bindings are contributed by the controls themselves (buttons,
 * the table) via {@code useKeyboardBinding} in the React bridge.</p>
 *
 * <p>The outermost scope is the page scope ({@link pageScope}), created here before
 * any other scope exists and therefore walked last. It gives controls that sit
 * directly on the page — a page toolbar's buttons, the primary button of a login
 * page — a scope to bind their gestures in. Dialogs, windows and tables stack above
 * it with their own {@code KeyboardScopeProvider}: a modal window traps every
 * gesture, so page bindings stay dormant while it is open.</p>
 *
 * <p>Beside the stack, the global scope ({@link globalScope}) holds the keys that hold on every
 * surface, also behind a modal one: it is asked when no scope of the stack ran the key, so a binding
 * of the same key on the page or in a dialog wins. {@link activeShortcuts} lists the keys in force
 * for the overview of the keyboard shortcuts.</p>
 */

import { isApplePlatform } from './platform';

/** A gesture handler. Returning {@code false} declines so the dispatcher keeps looking. */
export type GestureHandler = () => boolean | void;

/**
 * The name of what a binding does, as the overview of the keyboard shortcuts lists it (see
 * {@link activeShortcuts}). It answers nothing (`null`, `undefined`, empty) while the binding is not
 * in force, e.g. for a hidden or disabled button, which declines its key.
 */
export type BindingDescription = () => string | null | undefined;

/** A gesture binding of a scope: its handler and the name of what it does. */
export interface KeyBinding {
  /** Runs on the gesture; see {@link GestureHandler}. */
  readonly handler: GestureHandler;
  /** The name of what the binding does; absent for a binding the overview does not list. */
  readonly describe?: BindingDescription;
}

export interface KeyboardScope {
  /** Monotonic id; larger == created later == deeper/more-inner == higher priority. */
  readonly id: number;
  /** Whether this scope currently wants gestures (e.g. a focus check for tables). */
  isActive(): boolean;
  /** Canonical-gesture -&gt; stack of bindings (last registered wins within a scope). */
  readonly bindings: Map<string, KeyBinding[]>;
  /** When true, the scope traps all gestures: unbound keys do not fall through to scopes below. */
  readonly modal: boolean;
  /**
   * The name of the area the scope stands for (the title of a dialog), as the overview of the
   * keyboard shortcuts heads its keys with; absent: none.
   */
  label?(): string | null | undefined;
}

const _scopes: KeyboardScope[] = [];
let _nextScopeId = 1;
let _installed = false;

/**
 * Allocates a new, not-yet-registered scope. Called during render so ids track tree depth.
 *
 * @param modal Whether the scope traps all gestures; a function for a surface that is modal only at times.
 * @param label The name of the area of the scope, see {@link KeyboardScope.label}.
 */
export function createScope(isActive: () => boolean, modal: boolean | (() => boolean) = false,
    label?: () => string | null | undefined): KeyboardScope {
  return {
    id: _nextScopeId++, isActive, bindings: new Map(), label,
    get modal() { return typeof modal === 'function' ? modal() : modal; },
  };
}

/** Pushes a scope onto the dispatcher stack; returns an unregister function. */
export function registerScope(scope: KeyboardScope): () => void {
  _scopes.push(scope);
  return () => {
    const i = _scopes.indexOf(scope);
    if (i >= 0) {
      _scopes.splice(i, 1);
    }
  };
}

/**
 * The page scope: the outermost scope, holding the bindings of controls that are not
 * enclosed by a dialog, window or table scope.
 *
 * <p>Allocated while this module is evaluated — before any component renders and hence
 * before any other scope is created — so its id is the smallest and the dispatcher
 * walks it last. It is non-modal and always active. {@link initKeyboardDispatcher}
 * puts it on the stack.</p>
 */
const _pageScope: KeyboardScope = createScope(() => true);

/** The always-active outermost scope; see {@link _pageScope}. */
export function pageScope(): KeyboardScope {
  return _pageScope;
}

/**
 * The global scope: the bindings that hold on every surface of the page, also behind a modal scope,
 * e.g. `?` opening the overview of the keyboard shortcuts.
 *
 * <p>It is not on the stack of the scopes: the dispatcher asks it after no other scope ran the key,
 * also when a modal scope ended the walk (see {@link dispatchKeydown}). So a binding of the same key
 * on any surface wins over it.</p>
 */
const _globalScope: KeyboardScope = createScope(() => true);

/** The scope of the keys that hold on every surface; see {@link _globalScope}. */
export function globalScope(): KeyboardScope {
  return _globalScope;
}

/**
 * Runs the bindings of the given gesture in the given scope, the one bound last first, until one
 * takes the key; whether one took it. A binding declining the key (a disabled button) passes it on
 * to the binding bound before it.
 */
function runBinding(scope: KeyboardScope, gesture: string): boolean {
  const bindings = scope.bindings.get(gesture);
  if (bindings === undefined) {
    return false;
  }
  // A copy: a handler may add or remove bindings.
  for (const binding of bindings.slice().reverse()) {
    if (binding.handler() !== false) {
      return true;
    }
  }
  return false;
}

/**
 * The name of what the given bindings of one gesture do in the overview: the name of the binding that
 * would run, asked from the one bound last; `undefined` when none is listed.
 */
function describeBindings(bindings: readonly KeyBinding[]): string | undefined {
  for (let i = bindings.length - 1; i >= 0; i--) {
    const label = bindings[i].describe?.();
    if (label) {
      return label;
    }
  }
  return undefined;
}

/**
 * Adds a gesture binding to a scope; returns a remover.
 *
 * @param describe The name of what the binding does, for the overview of the keyboard shortcuts
 *     (see {@link activeShortcuts}); absent: the binding is not listed there.
 */
export function addBinding(scope: KeyboardScope, gesture: string, handler: GestureHandler,
    describe?: BindingDescription): () => void {
  const canonical = normalizeGesture(gesture);
  let list = scope.bindings.get(canonical);
  if (!list) {
    list = [];
    scope.bindings.set(canonical, list);
  }
  const binding: KeyBinding = { handler, describe };
  list.push(binding);
  return () => {
    const arr = scope.bindings.get(canonical);
    if (!arr) {
      return;
    }
    const i = arr.lastIndexOf(binding);
    if (i >= 0) {
      arr.splice(i, 1);
    }
    if (arr.length === 0) {
      scope.bindings.delete(canonical);
    }
  };
}

// -- Gesture normalization ------------------------------------------------------

const KEY_ALIASES: Record<string, string> = {
  enter: 'Enter', return: 'Enter',
  escape: 'Escape', esc: 'Escape',
  space: 'Space', spacebar: 'Space', ' ': 'Space',
  up: 'ArrowUp', down: 'ArrowDown', left: 'ArrowLeft', right: 'ArrowRight',
  arrowup: 'ArrowUp', arrowdown: 'ArrowDown', arrowleft: 'ArrowLeft', arrowright: 'ArrowRight',
  home: 'Home', end: 'End', pageup: 'PageUp', pagedown: 'PageDown',
  delete: 'Delete', del: 'Delete', tab: 'Tab', backspace: 'Backspace',
};

function canonicalKeyName(raw: string): string {
  const alias = KEY_ALIASES[raw.toLowerCase()];
  if (alias) {
    return alias;
  }
  if (raw.length === 1) {
    return raw.toUpperCase();
  }
  return raw; // 'F2', 'Insert', ...
}

function withModifiers(key: string, ctrl: boolean, alt: boolean, shift: boolean, meta: boolean): string {
  return (ctrl ? 'Ctrl+' : '') + (alt ? 'Alt+' : '') + (shift ? 'Shift+' : '') + (meta ? 'Meta+' : '') + key;
}

/**
 * Prefix of the gesture of a key pressed with the control key on an Apple platform.
 *
 * <p>There, `Ctrl` of a binding is the command key (see {@link eventToGesture}), and the control
 * key itself is not bindable: no binding spec normalizes to a gesture with this prefix.</p>
 */
const APPLE_CONTROL_PREFIX = 'AppleControl+';

/** A key gesture split into its modifiers and its key, as written in a binding spec. */
export interface ParsedGesture {
  /** Whether the gesture names `Ctrl`, the command key of the platform. */
  readonly ctrl: boolean;
  /** Whether the gesture names `Alt` (Option on an Apple platform). */
  readonly alt: boolean;
  /** Whether the gesture names `Shift`. */
  readonly shift: boolean;
  /** Whether the gesture names `Meta` (the command key on an Apple platform, else the Windows key). */
  readonly meta: boolean;
  /** The canonical name of the key without modifiers: `S`, `F2`, `Enter`, `ArrowDown`. */
  readonly key: string;
}

/** Letters and digits, whose character does not say whether Shift was held. */
const LETTER_OR_DIGIT = /[\p{L}\p{N}]/u;

/**
 * Whether Shift is not part of a gesture with the given key: a printable character that is neither
 * a letter nor a digit (`?`, `+`, `/`). Its character already tells which level of the key was
 * typed, and the key it lies on differs between keyboard layouts (`?` is Shift+ß on a German
 * keyboard, Shift+/ on an American one). So `?` and `Shift+?` name the same gesture.
 */
function withoutShift(key: string): boolean {
  return [...key].length === 1 && !LETTER_OR_DIGIT.test(key);
}

/** Splits a binding spec ("ENTER", "Ctrl+S", "Shift+ArrowDown") into its modifiers and its key. */
export function parseGesture(spec: string): ParsedGesture {
  const parts = spec.split('+').map(p => p.trim()).filter(Boolean);
  let ctrl = false, alt = false, shift = false, meta = false;
  let key = '';
  for (const p of parts) {
    switch (p.toLowerCase()) {
      case 'ctrl': case 'control': ctrl = true; break;
      case 'alt': case 'option': alt = true; break;
      case 'shift': shift = true; break;
      case 'meta': case 'cmd': case 'command': case 'win': meta = true; break;
      default: key = p;
    }
  }
  const name = canonicalKeyName(key);
  return { ctrl, alt, shift: shift && !withoutShift(name), meta, key: name };
}

/**
 * The canonical gesture string for a keyboard event (e.g. "Ctrl+S", "Shift+ArrowDown").
 *
 * <p>On an Apple platform (see {@link isApplePlatform}), the command key gives `Ctrl`, the
 * command key of that platform, so that a binding `Ctrl+S` is pressed as ⌘S there. A key pressed
 * with the control key gives a gesture no binding matches. With the Option key, a letter or digit
 * key gives its own name (see {@link appleOptionKey}).</p>
 *
 * <p>Shift is not part of the gesture of a printable character that is neither a letter nor a digit
 * (see {@link withoutShift}).</p>
 */
export function eventToGesture(e: KeyboardEvent): string {
  if (isApplePlatform()) {
    const key = canonicalKeyName(e.altKey ? appleOptionKey(e) : e.key);
    const gesture = withModifiers(key, e.metaKey, e.altKey, e.shiftKey && !withoutShift(key), false);
    return e.ctrlKey ? APPLE_CONTROL_PREFIX + gesture : gesture;
  }
  const key = canonicalKeyName(e.key);
  return withModifiers(key, e.ctrlKey, e.altKey, e.shiftKey && !withoutShift(key), e.metaKey);
}

/** The physical key code of a letter key (`KeyS`) or a digit key (`Digit1`) and its character. */
const LETTER_OR_DIGIT_CODE = /^(?:Key([A-Z])|Digit([0-9]))$/;

/**
 * The key of a keydown with the Option key on an Apple platform.
 *
 * <p>There, Option changes the character of a letter or digit key (⌥S types `ß`), so the character
 * does not name the key of a binding `Alt+S`. For a letter or digit key, the key is taken from the
 * physical key code; every other key keeps its character.</p>
 */
function appleOptionKey(e: KeyboardEvent): string {
  const match = LETTER_OR_DIGIT_CODE.exec(e.code ?? '');
  return match ? (match[1] ?? match[2]) : e.key;
}

/**
 * Normalizes a binding spec ("ENTER", "ESCAPE", "Ctrl+S", "Shift+ArrowDown") to canonical form.
 *
 * <p>On an Apple platform, `Ctrl` and `Meta` both name the command key, so that `Ctrl+S` and
 * `Meta+S` are the same gesture there (see {@link eventToGesture}).</p>
 */
export function normalizeGesture(spec: string): string {
  const { ctrl, alt, shift, meta, key } = parseGesture(spec);
  if (isApplePlatform()) {
    return withModifiers(key, ctrl || meta, alt, shift, false);
  }
  return withModifiers(key, ctrl, alt, shift, meta);
}

// -- Input methods ---------------------------------------------------------------

/** The key code a browser reports for a key that an input method processes. */
const KEY_CODE_INPUT_METHOD = 229;

/**
 * Text of a script whose input methods convert what is typed into a choice of characters: Chinese
 * characters, Hiragana, Katakana, Bopomofo. The Enter that ends such a composition confirms the
 * choice.
 */
const CONVERTING_SCRIPT = /[\p{Script=Han}\p{Script=Hiragana}\p{Script=Katakana}\p{Script=Bopomofo}]/u;

/**
 * Text of Hangul, the Korean script. Its composition is the syllable being typed, which is already
 * final text; the Enter that ends it also submits.
 */
const HANGUL_SCRIPT = /\p{Script=Hangul}/u;

/** A composition that has just ended, see {@link rememberCompositionEnd}. */
interface EndedComposition {
  /** The element the composition took place in. */
  readonly target: EventTarget | null;
  /** The text the composition produced. */
  readonly data: string;
}

/** The composition that ended last, until the next key arrives; see {@link takeEndedComposition}. */
let _endedComposition: EndedComposition | null = null;

/** The composition that ended directly before a key was pressed, by the key's keydown event. */
const _compositionBeforeKey = new WeakMap<KeyboardEvent, EndedComposition>();

/** Remembers the composition that ends, for the keydown that follows it. */
function rememberCompositionEnd(event: CompositionEvent): void {
  _endedComposition = { target: event.target, data: event.data ?? '' };
}

/**
 * Hands the composition that ended last over to the keydown that follows it, if it is pressed in
 * the same element, and forgets it: the keydown after that sees no ended composition.
 */
function takeEndedComposition(event: KeyboardEvent): void {
  const ended = _endedComposition;
  _endedComposition = null;
  if (ended != null && ended.target === event.target) {
    _compositionBeforeKey.set(event, ended);
  }
}

/** Forgets the composition that ended last: the key that ended it was released. */
function forgetEndedComposition(): void {
  _endedComposition = null;
}

/**
 * Whether the key belongs to the composition of an input method (for example for Japanese): a key
 * that composes the text, or the Enter that ends the composition. Such a key is the input method's
 * and triggers nothing.
 *
 * <p>A control that handles a key itself in an input - Enter to submit or to pick, Escape, the arrow
 * keys - asks this first and leaves such a key alone. A React handler passes `event.nativeEvent`.</p>
 *
 * <p>A key pressed while the composition runs (`isComposing`) is the input method's. Some browsers
 * end the composition before they report the key that ends it, with `isComposing` false: Safari with
 * the key code of a key that an input method processes (which is why the deprecated `keyCode` is
 * read), Android keyboards with the key code of the key itself. For the first key after a
 * composition in the same element, the script of the composed text decides: the Enter after
 * Chinese or Japanese text ({@link CONVERTING_SCRIPT}) confirms the choice of characters and is the
 * input method's; after a Korean syllable ({@link HANGUL_SCRIPT}) or a word the keyboard suggested
 * for Latin text it is the application's.</p>
 */
export function isCompositionKey(event: KeyboardEvent): boolean {
  if (event.isComposing) {
    return true;
  }
  const ended = _compositionBeforeKey.get(event);
  if (ended != null) {
    if (HANGUL_SCRIPT.test(ended.data)) {
      return false;
    }
    if (event.keyCode === KEY_CODE_INPUT_METHOD) {
      return true;
    }
    return CONVERTING_SCRIPT.test(ended.data);
  }
  return event.keyCode === KEY_CODE_INPUT_METHOD;
}

// -- Focus / text-entry rules ---------------------------------------------------

const TEXT_INPUT_TYPES = new Set([
  'text', 'search', 'url', 'tel', 'email', 'password', 'number',
  'date', 'datetime-local', 'month', 'week', 'time', '',
]);

/** Whether the element is a caret-editing context (single- or multi-line). */
function isTextEntry(el: Element | null): boolean {
  if (!el) {
    return false;
  }
  const node = el as HTMLElement;
  if (node.isContentEditable) {
    return true;
  }
  if (node.tagName === 'TEXTAREA') {
    return true;
  }
  if (node.tagName === 'INPUT') {
    return TEXT_INPUT_TYPES.has((node as HTMLInputElement).type);
  }
  return false;
}

/** Whether the element is a multi-line editor where Enter must insert a newline. */
function isMultilineEntry(el: Element | null): boolean {
  if (!el) {
    return false;
  }
  const node = el as HTMLElement;
  return node.isContentEditable || node.tagName === 'TEXTAREA';
}

/** Whether the element is a native select, which seeks an option by the characters typed. */
function isSelect(el: Element | null): boolean {
  return el?.tagName === 'SELECT';
}

/**
 * Whether the key types a character: a single printable character pressed without Ctrl, Meta and
 * Alt (Shift only selects its level).
 */
function isTypedCharacter(e: KeyboardEvent): boolean {
  return [...e.key].length === 1 && e.key !== ' ' && !e.ctrlKey && !e.metaKey && !e.altKey;
}

const NAV_KEYS = new Set(['ArrowUp', 'ArrowDown', 'ArrowLeft', 'ArrowRight', 'Home', 'End', 'PageUp', 'PageDown']);

/** Keys that delete text in a caret editor; there they never reach a gesture binding. */
const TEXT_DELETE_KEYS = new Set(['Delete', 'Backspace']);

// -- Dispatch -------------------------------------------------------------------

function isButtonLike(el: Element | null): boolean {
  if (!el) {
    return false;
  }
  const node = el as HTMLElement;
  return node.tagName === 'BUTTON' || node.getAttribute('role') === 'button';
}

/**
 * Dispatches a keydown to the bound gestures of the active scopes, the innermost first.
 *
 * It is the listener the dispatcher installs on the document (see {@link initKeyboardDispatcher}). A page whose own
 * key handling sits on the document as well (a classic LayoutServlet page hosting React controls) calls it for the
 * keys of its React elements before its own handler, which then never sees them.
 */
export function dispatchKeydown(e: KeyboardEvent): void {
  // The dispatcher is a FALLBACK: it runs in the bubble phase, so a focused widget's own
  // key handler (e.g. a menu/dropdown's arrow + Enter navigation) gets first dibs and, by
  // calling preventDefault(), tells the dispatcher to stand down.
  if (e.defaultPrevented) {
    return;
  }
  // A key of a composition is the input method's: Enter ends the composition, Escape cancels it,
  // the arrow keys choose in its list. None of them is a gesture (a default button, closing a dialog).
  if (isCompositionKey(e)) {
    return;
  }
  const active = document.activeElement;

  // Enter inside a multi-line editor inserts a newline; never treat it as a submit gesture.
  // Ctrl/Meta+Enter inserts nothing there and stays a gesture, e.g. to run what was typed.
  if (e.key === 'Enter' && !e.ctrlKey && !e.metaKey && isMultilineEntry(active)) {
    return;
  }
  // Enter on a focused button activates that button natively; don't also fire a scope default.
  if (e.key === 'Enter' && isButtonLike(active)) {
    return;
  }
  // Navigation keys / Space inside a caret editor move the caret or type, Delete / Backspace
  // delete text there; leave them alone.
  if ((NAV_KEYS.has(e.key) || TEXT_DELETE_KEYS.has(e.key) || e.key === ' ') && isTextEntry(active)) {
    return;
  }
  // A character typed into a caret editor or a select without Ctrl, Meta or Alt is the element's: `?`
  // types a question mark there (a select seeks the option starting with it), while it opens the
  // overview of the keyboard shortcuts elsewhere. Function keys, Enter, Escape and gestures with
  // Ctrl, Meta or Alt reach the bindings from there.
  if (isTypedCharacter(e) && (isTextEntry(active) || isSelect(active))) {
    return;
  }
  // Ctrl/Meta+A inside a caret editor selects that editor's text, whatever a scope binds it to
  // (a table binds it to "select every row").
  if ((e.ctrlKey || e.metaKey) && (e.key === 'a' || e.key === 'A') && isTextEntry(active)) {
    return;
  }

  const gesture = eventToGesture(e);
  const ordered = _scopes.slice().sort((a, b) => b.id - a.id);
  for (const scope of ordered) {
    if (!scope.isActive()) {
      continue;
    }
    if (runBinding(scope, gesture)) {
      e.preventDefault();
      e.stopPropagation();
      return;
    }
    if (scope.modal) {
      // A modal surface traps all gestures; do not let unbound keys reach the background.
      break;
    }
  }
  // The keys holding on every surface, the modal ones too.
  if (runBinding(_globalScope, gesture)) {
    e.preventDefault();
    e.stopPropagation();
  }
}

/**
 * A command of the overview of the keyboard shortcuts with its keys, see {@link activeShortcuts}.
 */
export interface ActiveShortcut {
  /**
   * The keys running the command, in canonical form (see {@link normalizeGesture}), e.g. `Ctrl+S`:
   * the keys of a scope with the same description, in the order they were first bound.
   */
  readonly gestures: readonly string[];
  /** What the keys do, see {@link BindingDescription}. */
  readonly label: string;
}

/** The keys of one scope in the overview of the keyboard shortcuts, see {@link activeShortcuts}. */
export interface ShortcutGroup {
  /** The scope the keys are bound in. */
  readonly scope: KeyboardScope;
  /** The commands, in the order their first key was first bound in the scope. */
  readonly shortcuts: readonly ActiveShortcut[];
}

/**
 * The keys that are in force on the page now, with what they do: the overview of the keyboard
 * shortcuts.
 *
 * <p>The groups follow the active scopes from the innermost outward, as the dispatcher asks them
 * (see {@link dispatchKeydown}), and end with the first modal scope, which keeps every key from the
 * scopes behind it; the keys of the {@link globalScope global scope} follow as the last group. Of the
 * bindings of a gesture within a scope, the one bound last is asked first. A key is listed once, by
 * the binding that would run: a binding answering no name ({@link BindingDescription}) declines its
 * key, which then belongs to the binding bound before it in the same scope, and after the last of
 * them to the next scope outward; a binding without description is not listed and passes its key on
 * the same way. A scope without listed keys is left out. The keys of a scope with the same description form one
 * command, e.g. Shift with each arrow key extending the selection.</p>
 */
export function activeShortcuts(): ShortcutGroup[] {
  const groups: ShortcutGroup[] = [];
  const taken = new Set<string>();
  const ordered = _scopes.slice().sort((a, b) => b.id - a.id);
  for (const scope of ordered) {
    if (!scope.isActive()) {
      continue;
    }
    collectShortcuts(scope, taken, groups);
    if (scope.modal) {
      break;
    }
  }
  collectShortcuts(_globalScope, taken, groups);
  return groups;
}

/** Adds the group of the listed keys of the given scope not taken by an inner scope, if any. */
function collectShortcuts(scope: KeyboardScope, taken: Set<string>, groups: ShortcutGroup[]): void {
  // The keys of each description, in the order of the descriptions' first keys.
  const byLabel = new Map<string, string[]>();
  for (const [gesture, bindings] of scope.bindings) {
    if (taken.has(gesture)) {
      continue;
    }
    const label = describeBindings(bindings);
    if (label) {
      taken.add(gesture);
      const gestures = byLabel.get(label);
      if (gestures) {
        gestures.push(gesture);
      } else {
        byLabel.set(label, [gesture]);
      }
    }
  }
  if (byLabel.size > 0) {
    groups.push({ scope, shortcuts: Array.from(byLabel, ([label, gestures]) => ({ gestures, label })) });
  }
}

/**
 * Installs the single document-level keydown listener and the listeners that track the end of a
 * composition for {@link isCompositionKey}, and registers the page scope (idempotent, so the page
 * scope is registered exactly once).
 */
export function initKeyboardDispatcher(): void {
  if (_installed) {
    return;
  }
  _installed = true;
  registerScope(_pageScope);
  // Capture phase, ahead of every other listener: the keydown after a composition must know about
  // the composition before any control asks isCompositionKey().
  document.addEventListener('compositionend', rememberCompositionEnd, true);
  document.addEventListener('keydown', takeEndedComposition, true);
  document.addEventListener('keyup', forgetEndedComposition, true);
  // Bubble phase: focused widgets handle their own keys first; we are the fallback.
  document.addEventListener('keydown', dispatchKeydown, false);
}
