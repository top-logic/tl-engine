import {
  React, useTLState, useTLTypingField, useI18N, rootClassName, useFieldLabelProps, fieldInputId, usePart,
  usePopupTrigger, ICON_CALENDAR, ICON_CLOCK,
} from 'tl-react-bridge';
import type { TLCellProps, DatePickerStateJson, MenuTriggerPartProps } from 'tl-react-bridge';
import { showsValueOnly, validationOf } from './form/fieldState';
import { ClearButton, offersClearByModel } from './form/ClearButton';
import { DateTimePopover } from './calendar/DateTimePopover';
import { hasDay, readIso } from './calendar/isoPointInTime';
import type { PointInTimeKind } from './calendar/isoPointInTime';

const { useCallback, useEffect, useRef, useState } = React;

const I18N_KEYS = {
  'js.datePicker.chooseDate': 'Choose a date',
  'js.datePicker.chooseTime': 'Choose a time',
  'js.datePicker.chooseDateTime': 'Choose date and time',
};

/** The name of the popover and the button opening it, by what the field edits. */
const CHOOSE_KEYS: Record<PointInTimeKind, keyof typeof I18N_KEYS> = {
  'date': 'js.datePicker.chooseDate',
  'time': 'js.datePicker.chooseTime',
  'datetime-local': 'js.datePicker.chooseDateTime',
};

const trimmed = (text: string) => text.trim();

/** The button opening the popover, drawn by the part `MenuTrigger`, looked up only for a field that has one. */
const PopoverButton: React.FC<MenuTriggerPartProps> = props => {
  const MenuTrigger = usePart('MenuTrigger');
  return <MenuTrigger {...props} />;
};

/**
 * A field for a point in time rendered via React: a text input (part `TextInput`) showing the value
 * in the format of the application, with a button that opens a popover to choose it in
 * (DateTimePopover).
 *
 * Whether a date, a time of day, or both is edited, the server states in `inputType`. The value is
 * held in the ISO form belonging to it; the text of that value is `displayValue`, which the server
 * writes. Typed text goes to the server as typed, which reads it in the format of the field: a text
 * it rejects is the value then and stays in the input with its error.
 *
 * Typed text is held back (the server sets state.sendValueOnBlur) and sent when the field is left or
 * on Enter - with a 'commit' command after it while state.commitEdits is set, as useTLTypingField
 * does for every typed field. A choice in the popover is a finished edit of its own and is sent at
 * once, in the ISO form.
 *
 * The popover is opened by the button - a calendar, or a clock for a time of day - and from the input
 * with Alt+ArrowDown. Opening it finishes the edit of a typed text first and waits for the answer, so
 * that the popover starts from what was typed. The focus returns to the input when the popover closes.
 *
 * A field that is not mandatory offers the ClearButton while it is editable and holds a value (see
 * offersClearByModel): a click sends no value at once and hands the focus back to the input. An empty
 * field shows `state.placeholder`, e.g. the value it inherits.
 *
 * A read-only field shows the text of the value, drawn by the part `FieldValue`; a disabled field
 * renders the input as an inactive one without its buttons (see showsValueOnly).
 */
const TLDatePicker: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState<Partial<DatePickerStateJson>>();
  const inputId = fieldInputId(controlId);
  const labelProps = useFieldLabelProps(controlId, inputId);
  const i18n = useI18N(I18N_KEYS);
  const FieldValue = usePart('FieldValue');
  const TextInput = usePart('TextInput');
  const inputRef = useRef<HTMLInputElement | null>(null);

  const kind: PointInTimeKind = state.inputType ?? 'date';
  const active = !showsValueOnly(state) && state.disabled !== true;

  // The text being typed, until the edit is finished.
  const [typed, setTyped] = useState<string | null>(null);
  const { text: value, setText, commit, onBlur, onKeyDown } =
    useTLTypingField({ emptyValue: null, normalize: trimmed, onRevert: () => setTyped(null) });

  // The choice the server has not answered yet. It stands over the value, which an answer to an
  // earlier choice may set back meanwhile.
  const [picked, setPicked] = useState<{ iso: string } | null>(null);

  // A value in ISO form is shown as the server has written it; any other text is one the user has
  // typed, on its way to the server or rejected by it.
  const shown = typed ?? (readIso(kind, value) !== null ? state.displayValue ?? '' : value);

  // Settled once everything sent so far is answered.
  const sendingRef = useRef<Promise<unknown>>(Promise.resolve());
  const track = useCallback((sending: Promise<void>): Promise<void> => {
    const settled = Promise.allSettled([sendingRef.current, sending]).then(() => undefined);
    sendingRef.current = settled;
    return settled;
  }, []);

  const handleBlur = useCallback(() => {
    setTyped(null);
    return track(onBlur());
  }, [track, onBlur]);

  const [open, setOpen] = useState(false);
  const changeOpen = useCallback((opened: boolean) => {
    if (!opened) {
      setOpen(false);
      return;
    }
    // The popover gives the focus back to where it was: to the input, also if the button opens it.
    inputRef.current?.focus();
    void handleBlur().then(() => setOpen(true));
  }, [handleBlur]);
  const trigger = usePopupTrigger(open, changeOpen, 'dialog');
  const close = useCallback(() => setOpen(false), []);

  useEffect(() => {
    if (!active) {
      setOpen(false);
    }
  }, [active]);

  const handleKeyDown = useCallback((event: React.KeyboardEvent<HTMLInputElement | HTMLTextAreaElement>) => {
    if (event.key === 'ArrowDown' && event.altKey && !event.ctrlKey && !event.shiftKey && !event.metaKey) {
      event.preventDefault();
      changeOpen(true);
      return;
    }
    onKeyDown?.(event);
    if (event.key === 'Enter') {
      setTyped(null);
    }
  }, [changeOpen, onKeyDown]);

  const handleChange = useCallback((text: string) => {
    setTyped(text);
    setText(text);
  }, [setText]);

  const currentIso = picked?.iso ?? value;
  const handlePick = useCallback((iso: string) => {
    if (iso === currentIso) {
      return;
    }
    const choice = { iso };
    setPicked(choice);
    setText(iso);
    void track(commit()).then(() => setPicked(current => (current === choice ? null : current)));
  }, [currentIso, setText, commit, track]);

  const handleClear = useCallback(async () => {
    setTyped(null);
    setText('');
    // The gesture is the whole edit, so it is reported at once rather than when the field is left.
    await track(commit());
    inputRef.current?.focus();
  }, [setText, commit, track]);

  if (showsValueOnly(state)) {
    return <FieldValue id={controlId} className={rootClassName(state) || undefined} text={state.displayValue ?? value} />;
  }

  const chooseLabel = i18n[CHOOSE_KEYS[kind]];
  const action = active
    ? (
      <>
        {offersClearByModel(state, shown !== '') && <ClearButton onClick={handleClear} />}
        <PopoverButton
          label={chooseLabel}
          icon={hasDay(kind) ? ICON_CALENDAR : ICON_CLOCK}
          appearance="ghost"
          small
          {...trigger}
        />
      </>
    )
    : undefined;

  return (
    <span id={controlId}>
      <TextInput
        id={inputId}
        ref={inputRef}
        {...labelProps}
        value={shown}
        placeholder={state.placeholder}
        action={action}
        disabled={state.disabled === true}
        required={state.mandatory === true}
        validation={validationOf(state)}
        tooltip={state.hasError === true ? state.errorMessage : undefined}
        className={rootClassName(state) || undefined}
        onChange={handleChange}
        onBlur={handleBlur}
        onKeyDown={handleKeyDown}
      />
      {open && active && (
        <DateTimePopover
          anchorRef={inputRef}
          label={chooseLabel}
          kind={kind}
          value={readIso(kind, currentIso)}
          seconds={state.precision === 'seconds'}
          hourCycle={state.hourCycle ?? 'h23'}
          locale={state.locale ?? 'en'}
          firstDayOfWeek={state.firstDayOfWeek ?? 0}
          onPick={handlePick}
          onClose={close}
        />
      )}
    </span>
  );
};

export default TLDatePicker;
