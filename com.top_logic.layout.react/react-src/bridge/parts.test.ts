import { afterEach, describe, expect, it } from 'vitest';

import { buttonKeyHint, buttonPartAttributes } from './parts';
import type { ButtonPartProps } from './parts';
import { APPLE_PLATFORM_NAME, setPlatform } from './platform-testing';
import { TOOLTIP_ATTR, TOOLTIP_WHEN_ATTR, WHEN_TRUNCATED } from './tooltip-host';

/** A button with a label, as a toolbar draws it. */
const SAVE: ButtonPartProps = { label: 'Save', display: 'label-only', appearance: 'secondary' };

/** A button showing its icon alone. */
const SAVE_ICON: ButtonPartProps = { label: 'Save', image: 'css:fa-solid fa-floppy-disk', display: 'icon-only', appearance: 'ghost' };

afterEach(() => setPlatform(null));

describe('buttonPartAttributes with a key', () => {
  it('ends the tooltip with a key to show and shows it always, also beside a label that is not clipped', () => {
    const attributes = buttonPartAttributes({ ...SAVE, keyGesture: 'F2', keyHint: true });

    expect(attributes[TOOLTIP_ATTR]).toBe('text:Save (F2)');
    expect(attributes[TOOLTIP_WHEN_ATTR]).toBeUndefined();
    expect(attributes['aria-keyshortcuts']).toBe('F2');
  });

  it('ends the tooltip of a button showing its icon alone with the key', () => {
    const attributes = buttonPartAttributes({ ...SAVE_ICON, keyGesture: 'Ctrl+S', keyHint: true });

    expect(attributes[TOOLTIP_ATTR]).toBe('text:Save (Ctrl+S)');
    expect(attributes['aria-keyshortcuts']).toBe('Control+S');
  });

  it('ends an explicit tooltip with the key', () => {
    const attributes = buttonPartAttributes({ ...SAVE, tooltip: 'Saves the changes', keyGesture: 'Ctrl+S', keyHint: true });

    expect(attributes[TOOLTIP_ATTR]).toBe('text:Saves the changes (Ctrl+S)');
    expect(attributes[TOOLTIP_WHEN_ATTR]).toBeUndefined();
  });

  it('shows the key with the symbols of an Apple platform', () => {
    setPlatform(APPLE_PLATFORM_NAME);

    const attributes = buttonPartAttributes({ ...SAVE_ICON, keyGesture: 'Ctrl+S', keyHint: true });

    expect(attributes[TOOLTIP_ATTR]).toBe('text:Save (\u2318S)');
    expect(attributes['aria-keyshortcuts']).toBe('Meta+S');
  });

  it('announces a key by convention (Enter) but keeps the tooltip as without a key', () => {
    const attributes = buttonPartAttributes({ ...SAVE, keyGesture: 'ENTER' });

    expect(attributes['aria-keyshortcuts']).toBe('Enter');
    expect(attributes[TOOLTIP_ATTR]).toBe('text:Save');
    expect(attributes[TOOLTIP_WHEN_ATTR]).toBe(WHEN_TRUNCATED);
  });

  it('is unchanged without a key', () => {
    const attributes = buttonPartAttributes(SAVE);

    expect(attributes['aria-keyshortcuts']).toBeUndefined();
    expect(attributes[TOOLTIP_ATTR]).toBe('text:Save');
    expect(attributes[TOOLTIP_WHEN_ATTR]).toBe(WHEN_TRUNCATED);
    expect(buttonPartAttributes(SAVE_ICON)[TOOLTIP_ATTR]).toBe('text:Save');
  });

  it('leaves the key out of the tooltip of a menu entry, which shows it beside its label', () => {
    const entry: ButtonPartProps = { ...SAVE, appearance: 'menu-item', keyGesture: 'F8', keyHint: true };

    const attributes = buttonPartAttributes(entry);

    expect(attributes[TOOLTIP_ATTR]).toBe('text:Save');
    expect(attributes[TOOLTIP_WHEN_ATTR]).toBe(WHEN_TRUNCATED);
    expect(attributes['aria-keyshortcuts']).toBe('F8');
    expect(buttonKeyHint(entry)).toBe('F8');
  });

  it('shows no key that is not to be shown', () => {
    expect(buttonKeyHint({ keyGesture: 'ENTER' })).toBeNull();
    expect(buttonKeyHint({ keyHint: true })).toBeNull();
  });
});
