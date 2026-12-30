import type { React } from 'tl-react-bridge';

/**
 * Handler for a press on the commands in a bar that has other elements as well - the link back, the
 * close button. When one of them has the focus, which the bar gave it when it was shown, the pressed
 * button takes it, so that the focus returns there after a question of the command.
 *
 * <p>The trigger of a menu leaves the focus where it is on a press, since that is usually the content
 * its commands act on. Outside the bar the focus therefore stays.</p>
 */
export function focusPressedInBar(event: React.MouseEvent<HTMLElement>): void {
  const commands = event.currentTarget;
  const pressed = (event.target as Element).closest('button');
  // The entries of a menu are children in React, but not in the document.
  if (pressed && commands.contains(pressed) && commands.parentElement?.contains(document.activeElement)) {
    pressed.focus({ preventScroll: true });
  }
}
