/**
 * The platform the browser runs on, as far as the user interface depends on it.
 */

/** The platform report of a browser supporting User-Agent Client Hints. */
interface NavigatorUAData {
  readonly platform?: string;
}

/** Platform names of Apple devices: `macOS` (Client Hints), `MacIntel`, `iPhone`, `iPad`, `iPod`. */
const APPLE_PLATFORM = /mac|iphone|ipad|ipod/i;

/**
 * Whether the browser runs on an Apple platform (macOS, iOS, iPadOS).
 *
 * <p>There, the command key (⌘) is the key for commands, and the control key belongs to the text
 * fields (moving the caret). The keyboard dispatcher therefore takes the command key for the
 * modifier `Ctrl` of a key binding, and the display of a key uses the symbols of the platform.</p>
 */
export function isApplePlatform(): boolean {
  if (typeof navigator === 'undefined') {
    return false;
  }
  const clientHints = (navigator as Navigator & { userAgentData?: NavigatorUAData }).userAgentData;
  return APPLE_PLATFORM.test(clientHints?.platform || navigator.platform || '');
}

/** The modifier state of a keyboard or mouse event, as far as {@link isCommandKeyHeld} reads it. */
export interface CommandModifiers {
  readonly ctrlKey: boolean;
  readonly metaKey: boolean;
}

/**
 * Whether the command key of the platform is held during the given keyboard or mouse event: the
 * command key (⌘) on an Apple platform (see {@link isApplePlatform}), the control key elsewhere.
 *
 * <p>It is the modifier of the gestures the user interface writes as `Ctrl`: Ctrl+click toggles a
 * selection, Ctrl+Enter, Ctrl+A. On an Apple platform, a click with the control key opens the
 * context menu, and the control key in a text field moves the caret.</p>
 */
export function isCommandKeyHeld(event: CommandModifiers): boolean {
  return isApplePlatform() ? event.metaKey : event.ctrlKey;
}
