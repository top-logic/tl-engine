// The accessible name of a card whose content is an input.
import { React } from 'tl-react-bridge';

const { useEffect, useLayoutEffect } = React;

/** The elements a value is entered in: the native ones, and those carrying their role through ARIA. */
const FIELD_SELECTOR = 'input:not([type="hidden"]), textarea, select, [contenteditable="true"], '
  + '[role="combobox"], [role="textbox"], [role="spinbutton"], [role="checkbox"], [role="switch"], [role="slider"]';

/** What a screen reader leaves out. */
const UNREAD_SELECTOR = '[aria-hidden="true"], script, style';

/** What is no text of the card: the label of a field, which names the field only, and what is not read. */
const NO_TEXT_SELECTOR = `label, ${UNREAD_SELECTOR}`;

/** The text a dropdown without a value shows. */
const PLACEHOLDER_SELECTOR = '.tl-select__placeholder';

/** The attributes of the content a name may change with; the value of an input is its attribute `value` as well. */
const NAMING_ATTRIBUTES = [
  'value', 'aria-label', 'aria-labelledby', 'aria-hidden', 'aria-valuetext', 'aria-valuenow', 'alt',
  'contenteditable', 'role',
];

/** The events of the content a value may change with. */
const VALUE_EVENTS = ['input', 'change', 'focusin'];

/** The attribute naming a card. */
const ATTR_LABEL = 'aria-label';

const normalize = (text: string | null | undefined): string => (text ?? '').replace(/\s+/g, ' ').trim();

/** The text below the given element, without the elements the selector matches. */
function textOf(root: Element, excluded: string): string {
  const parts: string[] = [];
  root.childNodes.forEach((node) => {
    if (node.nodeType === Node.TEXT_NODE) {
      parts.push(node.textContent ?? '');
    } else if (node instanceof Element && !node.matches(excluded)) {
      parts.push(node.getAttribute(ATTR_LABEL) ?? node.getAttribute('alt') ?? textOf(node, excluded));
    }
  });
  return normalize(parts.join(' '));
}

/** The label the given field is named by. */
function labelOf(field: Element): string {
  const labels = (field.getAttribute('aria-labelledby') ?? '').split(/\s+/)
    .map((id) => (id ? document.getElementById(id) : null));
  const text = normalize(labels.map((label) => (label ? textOf(label, UNREAD_SELECTOR) : '')).join(' '));
  return text || normalize(field.getAttribute(ATTR_LABEL))
    || normalize(Array.from((field as HTMLInputElement).labels ?? [])
      .map((label) => textOf(label, UNREAD_SELECTOR)).join(' '));
}

/** The value the given field shows as text; none for a password, and for a field that is ticked. */
function valueOf(field: Element): string {
  if (field instanceof HTMLInputElement) {
    return ['password', 'checkbox', 'radio', 'file'].includes(field.type) ? '' : normalize(field.value);
  }
  if (field instanceof HTMLTextAreaElement) {
    return normalize(field.value);
  }
  if (field instanceof HTMLSelectElement) {
    return normalize(Array.from(field.selectedOptions).map((option) => option.text).join(' '));
  }
  return normalize(field.getAttribute('aria-valuetext') ?? field.getAttribute('aria-valuenow'))
    || textOf(field, `${UNREAD_SELECTOR}, ${PLACEHOLDER_SELECTOR}`);
}

/**
 * The name of a card whose content consists of input fields: the label and the value of each field,
 * and the label of the row the card is in, e.g. "Unit 22, Flow temperature".
 *
 * A card is named by its content, but what a field holds and the label it is named by are not reliably
 * part of that name, so that such a card would have none.
 *
 * @param card The element of the card.
 * @param row The label of the row, `null` in a grid without rows.
 * @returns `null` for a card that needs no name: one without a field, and one whose content has a text
 *          besides its fields, which names it.
 */
export function inputCardName(card: Element, row: string | null): string | null {
  const fields = Array.from(card.querySelectorAll(FIELD_SELECTOR))
    // An input inside a composite field, e.g. a dropdown, is a part of that field.
    .filter((field) => !card.contains(field.parentElement!.closest(FIELD_SELECTOR)));
  if (fields.length === 0) {
    return null;
  }
  // What stands around an input in a form field - its messages, its help - belongs to the input.
  const inputs = new Set(fields.map((field) => {
    const formField = field.closest('.tl-form-field');
    return formField && card.contains(formField) ? formField : field;
  }));
  if (hasTextBeside(card, inputs)) {
    return null;
  }
  const parts = fields.map((field) => normalize(labelOf(field) + ' ' + valueOf(field)));
  return [...parts, row].filter(Boolean).join(', ') || null;
}

/** Whether the given element holds a text, or a named element, outside of the given inputs. */
function hasTextBeside(element: Element, inputs: ReadonlySet<Element>): boolean {
  return Array.from(element.childNodes).some((node) => {
    if (node.nodeType === Node.TEXT_NODE) {
      return normalize(node.textContent) !== '';
    }
    if (!(node instanceof Element) || inputs.has(node) || node.matches(NO_TEXT_SELECTOR)) {
      return false;
    }
    return normalize(node.getAttribute(ATTR_LABEL) ?? node.getAttribute('alt')) !== '' || hasTextBeside(node, inputs);
  });
}

/**
 * Names the cards of a list by {@link inputCardName}, and keeps the names in step with the content: it
 * is rendered by controls of its own, which change without the grid being rendered.
 *
 * @param listRef The element whose children are the cards.
 * @param row The label of the row the list is in, `null` in a grid without rows.
 */
export function useInputCardNames(listRef: React.RefObject<HTMLElement | null>, row: string | null): void {
  const updateAll = () => {
    for (const card of Array.from(listRef.current?.children ?? [])) {
      const name = inputCardName(card, row);
      if (name === null) {
        card.removeAttribute(ATTR_LABEL);
      } else if (card.getAttribute(ATTR_LABEL) !== name) {
        card.setAttribute(ATTR_LABEL, name);
      }
    }
  };

  useLayoutEffect(updateAll);

  useEffect(() => {
    const list = listRef.current;
    if (!list) {
      return undefined;
    }
    updateAll();
    const observer = new MutationObserver((mutations) => {
      // The name set here is a change of a card itself.
      if (mutations.some(({ type, target }) => type !== 'attributes' || target.parentElement !== list)) {
        updateAll();
      }
    });
    observer.observe(list, {
      subtree: true, childList: true, characterData: true, attributes: true, attributeFilter: NAMING_ATTRIBUTES,
    });
    // An input being typed in changes its value without changing the document; the focus covers a value set by a script.
    VALUE_EVENTS.forEach((type) => list.addEventListener(type, updateAll));
    return () => {
      observer.disconnect();
      VALUE_EVENTS.forEach((type) => list.removeEventListener(type, updateAll));
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [listRef, row]);
}
