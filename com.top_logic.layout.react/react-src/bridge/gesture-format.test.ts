import { afterEach, describe, expect, it } from 'vitest';

import { ariaKeyShortcuts, formatGesture } from './gesture-format';
import { APPLE_PLATFORM_NAME, WINDOWS_PLATFORM_NAME, setPlatform } from './platform-testing';

/**
 * The German names of the keys, as the server answers the i18n request of useFormatGesture (see
 * messages_de.properties of the module).
 */
const GERMAN: Record<string, string> = {
  'js.key.ctrl': 'Strg',
  'js.key.shift': 'Umschalt',
  'js.key.enter': 'Eingabe',
  'js.key.delete': 'Entf',
  'js.key.arrowDown': 'Pfeil nach unten',
};

/** No translations: the English names. */
const ENGLISH: Record<string, string> = {};

afterEach(() => setPlatform(null));

describe('formatGesture', () => {
  it.each([
    ['Ctrl+S', 'Strg+S', 'Ctrl+S'],
    ['Ctrl+Shift+ArrowDown', 'Strg+Umschalt+Pfeil nach unten', 'Ctrl+Shift+Down'],
    ['F2', 'F2', 'F2'],
    ['ENTER', 'Eingabe', 'Enter'],
    ['Delete', 'Entf', 'Del'],
    ['shift+delete', 'Umschalt+Entf', 'Shift+Del'],
  ])('shows %s as "%s" in German and "%s" in English', (gesture, german, english) => {
    setPlatform(WINDOWS_PLATFORM_NAME);

    expect(formatGesture(gesture, GERMAN)).toBe(german);
    expect(formatGesture(gesture, ENGLISH)).toBe(english);
  });

  it.each([
    ['Ctrl+S', '\u2318S'],
    ['Meta+S', '\u2318S'],
    ['Ctrl+Shift+S', '\u21E7\u2318S'],
    ['Ctrl+Alt+S', '\u2325\u2318S'],
    ['Ctrl+Shift+ArrowDown', '\u21E7\u2318\u2193'],
    ['F2', 'F2'],
    ['ENTER', '\u21A9'],
    ['Delete', '\u2326'],
  ])('shows %s as "%s" on an Apple platform, in every language', (gesture, apple) => {
    setPlatform(APPLE_PLATFORM_NAME);

    expect(formatGesture(gesture, GERMAN)).toBe(apple);
    expect(formatGesture(gesture, ENGLISH)).toBe(apple);
  });
});

describe('ariaKeyShortcuts', () => {
  it.each([
    ['Ctrl+S', 'Control+S', 'Meta+S'],
    ['Ctrl+Shift+ArrowDown', 'Control+Shift+ArrowDown', 'Shift+Meta+ArrowDown'],
    ['F2', 'F2', 'F2'],
    ['ENTER', 'Enter', 'Enter'],
    ['Delete', 'Delete', 'Delete'],
    ['Space', 'Space', 'Space'],
    ['Meta+S', 'Meta+S', 'Meta+S'],
  ])('writes %s as "%s", on an Apple platform as "%s"', (gesture, other, apple) => {
    setPlatform(WINDOWS_PLATFORM_NAME);
    expect(ariaKeyShortcuts(gesture)).toBe(other);

    setPlatform(APPLE_PLATFORM_NAME);
    expect(ariaKeyShortcuts(gesture)).toBe(apple);
  });
});
