/**
 * Links in the content of the page: a link of a text, which the browser follows by loading the
 * address, not by a command. One that leads to a page of the application replaces the page
 * displayed, any other opens beside the application.
 */

import { LINK_REL, LINK_TARGET, opensPage } from './address';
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
  if (address.origin !== window.location.origin || !isPagePath(address.pathname)) {
    return null;
  }
  return isWithinPage(address) ? null : address.href;
}

/** Whether the address is a place within the page displayed. */
function isWithinPage(address: URL): boolean {
  const page = window.location;
  return address.origin === page.origin && address.pathname === page.pathname && address.search === page.search
    && address.href.includes('#');
}

/** Attribute of a link whose target the server follows (`ReactHtmlControl.LINK_ATTRIBUTE`). */
const SERVER_LINK_ATTRIBUTE = 'data-tl-link';

/**
 * Lets a link of a text open its address in a tab of its own where following it would replace the
 * application: with a page of another site, a file or data. A link to a page of the application, to a
 * place within the page displayed, or to another program (an e-mail to write, a number to call)
 * stays as it is, and so does one that says itself where it opens.
 */
export function openOutsideInOwnTab(link: Element): void {
  const href = link.getAttribute('href');
  if (href === null || link.hasAttribute('target') || link.hasAttribute('download')
      || link.hasAttribute(SERVER_LINK_ATTRIBUTE) || !opensPage(href)) {
    return;
  }
  const address = new URL(href, document.baseURI);
  if (isWithinPage(address) || (address.origin === window.location.origin && isPagePath(address.pathname))) {
    return;
  }
  link.setAttribute('target', LINK_TARGET);
  link.setAttribute('rel', LINK_REL);
}

/** The given markup with its links treated as {@link openOutsideInOwnTab} does. */
export function outsideLinksInOwnTab(html: string): string {
  if (!/<a\s/i.test(html)) return html;
  const template = document.createElement('template');
  template.innerHTML = html;
  template.content.querySelectorAll('a[href]').forEach(openOutsideInOwnTab);
  return template.innerHTML;
}
