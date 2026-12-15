import { React, usePart } from 'tl-react-bridge';
import type { HourCycle, TimeFieldsPartProps, TimeOfDay } from 'tl-react-bridge';
import { radioArrowTarget } from '../radioGroupKey';

const { useCallback, useLayoutEffect, useRef, useState } = React;

/** The number of hours in a half of the day. */
const HALF_DAY = 12;

/** The time of day an entry into an empty time starts from. */
const MIDNIGHT: TimeOfDay = { hours: 0, minutes: 0, seconds: 0 };

/** A number as a field shows it: what the user reads and types, and how it stands for a part of a time. */
interface TimeUnit {
  /** The least number the field shows. */
  min: number;

  /** The greatest number the field shows. */
  max: number;

  /** The number of digits the field is filled up to. */
  digits: number;

  /** The number the field shows for the given time. */
  read(time: TimeOfDay): number;

  /** The given time with the number of the field in place of its own. */
  write(time: TimeOfDay, shown: number): TimeOfDay;
}

/** The hours from 0 to 23. */
const HOURS_23: TimeUnit = {
  min: 0, max: 23, digits: 2,
  read: time => time.hours,
  write: (time, shown) => ({ ...time, hours: shown }),
};

/** The hours from 1 to 12 within the half of the day the time is in. */
const HOURS_12: TimeUnit = {
  min: 1, max: HALF_DAY, digits: 1,
  read: time => time.hours % HALF_DAY || HALF_DAY,
  write: (time, shown) => ({ ...time, hours: (isAfternoon(time) ? HALF_DAY : 0) + shown % HALF_DAY }),
};

const MINUTES: TimeUnit = {
  min: 0, max: 59, digits: 2,
  read: time => time.minutes,
  write: (time, shown) => ({ ...time, minutes: shown }),
};

const SECONDS: TimeUnit = {
  min: 0, max: 59, digits: 2,
  read: time => time.seconds,
  write: (time, shown) => ({ ...time, seconds: shown }),
};

/** The hours as the given clock counts them. */
const HOURS: Record<HourCycle, TimeUnit> = { h23: HOURS_23, h12: HOURS_12 };

/** Whether the given time is in the second half of the day. */
function isAfternoon(time: TimeOfDay): boolean {
  return time.hours >= HALF_DAY;
}

/** The number one step up or down, going on at the other end of the range; in an empty field the first in that direction. */
function stepped(unit: TimeUnit, shown: number | null, step: 1 | -1): number {
  if (shown === null) {
    return step > 0 ? unit.min : unit.max;
  }
  const count = unit.max - unit.min + 1;
  return unit.min + (shown - unit.min + step + count) % count;
}

/** The name of the half of the day the given hour is in, e.g. "AM", in the given language. */
function periodName(locale: string, hour: number): string {
  return new Intl.DateTimeFormat(locale, { hour: 'numeric', hourCycle: 'h12' })
    .formatToParts(new Date(2023, 0, 1, hour))
    .find(part => part.type === 'dayPeriod')?.value ?? (hour < HALF_DAY ? 'AM' : 'PM');
}

/**
 * One number of the time: a text box that is a spin button. While its text is being typed it stays
 * as typed; each number that the field can show is reported at once, and leaving the field shows
 * the number of the time again.
 */
const NumberField: React.FC<{
  label: string;
  unit: TimeUnit;
  time: TimeOfDay | null;
  onChange: (time: TimeOfDay) => void;
}> = ({ label, unit, time, onChange }) => {
  const TextInput = usePart('TextInput');
  const inputRef = useRef<HTMLInputElement | HTMLTextAreaElement | null>(null);
  const [typed, setTyped] = useState<string | null>(null);

  const shown = time === null ? null : unit.read(time);
  const text = typed ?? (shown === null ? '' : String(shown).padStart(unit.digits, '0'));

  // The whole number is selected where the next digit is to replace it: after a step by an arrow.
  const selectNext = useRef(false);
  useLayoutEffect(() => {
    if (selectNext.current) {
      selectNext.current = false;
      inputRef.current?.select();
    }
  });

  const report = (number: number) => onChange(unit.write(time ?? MIDNIGHT, number));

  const handleChange = (next: string) => {
    if (!/^\d{0,2}$/.test(next) || Number(next) > unit.max) {
      return;
    }
    setTyped(next);
    if (next !== '' && Number(next) >= unit.min) {
      report(Number(next));
    }
  };

  const handleKeyDown = (event: React.KeyboardEvent) => {
    if (event.key !== 'ArrowUp' && event.key !== 'ArrowDown') {
      return;
    }
    event.preventDefault();
    setTyped(null);
    selectNext.current = true;
    report(stepped(unit, shown, event.key === 'ArrowUp' ? 1 : -1));
  };

  const selectAll = useCallback(() => inputRef.current?.select(), []);

  return (
    // The click is taken after the browser has placed the caret, so that a digit replaces the number.
    <span className="tl-time-fields__field" onClick={selectAll}>
      <TextInput
        ref={inputRef}
        role="spinbutton"
        inputMode="numeric"
        value={text}
        onChange={handleChange}
        onKeyDown={handleKeyDown}
        onFocus={selectAll}
        onBlur={() => setTyped(null)}
        aria-label={label}
        aria-valuemin={unit.min}
        aria-valuemax={unit.max}
        aria-valuenow={shown ?? undefined}
      />
    </span>
  );
};

/** The choice of the half of the day: a radio group of two segments. */
const PeriodChoice: React.FC<{
  label: string;
  locale: string;
  time: TimeOfDay | null;
  onChange: (time: TimeOfDay) => void;
}> = ({ label, locale, time, onChange }) => {
  const segmentRefs = useRef<(HTMLButtonElement | null)[]>([]);
  const chosen = time === null ? -1 : isAfternoon(time) ? 1 : 0;

  const choose = (index: number) => {
    if (index !== chosen) {
      const from = time ?? MIDNIGHT;
      onChange({ ...from, hours: from.hours % HALF_DAY + index * HALF_DAY });
    }
  };

  const onKeyDown = (event: React.KeyboardEvent) => {
    const next = radioArrowTarget(event, chosen, 2);
    if (next !== null) {
      segmentRefs.current[next]?.focus();
      choose(next);
    }
  };

  return (
    <div className="tl-segmented" role="radiogroup" aria-label={label} onKeyDown={onKeyDown}>
      {[0, 1].map(index => (
        <button
          key={index}
          ref={(element) => {
            segmentRefs.current[index] = element;
          }}
          type="button"
          role="radio"
          aria-checked={index === chosen}
          tabIndex={index === Math.max(chosen, 0) ? 0 : -1}
          className="tl-segmented__segment tl-type-label"
          onClick={() => choose(index)}
        >
          <span className="tl-segmented__label">{periodName(locale, index * HALF_DAY)}</span>
        </button>
      ))}
    </div>
  );
};

/**
 * The TopLogic drawing of the part `TimeFields` ({@link TimeFieldsPartProps}): the row of the design
 * system (tl-time-fields) with a text box (part `TextInput`) for each number of the time, and on a
 * 12-hour clock the two halves of the day as a segmented choice (tl-segmented).
 */
const TimeFieldsPart: React.FC<TimeFieldsPartProps> = ({
  value, seconds, hourCycle, locale, labels, onChange, className,
}) => {
  const field = (label: string, unit: TimeUnit) => (
    <NumberField label={label} unit={unit} time={value} onChange={onChange} />
  );
  const separator = <span className="tl-time-fields__separator tl-type-body" aria-hidden="true">:</span>;

  return (
    <div className={className ? 'tl-time-fields ' + className : 'tl-time-fields'} role="group" aria-label={labels.time}>
      {field(labels.hours, HOURS[hourCycle])}
      {separator}
      {field(labels.minutes, MINUTES)}
      {seconds && separator}
      {seconds && field(labels.seconds, SECONDS)}
      {hourCycle === 'h12' && (
        <PeriodChoice label={labels.period} locale={locale} time={value} onChange={onChange} />
      )}
    </div>
  );
};

export default TimeFieldsPart;
