import { afterEach, describe, expect, test, vi } from 'vitest';
import { docElement } from './documentation';

/** Documentation with a link to another page of the help, as the help pages write it. */
const SWITCH_HELP = '<h2>switch</h2>'
  + '<p>Several <a class="tlObject" href="?page=if&amp;uuid=c1d1"><b>if conditions</b></a></p>';

const IF_HELP = '<h2>if</h2><a class="tlObject" href="?page=switch&amp;uuid=17">switch</a>';

const PAGES: Record<string, string> = { switch: SWITCH_HELP, if: IF_HELP };

/** Clicks an element and answers whether the browser would follow the link. */
function click(element: Element): boolean {
  return element.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true }));
}

afterEach(() => {
  document.body.replaceChildren();
});

describe('A link in the documentation', () => {
  function show(html: string) {
    const documentationOf = vi.fn(async (name: string) => PAGES[name]);
    const doc = docElement(html, documentationOf);
    document.body.append(doc);
    return { doc, documentationOf };
  }

  test('to a page of the help shows the page in the same box', async () => {
    const { doc, documentationOf } = show(SWITCH_HELP);

    expect(click(doc.querySelector('b')!)).toBe(false);
    await vi.waitFor(() => expect(doc.innerHTML).toBe(IF_HELP));
    expect(documentationOf).toHaveBeenCalledWith('if');

    expect(click(doc.querySelector('a')!)).toBe(false);
    await vi.waitFor(() => expect(doc.querySelector('h2')!.textContent).toBe('switch'));
  });

  test('to a page that is not found leaves the documentation and the application as they are', async () => {
    const html = '<a href="?page=none&amp;uuid=1">none</a>';
    const { doc, documentationOf } = show(html);

    expect(click(doc.querySelector('a')!)).toBe(false);
    await Promise.resolve();
    expect(documentationOf).toHaveBeenCalledWith('none');
    expect(doc.innerHTML).toBe(html);
  });

  test('to another site opens a window of its own', () => {
    const { doc, documentationOf } = show('<a href="https://docs.oracle.com/x?page=if">Java</a>');
    const link = doc.querySelector('a')!;
    // jsdom does not navigate.
    link.addEventListener('click', (event) => event.preventDefault());

    click(link);
    expect(documentationOf).not.toHaveBeenCalled();
    expect(link.target).toBe('_blank');
    expect(link.rel).toBe('noopener noreferrer');
  });
});
