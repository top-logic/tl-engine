/**
 * Test support for code depending on the platform (see `isApplePlatform` in platform.ts): lets the
 * test environment report a platform.
 */

/** The platform of an Apple computer, as `navigator.platform` reports it. */
export const APPLE_PLATFORM_NAME = 'MacIntel';

/** The platform of a Windows computer, as `navigator.platform` reports it. */
export const WINDOWS_PLATFORM_NAME = 'Win32';

/**
 * Lets the browser report the given platform in `navigator.platform`; `null` restores the platform
 * of the test environment.
 */
export function setPlatform(platform: string | null): void {
  if (platform == null) {
    delete (navigator as unknown as Record<string, unknown>).platform;
  } else {
    Object.defineProperty(navigator, 'platform', { value: platform, configurable: true });
  }
}
