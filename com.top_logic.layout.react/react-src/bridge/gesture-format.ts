/**
 * The display of a key gesture to the user: in a tooltip, a menu entry, the overview of the keyboard
 * shortcuts, and in the attribute `aria-keyshortcuts`.
 *
 * <p>A gesture is written as in a binding (see {@link parseGesture}): `F2`, `Ctrl+S`,
 * `Shift+Delete`. `Ctrl` is the command key of the platform, so on an Apple platform (see
 * {@link isApplePlatform}) a gesture shows with the symbols of that platform (`⌘S`, `⇧⌘S`).
 * Elsewhere, the names of the keys are those of the language of the user interface ("Strg+S",
 * "Ctrl+S"), joined by `+`.</p>
 */

import { cachedTranslations, useI18N } from './i18n';
import { parseGesture } from './keyboard-dispatcher';
import { isApplePlatform } from './platform';

/** The pseudo key name of the modifier `Ctrl` in {@link KEY_NAMES}. */
const CTRL = 'Ctrl';

/** The pseudo key name of the modifier `Alt` in {@link KEY_NAMES}. */
const ALT = 'Alt';

/** The pseudo key name of the modifier `Shift` in {@link KEY_NAMES}. */
const SHIFT = 'Shift';

/** The pseudo key name of the modifier `Meta` in {@link KEY_NAMES}, also its name in `aria-keyshortcuts`. */
const META = 'Meta';

/** The name of the control key in `aria-keyshortcuts`. */
const ARIA_CONTROL = 'Control';

/**
 * The I18N key and the English text of the name of a key, by its canonical name (see
 * {@link parseGesture}) or by the pseudo key name of a modifier. A key without an entry (a letter,
 * a digit, a function key) shows with its canonical name.
 */
const KEY_NAMES: Readonly<Record<string, readonly [i18nKey: string, fallback: string]>> = {
  [CTRL]: ['js.key.ctrl', 'Ctrl'],
  [ALT]: ['js.key.alt', 'Alt'],
  [SHIFT]: ['js.key.shift', 'Shift'],
  [META]: ['js.key.meta', 'Meta'],
  Enter: ['js.key.enter', 'Enter'],
  Escape: ['js.key.escape', 'Esc'],
  Delete: ['js.key.delete', 'Del'],
  Backspace: ['js.key.backspace', 'Backspace'],
  Insert: ['js.key.insert', 'Ins'],
  Tab: ['js.key.tab', 'Tab'],
  Space: ['js.key.space', 'Space'],
  ArrowUp: ['js.key.arrowUp', 'Up'],
  ArrowDown: ['js.key.arrowDown', 'Down'],
  ArrowLeft: ['js.key.arrowLeft', 'Left'],
  ArrowRight: ['js.key.arrowRight', 'Right'],
  PageUp: ['js.key.pageUp', 'Page Up'],
  PageDown: ['js.key.pageDown', 'Page Down'],
  Home: ['js.key.home', 'Home'],
  End: ['js.key.end', 'End'],
};

/**
 * The I18N keys of the names of the keys with their English texts, as {@link useI18N} takes them.
 * {@link useFormatGesture} translates them; a translation of them is the argument `names` of
 * {@link formatGesture}.
 */
export const KEY_NAME_TEXTS: Readonly<Record<string, string>> = Object.fromEntries(Object.values(KEY_NAMES));

/** The symbols of the modifiers on an Apple platform, in the order the platform shows them. */
const APPLE_MODIFIER_SYMBOLS = {
  alt: '\u2325', // ⌥
  shift: '\u21E7', // ⇧
  command: '\u2318', // ⌘
} as const;

/** The symbols of keys on an Apple platform, by canonical key name. */
const APPLE_KEY_SYMBOLS: Readonly<Record<string, string>> = {
  Enter: '\u21A9', // ↩
  Escape: '\u238B', // ⎋
  Delete: '\u2326', // ⌦
  Backspace: '\u232B', // ⌫
  Tab: '\u21E5', // ⇥
  ArrowUp: '\u2191', // ↑
  ArrowDown: '\u2193', // ↓
  ArrowLeft: '\u2190', // ←
  ArrowRight: '\u2192', // →
  PageUp: '\u21DE', // ⇞
  PageDown: '\u21DF', // ⇟
  Home: '\u2196', // ↖
  End: '\u2198', // ↘
};

/** The name of a key or modifier in the language of the given translations. */
function keyName(name: string, names: Readonly<Record<string, string>>): string {
  const entry = KEY_NAMES[name];
  if (!entry) {
    return name;
  }
  const [i18nKey, fallback] = entry;
  return names[i18nKey] ?? fallback;
}

/**
 * The text that shows a key gesture to the user.
 *
 * <p>Without the names of the keys, it takes the translations that have arrived (see
 * {@link cachedTranslations}); a component showing the result renders again when they arrive by
 * {@link useKeyNames}.</p>
 *
 * @param gesture The gesture as written in a binding, e.g. `Ctrl+S`, `F2`, `ENTER`.
 * @param names The translations of {@link KEY_NAME_TEXTS} in the language of the user interface;
 *     a name without translation is shown in English.
 * @returns "Strg+Umschalt+S" (German), "Ctrl+Shift+S" (English), "⇧⌘S" (Apple platform).
 */
export function formatGesture(gesture: string,
    names: Readonly<Record<string, string>> = cachedTranslations(KEY_NAME_TEXTS as Record<string, string>)): string {
  const parsed = parseGesture(gesture);
  if (isApplePlatform()) {
    return (parsed.alt ? APPLE_MODIFIER_SYMBOLS.alt : '')
      + (parsed.shift ? APPLE_MODIFIER_SYMBOLS.shift : '')
      + (parsed.ctrl || parsed.meta ? APPLE_MODIFIER_SYMBOLS.command : '')
      + (APPLE_KEY_SYMBOLS[parsed.key] ?? keyName(parsed.key, names));
  }
  const parts: string[] = [];
  if (parsed.ctrl) {
    parts.push(keyName(CTRL, names));
  }
  if (parsed.alt) {
    parts.push(keyName(ALT, names));
  }
  if (parsed.shift) {
    parts.push(keyName(SHIFT, names));
  }
  if (parsed.meta) {
    parts.push(keyName(META, names));
  }
  parts.push(keyName(parsed.key, names));
  return parts.join('+');
}

/**
 * The value of the attribute `aria-keyshortcuts` for a key gesture: the modifiers and the key named
 * as the WAI-ARIA specification requires (`Control+S`, `Shift+ArrowDown`, `Space`); on an Apple
 * platform, `Ctrl` is the command key and thus `Meta` (`Meta+S`).
 *
 * @param gesture The gesture as written in a binding, e.g. `Ctrl+S`, `F2`, `ENTER`.
 */
export function ariaKeyShortcuts(gesture: string): string {
  const parsed = parseGesture(gesture);
  const apple = isApplePlatform();
  const parts: string[] = [];
  if (parsed.ctrl && !apple) {
    parts.push(ARIA_CONTROL);
  }
  if (parsed.alt) {
    parts.push(ALT);
  }
  if (parsed.shift) {
    parts.push(SHIFT);
  }
  if (parsed.meta || (parsed.ctrl && apple)) {
    parts.push(META);
  }
  parts.push(parsed.key);
  return parts.join('+');
}

/**
 * The names of the keys in the language of the user interface, the argument `names` of
 * {@link formatGesture}. The component calling it renders again when the translations arrive.
 */
export function useKeyNames(): Readonly<Record<string, string>> {
  return useI18N(KEY_NAME_TEXTS as Record<string, string>);
}

/**
 * The function that shows a key gesture to the user in the language of the user interface: the
 * {@link formatGesture} with the translated names of the keys ({@link useKeyNames}).
 */
export function useFormatGesture(): (gesture: string) => string {
  const names = useKeyNames();
  return (gesture: string) => formatGesture(gesture, names);
}
