import { React, useI18N, usePart, isCompositionKey } from 'tl-react-bridge';
import type { HourCycle, MonthGridPartProps, TimeBandsPartProps, TimeOfDay } from 'tl-react-bridge';
import { PickerPopover } from '../picker/PickerPopover';
import { startOfDay, startOfMonth } from './days';
import { hasDay, hasTime, writeDay, writeDayTime, writeTime } from './isoPointInTime';
import type { PointInTime, PointInTimeKind } from './isoPointInTime';

const { useEffect, useState } = React;

const I18N_KEYS = {
  'js.datePicker.previousMonth': 'Previous month',
  'js.datePicker.nextMonth': 'Next month',
  'js.datePicker.time': 'Time',
  'js.datePicker.hours': 'Hours',
  'js.datePicker.minutes': 'Minutes',
  'js.datePicker.seconds': 'Seconds',
  'js.datePicker.period': 'AM/PM',
};

/** The time of day a chosen day gets while the field holds none. */
const MIDNIGHT: TimeOfDay = { hours: 0, minutes: 0, seconds: 0 };

/**
 * The time of day the bands stand at while the field holds none: beside the days of a month the one a
 * chosen day gets, otherwise the hour it is now.
 */
function startTime(kind: PointInTimeKind): TimeOfDay {
  return hasDay(kind) ? MIDNIGHT : { ...MIDNIGHT, hours: new Date().getHours() };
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

  /** The language of the names, as a language tag. */
  locale: string;

  /** The day each week starts with, from 0 (Sunday) to 6 (Saturday). */
  firstDayOfWeek: number;

  /** Called with the ISO form of the value after each choice. */
  onPick: (iso: string) => void;

  onClose: () => void;
}

/**
 * The popover of a field for a date, a time of day or both: the days of a month (part `MonthGrid`)
 * above the bands of the time (part `TimeBands`), each where the field edits it.
 *
 * <p>Every choice counts at once. The popover follows the value: it shows the month of the chosen
 * day. A chosen day keeps the time of day of the value and starts at midnight without one, a changed
 * time keeps the day and is one of today without one. The popover closes by itself when nothing is
 * left to choose - after the day, where there is no time of day -, otherwise on Enter in a band of
 * the time; Escape and a press outside close it always (PickerPopover).</p>
 */
export const DateTimePopover: React.FC<DateTimePopoverProps> = ({
  anchorRef, label, kind, value, seconds, hourCycle, locale, firstDayOfWeek, onPick, onClose,
}) => {
  const i18n = useI18N(I18N_KEYS);
  const day = value?.day ?? null;
  const time = value?.time ?? null;
  const now = Date.now();
  const [start] = useState(() => startTime(kind));

  const [month, setMonth] = useState(() => startOfMonth(day ?? now));
  useEffect(() => {
    if (day !== null) {
      setMonth(startOfMonth(day));
    }
  }, [day]);

  const pickDay = (picked: number) => {
    if (hasTime(kind)) {
      onPick(writeDayTime(picked, time ?? MIDNIGHT, seconds));
    } else {
      onPick(writeDay(picked));
      onClose();
    }
  };

  const pickTime = (picked: TimeOfDay) =>
    onPick(hasDay(kind) ? writeDayTime(day ?? startOfDay(now), picked, seconds) : writeTime(picked, seconds));

  const handleKeyDown = (event: React.KeyboardEvent) => {
    // Enter on a button of the time presses that button.
    if (event.key === 'Enter' && !(event.target instanceof HTMLButtonElement) && !isCompositionKey(event.nativeEvent)) {
      // Not the default button of a dialog around the field.
      event.preventDefault();
      onClose();
    }
  };

  return (
    <PickerPopover anchorRef={anchorRef} label={label} initialFocus={initialFocus} onClose={onClose}>
      {hasDay(kind) && (
        <DayPart
          month={month}
          locale={locale}
          firstDayOfWeek={firstDayOfWeek}
          today={now}
          selectedDay={day}
          onSelectDay={pickDay}
          onShowMonth={setMonth}
          previousLabel={i18n['js.datePicker.previousMonth']}
          nextLabel={i18n['js.datePicker.nextMonth']}
        />
      )}
      {hasTime(kind) && (
        <div onKeyDown={handleKeyDown}>
          <TimePart
            value={time}
            start={start}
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
    </PickerPopover>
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
