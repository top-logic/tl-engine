import { afterEach, describe, expect, it } from 'vitest';

import { isApplePlatform, isCommandKeyHeld } from './platform';
import { APPLE_PLATFORM_NAME, WINDOWS_PLATFORM_NAME, setPlatform } from './platform-testing';

afterEach(() => setPlatform(null));

describe('isApplePlatform', () => {
  it.each([
    [APPLE_PLATFORM_NAME, true],
    ['iPhone', true],
    ['iPad', true],
    [WINDOWS_PLATFORM_NAME, false],
    ['Linux x86_64', false],
  ])('takes %s for an Apple platform: %s', (platform, apple) => {
    setPlatform(platform);

    expect(isApplePlatform()).toBe(apple);
  });
});

describe.each([
  ['an Apple platform', APPLE_PLATFORM_NAME, 'metaKey', 'ctrlKey'],
  ['another platform', WINDOWS_PLATFORM_NAME, 'ctrlKey', 'metaKey'],
] as const)('isCommandKeyHeld on %s', (_, platform, commandKey, otherKey) => {
  it('is held with the command key of the platform in a keyboard event', () => {
    setPlatform(platform);

    expect(isCommandKeyHeld(new KeyboardEvent('keydown', { key: 'a', [commandKey]: true }))).toBe(true);
    expect(isCommandKeyHeld(new KeyboardEvent('keydown', { key: 'a', [otherKey]: true }))).toBe(false);
  });

  it('is held with the command key of the platform in a mouse event', () => {
    setPlatform(platform);

    expect(isCommandKeyHeld(new MouseEvent('click', { [commandKey]: true }))).toBe(true);
    expect(isCommandKeyHeld(new MouseEvent('click', { [otherKey]: true }))).toBe(false);
    expect(isCommandKeyHeld(new MouseEvent('click'))).toBe(false);
  });
});
