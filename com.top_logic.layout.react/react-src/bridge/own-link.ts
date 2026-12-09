/**
 * Links the client follows itself: a file to save, an address to hand to another application.
 *
 * The client lets the browser follow such an address the way it follows a link the user clicks: it
 * clicks a hidden link of its own. The click is the client's action, not an input of the user, so
 * the lock of a busy page lets it pass (see {@link isOwnLinkClick}): a command that ran longer than
 * the busy delay still saves its file or opens its address.
 */

/** What the link followed by {@link followLink} carries besides its address. */
export interface OwnLinkOptions {
  /** The name the target is saved under; makes the browser save it instead of displaying it. */
  download?: string;
  /** The relation of the link to the page, e.g. `noopener`. */
  rel?: string;
}

/** The links {@link followLink} is clicking at the moment. */
const _clicking = new Set<EventTarget>();

/**
 * Lets the browser follow the given address as a link the user clicks: clicks a hidden link of the
 * client with the given address, and removes it again.
 *
 * @param href The address to follow.
 * @param options What the link carries besides its address.
 */
export function followLink(href: string, options: OwnLinkOptions = {}): void {
  const link = document.createElement('a');
  link.href = href;
  if (options.download !== undefined) link.download = options.download;
  if (options.rel !== undefined) link.rel = options.rel;
  link.style.display = 'none';
  document.body.appendChild(link);
  _clicking.add(link);
  try {
    link.click();
  } finally {
    _clicking.delete(link);
    link.remove();
  }
}

/** Whether the given event is the click of a link {@link followLink} follows. */
export function isOwnLinkClick(event: Event): boolean {
  return event.target !== null && _clicking.has(event.target);
}
