/**
 * Finds buttons the way a reader does: by their role and their accessible name, the `aria-label`
 * where there is one, else the text they show.
 */

/** The accessible name of a button. */
export function buttonName(button: Element): string {
  return button.getAttribute('aria-label') ?? (button.textContent ?? '').replace(/\s+/g, ' ').trim()
}

/** The button in `root` named `name`, or `null`. */
export function buttonNamed(root: ParentNode, name: string): HTMLButtonElement | null {
  return [...root.querySelectorAll('button')].find((button) => buttonName(button) === name) ?? null
}
