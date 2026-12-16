/**
 * Finds buttons the way a reader does: by their role and their accessible name.
 */

/** The accessible name of a button: its `aria-label`, else the text it shows to assistive technology. */
export function buttonName(button: Element): string {
  const label = button.getAttribute('aria-label')
  if (label !== null) return label
  const shown = button.cloneNode(true) as Element
  shown.querySelectorAll('[aria-hidden="true"]').forEach((hidden) => hidden.remove())
  return (shown.textContent ?? '').replace(/\s+/g, ' ').trim()
}

/** The button in `root` named `name`, or `null`. */
export function buttonNamed(root: ParentNode, name: string): HTMLButtonElement | null {
  return [...root.querySelectorAll('button')].find((button) => buttonName(button) === name) ?? null
}

/** The button in `root` whose accessible name matches `pattern`, or `null`. */
export function buttonMatching(root: ParentNode, pattern: RegExp): HTMLButtonElement | null {
  return [...root.querySelectorAll('button')].find((button) => pattern.test(buttonName(button))) ?? null
}
