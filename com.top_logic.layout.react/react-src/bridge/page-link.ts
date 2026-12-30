/**
 * Links in the content of the page that lead to another page of the application: a link of a text,
 * which the browser follows by loading the address, not by a command.
 */

import { getApiBase, getContextPath, getViewBasePath } from './page-context';

/** Whether the path is that of a page of the application: its start address, or one of its views. */
function isPagePath(path: string): boolean {
  if (path === getContextPath() || path === getApiBase()) return true;
  const views = getViewBasePath();
  // A page outside the views does not know where they are.
  return views !== '/' && (path + '/' === views || path.startsWith(views));
}

/**
 * The absolute address of the page of the application that the browser loads into this window for the
 * given click on a link, `null` for any other click: one on no link, on a link to another site, to a
 * place within the page displayed, to a file or to data of the application, one that opens a window
 * or a tab (by the link or by the key held), and one that the element clicked has handled itself.
 *
 * <p>For a surface that covers the page and closes when the user follows a link in it. The page
 * loaded shows the state the server holds, so the surface keeps the browser from loading it, tells
 * the server that it closes, and then leaves with `leavePageWhenAnswered`.</p>
 */
export function followedPageLink(event: MouseEvent): string | null {
  if (event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) {
    return null;
  }
  const link = event.target instanceof Element ? event.target.closest<HTMLAnchorElement>('a[href]') : null;
  if (link === null || link.hasAttribute('download') || (link.target !== '' && link.target !== '_self')) {
    return null;
  }
  let address: URL;
  try {
    address = new URL(link.href);
  } catch {
    return null;
  }
  const page = window.location;
  if (address.origin !== page.origin || !isPagePath(address.pathname)) {
    return null;
  }
  const withinPage = address.href.includes('#') && address.pathname === page.pathname && address.search === page.search;
  return withinPage ? null : address.href;
}
