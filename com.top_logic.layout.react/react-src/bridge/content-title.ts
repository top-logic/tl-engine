// The title of a piece of content, for the element around it that has no name of its own.
//
// An element showing arbitrary content - a tile of a dashboard - is named after the title its content displays. The
// title may be computed or lie deep in the content, so only the content knows it: a titled control (a panel) reports the
// element displaying its title, and the element around it refers to that element. The title itself is never copied, a
// change of its text needs no report.

import React, { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react';
import { useDisplayed } from './displayed';

/** The element a titled control reports its title to, see {@link useContentTitle}. */
export interface ContentTitleHost {

  /**
   * Reports the title displayed by the element with the given id.
   *
   * @returns Withdraws the report.
   */
  addTitle(titleId: string): () => void;
}

/** The innermost element named after its content, `null` where no one asks for a title. */
const ContentTitleContext = createContext<ContentTitleHost | null>(null);

/**
 * Reports the title of the calling control to the element around it while the control is displayed (see
 * {@link useDisplayed}).
 *
 * @param titleId The id of the element displaying the title and nothing else; `null` while there is none.
 */
export function useTitleReport(titleId: string | null): void {
  const host = useContext(ContentTitleContext);
  const displayed = useDisplayed();
  useEffect(
    () => (host === null || titleId === null || !displayed ? undefined : host.addTitle(titleId)),
    [host, titleId, displayed]);
}

/** Lets the controls rendered inside report their title to the given host. */
export const ContentTitleProvider: React.FC<{ host: ContentTitleHost; children?: React.ReactNode }> =
  ({ host, children }) => React.createElement(ContentTitleContext.Provider, { value: host }, children);

/**
 * Passes the titles reported inside on while it is open, and holds them back while it is closed: the title of a titled
 * control stands for its whole content, the titles inside it are those of parts. Opening and closing keeps the children
 * mounted.
 *
 * @param open Whether a title reported inside reaches the element around.
 */
export const ContentTitleGate: React.FC<{ open: boolean; children?: React.ReactNode }> = ({ open, children }) => {
  const host = useContext(ContentTitleContext);
  return React.createElement(ContentTitleContext.Provider, { value: open ? host : null }, children);
};

/** The first of the elements with the given ids inside the container, in document order. */
function firstInside(container: HTMLElement | null, ids: Iterable<string>): HTMLElement | null {
  let first: HTMLElement | null = null;
  for (const id of ids) {
    const element = document.getElementById(id);
    if (element === null || container === null || !container.contains(element)) {
      // A popup opened by the content is no part of what the container shows.
      continue;
    }
    if (first === null || (element.compareDocumentPosition(first) & Node.DOCUMENT_POSITION_FOLLOWING) !== 0) {
      first = element;
    }
  }
  return first;
}

/**
 * The title of the content of the calling element: the element displaying the title reported inside (see
 * {@link useTitleReport}). Of several titles the first one in document order counts; when it goes, the next one takes
 * its place.
 *
 * @param container The element holding the content.
 * @returns The element displaying the title, `null` while the content displays none, and the host to provide to the
 *          content (see {@link ContentTitleProvider}).
 */
export function useContentTitle(container: React.RefObject<HTMLElement | null>): [HTMLElement | null, ContentTitleHost] {
  const reports = useRef(new Map<object, string>()).current;
  const [title, setTitle] = useState<HTMLElement | null>(null);
  const [several, setSeveral] = useState(false);

  const update = useCallback(() => {
    setTitle(firstInside(container.current, reports.values()));
    setSeveral(reports.size > 1);
  }, [container, reports]);

  const host = useMemo<ContentTitleHost>(() => ({
    addTitle(titleId: string) {
      const report = {};
      reports.set(report, titleId);
      update();
      return () => {
        reports.delete(report);
        update();
      };
    },
  }), [reports, update]);

  // Content moved within the container reports nothing, but may change which title is the first.
  useEffect(() => {
    if (!several || container.current === null) {
      return undefined;
    }
    const observer = new MutationObserver(update);
    observer.observe(container.current, { childList: true, subtree: true });
    return () => observer.disconnect();
  }, [several, container, update]);

  return [title, host];
}

/** The text the given element displays, `null` for no text. */
function textOf(element: HTMLElement): string | null {
  return (element.innerText ?? element.textContent ?? '').replace(/\s+/g, ' ').trim() || null;
}

/**
 * The text the given element displays, following its changes; `null` without an element or a text.
 *
 * For a text that becomes part of another one, such as an announcement. A name alone refers to the element instead
 * (`aria-labelledby`), which needs no observer.
 */
export function useElementText(element: HTMLElement | null): string | null {
  const [text, setText] = useState<string | null>(null);
  useEffect(() => {
    if (element === null) {
      setText(null);
      return undefined;
    }
    const update = () => setText(textOf(element));
    update();
    const observer = new MutationObserver(update);
    observer.observe(element, { childList: true, characterData: true, subtree: true });
    return () => observer.disconnect();
  }, [element]);
  return text;
}
