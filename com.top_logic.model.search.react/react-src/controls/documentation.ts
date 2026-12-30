// The documentation popups of the TL-Script editor.

/** The address of a page on another site. */
const EXTERNAL_LINK_PATTERN = /^(https?:)?\/\//i;

/** Parameter of a link between pages of the help: the name of the linked page. */
const PAGE_PARAMETER = 'page';

/** Requests the documentation of a token or of a page of the help from the server. */
export type DocumentationSource = (name: string) => Promise<string | undefined>;

/** Shows documentation in an element. A link to another site opens in a window of its own. */
function showDocumentation(container: HTMLElement, docHTML: string) {
  container.innerHTML = docHTML;
  container.querySelectorAll('a[href]').forEach((link) => {
    if (EXTERNAL_LINK_PATTERN.test(link.getAttribute('href')!)) {
      link.setAttribute('target', '_blank');
      link.setAttribute('rel', 'noopener noreferrer');
    }
  });
}

/**
 * Wraps documentation HTML delivered by the server into an element.
 *
 * A link to another page of the help shows that page in the same element. The browser never follows
 * it: relative to the application, its address is the application itself.
 */
export function docElement(docHTML: string, documentationOf: DocumentationSource, className?: string): HTMLElement {
  const div = document.createElement('div');
  // The help text is body text of the design system, whatever popup of the library holds it.
  div.className = className ? 'tl-type-body ' + className : 'tl-type-body';
  showDocumentation(div, docHTML);
  div.addEventListener('click', (event) => {
    const href = (event.target as Element).closest?.('a[href]')?.getAttribute('href');
    if (href == null || EXTERNAL_LINK_PATTERN.test(href)) {
      return;
    }
    event.preventDefault();
    const page = new URLSearchParams(href.substring(href.indexOf('?') + 1)).get(PAGE_PARAMETER);
    if (page) {
      void documentationOf(page).then((linkedHTML) => {
        if (linkedHTML) {
          showDocumentation(div, linkedHTML);
          div.scrollTop = 0;
        }
      });
    }
  });
  return div;
}
