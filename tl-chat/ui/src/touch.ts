/**
 * Whether the only pointer of the device is a finger, the media query by which the design system
 * enlarges its touch targets. There, a text field that takes the focus opens the keyboard over half
 * of the screen, so the chat moves the focus into one only when the user taps it.
 */
export function touchOnly(): boolean {
  return (
    typeof window !== 'undefined' &&
    typeof window.matchMedia === 'function' &&
    window.matchMedia('(hover: none) and (pointer: coarse)').matches
  )
}
