import { React, useTLState, useTLTypingField, rootClassName, useFieldLabelProps, useFieldOffersReset, fieldInputId, usePart } from 'tl-react-bridge';
import type { TLCellProps, PasswordInputStateJson } from 'tl-react-bridge';
import { showsValueOnly, validationOf } from './form/fieldState';
import { ClearButton, offersClearOnRequest } from './form/ClearButton';

const { useCallback, useEffect, useLayoutEffect, useRef, useState } = React;

/** What a password field shows in place of a password that is set. */
const MASK = '••••••••';

type TextElement = HTMLInputElement | HTMLTextAreaElement;

/**
 * Shows a text in an input without leaving it in the HTML attribute `value`: sets the text of the
 * element itself, after each rendering and when the part puts another element in its place. A text
 * the element shows already is not written again, which keeps the caret of the user who types it.
 *
 * @param text The text to show.
 * @param element Receives the element.
 * @returns The reference to give to the input.
 */
function useUnmarkedText(text: string, element: React.RefObject<TextElement | null>): (node: TextElement | null) => void {
  const textRef = useRef(text);
  textRef.current = text;

  const show = useCallback(() => {
    const node = element.current;
    if (node !== null && node.value !== textRef.current) {
      node.value = textRef.current;
    }
  }, [element]);

  useLayoutEffect(show);

  return useCallback((node: TextElement | null) => {
    element.current = node;
    show();
  }, [element, show]);
}

/**
 * A masked password input field rendered via React, drawn by the part `TextInput` of type
 * `password`.
 *
 * Typing updates the local value immediately while the server `valueChanged` is debounced and
 * flushed on blur. state.debounceMs names the span the value is held back, defaulting to
 * VALUE_DEBOUNCE_MS. With state.commitEdits each finished edit - leaving the field or pressing
 * Enter after a change - sends a 'commit' command once; with state.submitOnEnter Enter sends a
 * 'submit' command carrying the password. The typing behaviour is that of useTLTypingField.
 *
 * The text of the input is written to the element and never given to the part as its `value`: React
 * copies the value of a controlled input into the HTML attribute `value`, where the password would
 * be readable in the markup of the page (see useUnmarkedText).
 *
 * A password is emptied by deleting what is typed. state.clearable adds the ClearButton inside the
 * box, shown only while the input holds something (see offersClearOnRequest); it sends the empty
 * value at once instead of after the debounce and hands the focus back to the input.
 *
 * With state.concealed the field holds a password the client does not know: the input shows the
 * mask in its place. Focusing the input empties it, so that a new password is entered as a whole;
 * leaving it without typing drops the empty text instead of sending it and shows the mask again,
 * which keeps the password. While the mask is shown, a field that is not mandatory offers the
 * ClearButton, which removes the password. Text the user has typed stays shown until the edit
 * mode ends, also when the server sends the state anew, which never holds it.
 *
 * The state of the value is the validation of the box (see validationOf), a mandatory field a
 * required box, and the message of an error the tooltip of the input. A read-only field shows a
 * mask in place of a password that is set and nothing for an empty one (part `FieldValue`); a
 * disabled field renders the input as an inactive one (see showsValueOnly). A hidden field renders
 * nothing.
 */
const TLPasswordInput: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState<Partial<PasswordInputStateJson>>();
  const inputId = fieldInputId(controlId);
  const labelProps = useFieldLabelProps(controlId, inputId);
  const offersReset = useFieldOffersReset(controlId);
  const { text, setText, commit, revert, onBlur, onKeyDown } = useTLTypingField();
  const TextInput = usePart('TextInput');
  const FieldValue = usePart('FieldValue');
  const inputRef = useRef<TextElement | null>(null);

  // Whether the field conceals its password: the server never sends it, only whether one is set.
  const concealing = state.concealed !== undefined;
  // Whether the user has focused the input of a concealed password to enter a new one.
  const [entering, setEntering] = useState(false);
  // What the user has typed into a concealing field in this edit, `null` for nothing. The state of
  // the server never holds it, so it is kept here: a state sent anew - by a table loading its rows
  // again, for instance - must not take it from the input.
  const [typed, setTyped] = useState<string | null>(null);
  const editable = state.editable !== false;
  useEffect(() => {
    if (!editable) {
      setTyped(null);
    }
  }, [editable]);

  const shown = typed !== null ? typed : text;
  const masked = state.concealed === true && !entering && shown === '';
  const showText = useUnmarkedText(masked ? MASK : shown, inputRef);

  const handleChange = useCallback((t: string) => {
    if (concealing) {
      setTyped(t);
    }
    setText(t);
  }, [concealing, setText]);

  const handleClear = useCallback(async () => {
    setTyped(null);
    setText('');
    // The gesture is the whole edit, so it is reported at once rather than after the debounce.
    await commit();
    inputRef.current?.focus();
  }, [setText, commit]);

  const handleFocus = useCallback(() => {
    if (masked) {
      setEntering(true);
    }
  }, [masked]);

  const handleBlur = useCallback(async () => {
    const enteredNothing = entering && shown === '';
    setEntering(false);
    if (enteredNothing) {
      // Leaving the emptied mask is no removal of the password.
      setTyped(null);
      revert();
      return;
    }
    await onBlur();
  }, [entering, shown, revert, onBlur]);

  if (state.hidden === true) {
    return null;
  }
  if (showsValueOnly(state)) {
    const set = state.concealed === true || shown !== '';
    return <FieldValue id={controlId} className={rootClassName(state) || undefined} text={set ? MASK : ''} />;
  }

  const disabled = state.disabled === true;
  const offersClear = masked
    ? !disabled && state.mandatory !== true && !offersReset
    : offersClearOnRequest(state, shown !== '', offersReset);

  return (
    <span id={controlId}>
      <TextInput
        id={inputId}
        ref={showText}
        {...labelProps}
        type="password"
        placeholder={state.placeholder}
        disabled={disabled}
        required={state.mandatory === true}
        validation={validationOf(state)}
        tooltip={state.hasError === true ? state.errorMessage : undefined}
        className={rootClassName(state) || undefined}
        action={offersClear ? <ClearButton onClick={handleClear} /> : undefined}
        onChange={handleChange}
        onFocus={handleFocus}
        onBlur={handleBlur}
        onKeyDown={onKeyDown}
      />
    </span>
  );
};

export default TLPasswordInput;
