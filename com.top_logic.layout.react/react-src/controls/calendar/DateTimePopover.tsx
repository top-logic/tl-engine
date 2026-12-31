import { React, useI18N, usePart, isCompositionKey } from 'tl-react-bridge';
import type { HourCycle, MonthGridPartProps, TimeBandsPartProps, TimeOfDay } from 'tl-react-bridge';
import { PickerPopover } from '../picker/PickerPopover';
import { startOfMonth } from './days';
import { hasDay, hasTime, writeDay, writeDayTime, writeTime } from './isoPointInTime';
import type { PointInTime, PointInTimeKind } from './isoPointInTime';
import { toBrowserDay } from './wallTime';

const { useEffect, useLayoutEffect, useRef, useState } = React;

const I18N_KEYS = {
  'js.datePicker.previousMonth': 'Previous month',
  'js.datePicker.nextMonth': 'Next month',
  'js.datePicker.time': 'Time',
  'js.datePicker.hours': 'Hours',
  'js.datePicker.minutes': 'Minutes',
  'js.datePicker.seconds': 'Seconds',
  'js.datePicker.period': 'AM/PM',
  'js.datePicker.cancel': 'Cancel',
  'js.datePicker.apply': 'Apply',
};

/** The time of day a clock on the wall shows, see wallClock. */
function timeOfDay(wall: number): TimeOfDay {
  const date = new Date(wall);
  return { hours: date.getUTCHours(), minutes: date.getUTCMinutes(), seconds: date.getUTCSeconds() };
}

/**
 * The day that takes the focus when the popover opens: the selected one, else today. A popover
 * without days gives the focus to its first band.
 */
function initialFocus(root: HTMLElement): HTMLElement | null {
  return root.querySelector<HTMLElement>('button[aria-pressed="true"]')
    ?? root.querySelector<HTMLElement>('button[aria-current="date"]')
    ?? root.querySelector<HTMLElement>('[role="listbox"]');
}

export interface DateTimePopoverProps {
  /** The input the popover hangs under and which gets the focus when it closes. */
  anchorRef: React.RefObject<HTMLElement | null>;

  /** The accessible name of the popover. */
  label: string;

  /** What the field edits: decides whether the popover has days, a time of day, or both. */
  kind: PointInTimeKind;

  /** The value of the field, `null` for none. */
  value: PointInTime | null;

  /** Whether the seconds of the time of day are edited. */
  seconds: boolean;

  hourCycle: HourCycle;

  /** What a clock shows now in the time zone the field edits in, see wallClock. */
  clock: () => number;

  /** The language of the names, as a language tag. */
  locale: string;

  /** The day each week starts with, from 0 (Sunday) to 6 (Saturday). */
  firstDayOfWeek: number;

  /** Called once with the ISO form of the choice the user has made, before {@link onClose}; not for a cancelled one. */
  onPick: (iso: string) => void;

  onClose: () => void;
}

/**
 * The popover of a field for a date, a time of day or both: the days of a month (part `MonthGrid`)
 * above the bands of the time (part `TimeBands`), each where the field edits it.
 *
 * <p>Where only a day is chosen, the click on it is the whole choice: it is reported and the popover
 * closes. With a time of day, the popover holds the choice and reports it when the user applies it: by
 * the button at its foot, by Enter in a band of the time, or by a press outside. The other button and
 * Escape drop it, also what a band still moves to.</p>
 *
 * <p>Without a value the bands stand at the time the popover was opened. That is a mere display: a
 * press outside reports nothing until something is chosen. A chosen day takes the time shown, a chosen
 * time without a day is one of today, and the button and Enter apply what is shown even if nothing has
 * been chosen.</p>
 */
export const DateTimePopover: React.FC<DateTimePopoverProps> = ({
  anchorRef, label, kind, value, seconds, hourCycle, clock, locale, firstDayOfWeek, onPick, onClose,
}) => {
  const i18n = useI18N(I18N_KEYS);
  const [opened] = useState(clock);
  const today = toBrowserDay(opened);

  // The choice not applied yet. Also in a ref: a band taken away while it moves reports only then.
  const [choice, setChoice] = useState<PointInTime | null>(null);
  const choiceRef = useRef<PointInTime | null>(null);
  const choose = (chosen: PointInTime) => {
    choiceRef.current = chosen;
    setChoice(chosen);
  };

  const day = (choice ?? value)?.day ?? null;
  const time = (choice ?? value)?.time ?? null;

  const [month, setMonth] = useState(() => startOfMonth(day ?? today));
  useEffect(() => {
    if (day !== null) {
      setMonth(startOfMonth(day));
    }
  }, [day]);

  const pickDay = (picked: number) => {
    if (hasTime(kind)) {
      choose({ day: picked, time: time ?? timeOfDay(opened) });
    } else {
      onPick(writeDay(picked));
      onClose();
    }
  };

  const pickTime = (picked: TimeOfDay) =>
    choose({ day: hasDay(kind) ? day ?? today : null, time: picked });

  // Applying first takes the bands away: one still moving then reports the entry it is moving to.
  const [applying, setApplying] = useState<'shown' | 'chosen' | null>(null);
  useLayoutEffect(() => {
    if (applying === null) {
      return;
    }
    const applied = choiceRef.current ?? (applying === 'shown' ? value ?? { day: null, time: null } : null);
    if (applied !== null) {
      const appliedTime = applied.time ?? timeOfDay(opened);
      onPick(hasDay(kind)
        ? writeDayTime(applied.day ?? today, appliedTime, seconds)
        : writeTime(appliedTime, seconds));
    }
    onClose();
  }, [applying]);

  const handleKeyDown = (event: React.KeyboardEvent) => {
    // Enter on a button of the time presses that button.
    if (event.key === 'Enter' && !(event.target instanceof HTMLButtonElement) && !isCompositionKey(event.nativeEvent)) {
      // Not the default button of a dialog around the field.
      event.preventDefault();
      setApplying('shown');
    }
  };

  const days = hasDay(kind) && (
    <DayPart
      month={month}
      locale={locale}
      firstDayOfWeek={firstDayOfWeek}
      today={today}
      selectedDay={day}
      onSelectDay={pickDay}
      onShowMonth={setMonth}
      previousLabel={i18n['js.datePicker.previousMonth']}
      nextLabel={i18n['js.datePicker.nextMonth']}
    />
  );

  if (!hasTime(kind)) {
    return (
      <PickerPopover anchorRef={anchorRef} label={label} initialFocus={initialFocus} onClose={onClose}>
        {days}
      </PickerPopover>
    );
  }

  return (
    <PickerPopover
      anchorRef={anchorRef}
      label={label}
      initialFocus={initialFocus}
      onClose={onClose}
      onPressOutside={() => setApplying('chosen')}
    >
      <div className="tl-picker__scroll tl-stack tl-stack--column tl-stack--gap-compact">
        {days}
        {applying === null && (
          <div onKeyDown={handleKeyDown}>
            <TimePart
              value={time}
              start={timeOfDay(opened)}
              seconds={seconds}
              hourCycle={hourCycle}
              locale={locale}
              labels={{
                time: i18n['js.datePicker.time'],
                hours: i18n['js.datePicker.hours'],
                minutes: i18n['js.datePicker.minutes'],
                seconds: i18n['js.datePicker.seconds'],
                period: i18n['js.datePicker.period'],
              }}
              onChange={pickTime}
            />
          </div>
        )}
      </div>
      <Actions
        cancelLabel={i18n['js.datePicker.cancel']}
        applyLabel={i18n['js.datePicker.apply']}
        onCancel={onClose}
        onApply={() => setApplying('shown')}
      />
    </PickerPopover>
  );
};

/** The buttons at the foot of the popover, drawn by the part `Button`. */
const Actions: React.FC<{
  cancelLabel: string;
  applyLabel: string;
  onCancel: () => void;
  onApply: () => void;
}> = ({ cancelLabel, applyLabel, onCancel, onApply }) => {
  const Button = usePart('Button');
  return (
    <div className="tl-button-bar tl-picker__actions">
      <Button label={cancelLabel} display="label-only" appearance="secondary" onClick={onCancel} />
      <Button label={applyLabel} display="label-only" appearance="primary" onClick={onApply} />
    </div>
  );
};

/** The part `MonthGrid`, looked up only for a field editing a day. */
const DayPart: React.FC<MonthGridPartProps> = props => {
  const MonthGrid = usePart('MonthGrid');
  return <MonthGrid {...props} />;
};

/** The part `TimeBands`, looked up only for a field editing a time of day. */
const TimePart: React.FC<TimeBandsPartProps> = props => {
  const TimeBands = usePart('TimeBands');
  return <TimeBands {...props} />;
};
