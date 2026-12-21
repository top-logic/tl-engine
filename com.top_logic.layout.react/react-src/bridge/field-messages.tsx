import React, { useCallback, useEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { usePart } from './parts';
import { useI18N } from './i18n';
import { ThemeIcon } from './ThemeIcon';
import { anchoredOverlayProps, nextFocusable } from './focus-trap';
import { useFocusAfterRemove } from './focus-after-remove';
import { pressClosedSurface, useCloseOnOutsidePress } from './outside-press';
import { usePopover } from './popover';
import { useStandaloneKeyboardScope } from './tl-react-bridge';

const I18N_KEYS = {
  'js.formField.showError': 'Show error',
  'js.formField.showWarnings': 'Show warnings',
};

/** The messages a {@link CompactFieldMessages} stands for. */
export interface FieldMessage {
  /** The ID of the element describing the input by the message. */
  id: string;

  /** The text of the message. */
  text: string;
}

/** The props of {@link CompactFieldMessages}. */
export interface CompactFieldMessagesProps {
  /** The control ID of the field. */
  controlId: string;

  /** The kind of the messages, the `data-tl-state` of the marker and of the messages. */
  kind: 'error' | 'warning';

  /** The messages; without any, nothing is drawn. */
  messages: FieldMessage[];

  /** The icon of the messages, encoded as for `ThemeIcon`. */
  icon?: unknown;

  /** The root element of the field. */
  rootRef: React.RefObject<HTMLElement | null>;

  /** The element of the input that takes the focus. */
  focusTarget: () => HTMLElement | null;
}

/**
 * The messages of a field that has no room for them beside its input, as in a table cell.
 *
 * <p>The messages are kept off the screen in visually hidden elements that describe the input. A
 * marker, a button of the part `Button` with the class `tl-form-field__marker`, stands for them: it
 * shows them as tooltip and opens them in a popover on a press; Escape and a press outside close the
 * popover.</p>
 *
 * <p>The marker vanishes with the messages, also while it has the focus: a corrected value is sent
 * when Tab leaves the input, which leads to the marker. The focus then goes on to what follows the
 * field if it came from the field, and to the input otherwise. A field therefore keeps this component
 * mounted while it has no messages.</p>
 */
export function CompactFieldMessages(props: CompactFieldMessagesProps) {
  const { controlId, kind, messages, icon, rootRef, focusTarget } = props;
  const i18n = useI18N(I18N_KEYS);
  const Button = usePart('Button');

  const showMarker = messages.length > 0;
  const [messagesOpen, setMessagesOpen] = useState(false);
  const popoverOpen = showMarker && messagesOpen;
  const [marker, setMarker] = useState<HTMLElement | null>(null);
  const markerRef = useRef<HTMLElement | null>(null);
  const surfaceRef = useRef<HTMLDivElement | null>(null);

  // Whether the focus of the marker came from the input, on its way to what follows the field.
  const passingRef = useRef(false);
  const noteMarkerRemoval = useFocusAfterRemove(showMarker, () => {
    const next = passingRef.current && rootRef.current !== null ? nextFocusable(rootRef.current) : null;
    return next === null ? null : [next];
  }, focusTarget);
  useEffect(() => {
    if (marker === null) return undefined;
    const handleFocus = (event: FocusEvent) => {
      passingRef.current = event.relatedTarget instanceof Node && rootRef.current?.contains(event.relatedTarget) === true;
    };
    marker.addEventListener('focus', handleFocus);
    return () => marker.removeEventListener('focus', handleFocus);
  }, [marker, rootRef]);
  const setMarkerRefs = useCallback((el: HTMLElement | null) => {
    if (el === null && markerRef.current !== null && markerRef.current === document.activeElement) {
      noteMarkerRemoval(0, markerRef.current);
    }
    markerRef.current = el;
    setMarker(el);
  }, [noteMarkerRemoval]);

  const closeMessages = useCallback(() => setMessagesOpen(false), []);
  const toggleMessages = useCallback((event: React.MouseEvent) => {
    // The press belongs to the marker, not to a row or cell around the field.
    event.stopPropagation();
    passingRef.current = false;
    // The press of this click has closed a surface: the gesture is spent.
    if (pressClosedSurface()) {
      return;
    }
    setMessagesOpen(open => !open);
  }, []);
  const { setFloating, style: popoverStyle } = usePopover({ open: popoverOpen, anchor: marker, placement: 'bottom-end' });
  const setSurfaceRefs = useCallback((el: HTMLDivElement | null) => {
    surfaceRef.current = el;
    setFloating(el);
  }, [setFloating]);
  useStandaloneKeyboardScope(popoverOpen, { ESCAPE: closeMessages });
  useCloseOnOutsidePress(popoverOpen, [markerRef, surfaceRef], closeMessages);

  if (!showMarker) {
    return null;
  }
  const isError = kind === 'error';
  const image = typeof icon === 'string' ? icon : undefined;
  const messagesId = `${controlId}-messages`;
  return (
    <>
      <Button ref={setMarkerRefs} label={isError ? i18n['js.formField.showError'] : i18n['js.formField.showWarnings']}
        image={image} display="icon-only" appearance="ghost" small tooltip={messages.map(message => message.text).join('\n')}
        className="tl-form-field__marker" data-tl-state={kind}
        aria-expanded={popoverOpen} aria-controls={popoverOpen ? messagesId : undefined} onClick={toggleMessages} />
      {popoverOpen && createPortal(
        <div id={messagesId} ref={setSurfaceRefs} className="tl-popover tl-form-field__messages" style={popoverStyle}
          data-tl-state={kind} {...anchoredOverlayProps}>
          {messages.map(message => (
            <div key={message.id} className="tl-form-field__message tl-type-label">
              {image !== undefined && <ThemeIcon encoded={image} className="tl-icon-sm" />}
              <span>{message.text}</span>
            </div>
          ))}
        </div>,
        document.body,
      )}
      {messages.map(message => (
        <div key={message.id} id={message.id} className="tl-visually-hidden" role={isError ? 'alert' : undefined}
          aria-live={isError ? undefined : 'polite'}>{message.text}</div>
      ))}
    </>
  );
}
