import { React, prefersReducedMotion, startPointerDrag } from 'tl-react-bridge';
import type { HourCycle, TimeBandsPartProps, TimeOfDay } from 'tl-react-bridge';

const { useEffect, useId, useLayoutEffect, useMemo, useRef, useState } = React;

/** The number of hours in a half of the day. */
const HALF_DAY = 12;

/** How long (ms) a band stands still before where it stands counts as the choice of the user. */
export const SETTLE_MS = 150;

/** Tolerance (px) against sub-pixel rounding when comparing scroll positions. */
const EPSILON = 1;

/** What a band offers, from top to bottom, and how an entry of it stands for a part of a time. */
interface TimeUnit {
  /** The texts of the entries. */
  entries: readonly string[];

  /** How many entries PageUp and PageDown move by. */
  page: number;

  /** The position of the entry of the given time. */
  read(time: TimeOfDay): number;

  /** The given time with the entry at the given position in place of its own. */
  write(time: TimeOfDay, index: number): TimeOfDay;
}

/** The numbers from 0 up to the given count, with two digits each. */
function numbers(count: number): string[] {
  return Array.from({ length: count }, (_, number) => String(number).padStart(2, '0'));
}

/** The hours as the given clock counts them; on the 12-hour clock those of the half of the day the time is in, 12 first. */
const HOURS: Record<HourCycle, TimeUnit> = {
  h23: {
    entries: numbers(2 * HALF_DAY), page: 6,
    read: time => time.hours,
    write: (time, index) => ({ ...time, hours: index }),
  },
  h12: {
    entries: Array.from({ length: HALF_DAY }, (_, index) => String(index || HALF_DAY)), page: 3,
    read: time => time.hours % HALF_DAY,
    write: (time, index) => ({ ...time, hours: time.hours - time.hours % HALF_DAY + index }),
  },
};

const MINUTES: TimeUnit = {
  entries: numbers(60), page: 10,
  read: time => time.minutes,
  write: (time, index) => ({ ...time, minutes: index }),
};

const SECONDS: TimeUnit = {
  entries: numbers(60), page: 10,
  read: time => time.seconds,
  write: (time, index) => ({ ...time, seconds: index }),
};

/** The name of the half of the day the given hour is in, e.g. "AM", in the given language. */
function periodName(locale: string, hour: number): string {
  return new Intl.DateTimeFormat(locale, { hour: 'numeric', hourCycle: 'h12' })
    .formatToParts(new Date(2023, 0, 1, hour))
    .find(part => part.type === 'dayPeriod')?.value ?? (hour < HALF_DAY ? 'AM' : 'PM');
}

/** The two halves of the day, named in the given language. */
function periodUnit(locale: string): TimeUnit {
  return {
    entries: [periodName(locale, 0), periodName(locale, HALF_DAY)], page: 1,
    read: time => (time.hours < HALF_DAY ? 0 : 1),
    write: (time, index) => ({ ...time, hours: time.hours % HALF_DAY + index * HALF_DAY }),
  };
}

/** The entries of the given band, from top to bottom. */
function entriesOf(band: HTMLElement): HTMLElement[] {
  return Array.from(band.querySelectorAll<HTMLElement>('[role="option"]'));
}

/** The height of an entry of the given band, `0` without a layout. */
function entryHeight(band: HTMLElement): number {
  const entries = entriesOf(band);
  return entries.length < 2 ? 0 : (entries[entries.length - 1].offsetTop - entries[0].offsetTop) / (entries.length - 1);
}

/**
 * One band: a list box of one tab stop, scrolled so that one entry stands in its middle.
 *
 * <p>The wheel, a drag and the arrows move the band without reporting the entries passing by. Once it
 * stands still for {@link SETTLE_MS}, it comes to rest on the entry nearest to the middle, and that
 * is the choice. A click, Space and Enter choose at once; leaving the band or closing it chooses the
 * entry it is moving to.</p>
 */
const Band: React.FC<{
  label: string;
  unit: TimeUnit;

  /** The position of the chosen entry, `null` for none. */
  chosen: number | null;

  /** The position of the entry in the middle while none is chosen. */
  start: number;

  onChoose: (index: number) => void;
}> = ({ label, unit, chosen, start, onChoose }) => {
  const id = useId();
  const bandRef = useRef<HTMLDivElement>(null);
  const target = chosen ?? start;

  // The entry in the middle, or the one the band moves to by itself.
  const [current, setCurrent] = useState(target);
  const currentRef = useRef(target);
  const show = (index: number) => {
    currentRef.current = index;
    setCurrent(index);
  };

  // Whether a finger moves the band: only then the browser itself lets it come to rest on an entry.
  const [touched, setTouched] = useState(false);

  // The entry the band moves to by itself, `null` while the user moves it freely.
  const goal = useRef<number | null>(null);
  // Whether the entry the band comes to rest on is a choice of the user.
  const choosing = useRef(false);
  // Whether the user holds the band: it does not come to rest meanwhile.
  const held = useRef(false);
  const timer = useRef<ReturnType<typeof setTimeout> | undefined>(undefined);
  // The choice reported last, which comes back as the chosen entry.
  const reported = useRef<number | null>(null);

  const report = (index: number) => {
    if (index !== chosen) {
      reported.current = index;
      onChoose(index);
    }
  };

  const settle = () => {
    clearTimeout(timer.current);
    const free = goal.current === null;
    goal.current = null;
    setTouched(false);
    if (free) {
      // A movement that is not the user's, e.g. by another size of the page, leaves the choice as it is.
      moveTo(choosing.current ? currentRef.current : target, true);
    }
    if (choosing.current) {
      choosing.current = false;
      report(currentRef.current);
    }
  };
  const settleRef = useRef(settle);
  useLayoutEffect(() => {
    settleRef.current = settle;
  });

  const settleSoon = () => {
    clearTimeout(timer.current);
    if (!held.current) {
      timer.current = setTimeout(() => settleRef.current(), SETTLE_MS);
    }
  };

  const moveTo = (index: number, smooth: boolean) => {
    goal.current = index;
    show(index);
    settleSoon();
    const band = bandRef.current;
    if (band === null) {
      return;
    }
    const top = index * entryHeight(band);
    if (Math.abs(band.scrollTop - top) <= EPSILON) {
      return;
    }
    if (smooth && !prefersReducedMotion() && typeof band.scrollTo === 'function') {
      band.scrollTo({ top, behavior: 'smooth' });
    } else {
      band.scrollTop = top;
    }
  };

  /** Moves the band on to the given entry, which is the choice once the band stands still. */
  const stepTo = (index: number) => {
    const next = Math.min(Math.max(index, 0), unit.entries.length - 1);
    if (next !== currentRef.current) {
      choosing.current = true;
      moveTo(next, true);
    }
  };

  const choose = (index: number) => {
    choosing.current = false;
    moveTo(index, true);
    report(index);
  };

  /** Lets the user move the band freely. */
  const release = () => {
    goal.current = null;
    choosing.current = true;
  };

  // A chosen entry from outside moves the band; one the band itself has reported is in the middle.
  const placed = useRef(false);
  useLayoutEffect(() => {
    const own = reported.current === target;
    reported.current = null;
    if (!own) {
      choosing.current = false;
      moveTo(target, placed.current);
    }
    placed.current = true;
  }, [target]);

  // A band closed while it moves has been moved by the user all the same.
  useLayoutEffect(() => () => {
    clearTimeout(timer.current);
    if (choosing.current) {
      settleRef.current();
      clearTimeout(timer.current);
    }
  }, []);

  const handleScroll = () => {
    const band = bandRef.current;
    const height = band === null ? 0 : entryHeight(band);
    if (band !== null && height > 0 && goal.current === null) {
      show(Math.min(Math.max(Math.round(band.scrollTop / height), 0), unit.entries.length - 1));
      // The scrolling that goes on after the finger has left belongs to the same choice.
      choosing.current = choosing.current || held.current;
    }
    settleSoon();
  };

  // Not a handler of React, which cannot keep the popover and the page from scrolling along.
  const handleWheel = (event: WheelEvent) => {
    const band = bandRef.current;
    if (band === null || event.ctrlKey || Math.abs(event.deltaX) >= Math.abs(event.deltaY)) {
      return;
    }
    event.preventDefault();
    const height = entryHeight(band);
    if (event.deltaMode !== WheelEvent.DOM_DELTA_PIXEL || Math.abs(event.deltaY) >= height) {
      // A notch of a wheel is one entry, however far the browser would scroll for it.
      stepTo(currentRef.current + Math.sign(event.deltaY));
    } else {
      release();
      band.scrollTop += event.deltaY;
      settleSoon();
    }
  };
  const wheelRef = useRef(handleWheel);
  useLayoutEffect(() => {
    wheelRef.current = handleWheel;
  });
  useEffect(() => {
    const band = bandRef.current;
    const onWheel = (event: WheelEvent) => wheelRef.current(event);
    band?.addEventListener('wheel', onWheel, { passive: false });
    return () => band?.removeEventListener('wheel', onWheel);
  }, []);

  const handleTouchStart = () => {
    held.current = true;
    goal.current = null;
    clearTimeout(timer.current);
    setTouched(true);
  };
  const handleTouchEnd = () => {
    held.current = false;
    settleSoon();
  };

  // The click ending a drag is no choice of the entry under the pointer.
  const dragged = useRef(false);

  const handlePointerDown = (event: React.PointerEvent) => {
    dragged.current = false;
    const band = bandRef.current;
    // A finger scrolls the band by itself.
    if (band === null || event.pointerType !== 'mouse' || event.button !== 0) {
      return;
    }
    const from = event.clientY;
    const top = band.scrollTop;
    const end = () => {
      held.current = false;
      settleSoon();
    };
    startPointerDrag(event, {
      // The click of a press without a drag goes to the element capturing the pointer.
      captureOn: (event.target as HTMLElement).closest<HTMLElement>('[role="option"]') ?? band,
      cursor: 'grabbing',
      onMove: move => {
        if (!dragged.current && Math.abs(move.clientY - from) < entryHeight(band) / 2) {
          return;
        }
        dragged.current = true;
        held.current = true;
        release();
        band.scrollTop = top + from - move.clientY;
      },
      onEnd: end,
      onCancel: end,
    });
  };

  const handleClick = (event: React.MouseEvent) => {
    const entry = (event.target as HTMLElement).closest<HTMLElement>('[role="option"]');
    if (bandRef.current === null || entry === null || dragged.current) {
      return;
    }
    choose(entriesOf(bandRef.current).indexOf(entry));
  };

  const handleKeyDown = (event: React.KeyboardEvent) => {
    if (event.altKey || event.ctrlKey || event.metaKey) {
      return;
    }
    const from = currentRef.current;
    switch (event.key) {
      case 'ArrowUp': stepTo(from - 1); break;
      case 'ArrowDown': stepTo(from + 1); break;
      case 'PageUp': stepTo(from - unit.page); break;
      case 'PageDown': stepTo(from + unit.page); break;
      case 'Home': stepTo(0); break;
      case 'End': stepTo(unit.entries.length - 1); break;
      case ' ': choose(from); break;
      // Not handled here alone: around the band, Enter may finish the edit.
      case 'Enter': choose(from); return;
      default: return;
    }
    event.preventDefault();
  };

  const handleBlur = () => {
    held.current = false;
    if (choosing.current) {
      settle();
    }
  };

  const entryId = (index: number) => `${id}-${index}`;

  return (
    <div
      ref={bandRef}
      className="tl-time-bands__band"
      role="listbox"
      tabIndex={0}
      aria-label={label}
      aria-activedescendant={entryId(current)}
      data-tl-state={touched ? 'touched' : undefined}
      onScroll={handleScroll}
      onTouchStart={handleTouchStart}
      onTouchEnd={handleTouchEnd}
      onTouchCancel={handleTouchEnd}
      onPointerDown={handlePointerDown}
      onClick={handleClick}
      onKeyDown={handleKeyDown}
      onBlur={handleBlur}
    >
      {unit.entries.map((entry, index) => (
        <div
          key={index}
          id={entryId(index)}
          className={'tl-time-bands__entry ' + (index === current && chosen !== null ? 'tl-type-body-strong' : 'tl-type-body')}
          role="option"
          aria-selected={index === chosen}
          data-tl-state={index === current ? 'current cursor' : undefined}
        >
          {entry}
        </div>
      ))}
    </div>
  );
};

/**
 * The TopLogic drawing of the part `TimeBands` ({@link TimeBandsPartProps}): the row of the design
 * system (tl-time-bands) with a band for each number of the time and, on a 12-hour clock, one for the
 * halves of the day.
 */
const TimeBandsPart: React.FC<TimeBandsPartProps> = ({
  value, start, seconds, hourCycle, locale, labels, onChange, className,
}) => {
  const period = useMemo(() => periodUnit(locale), [locale]);

  // The time a choice changes. Two bands may come to rest before the first choice is shown.
  const latest = useRef(value ?? start);
  useLayoutEffect(() => {
    latest.current = value ?? start;
  });

  const band = (label: string, unit: TimeUnit) => (
    <Band
      label={label}
      unit={unit}
      chosen={value === null ? null : unit.read(value)}
      start={unit.read(start)}
      onChoose={index => {
        latest.current = unit.write(latest.current, index);
        onChange(latest.current);
      }}
    />
  );
  const separator = <span className="tl-time-bands__separator tl-type-body" aria-hidden="true">:</span>;

  return (
    <div
      className={className ? 'tl-time-bands ' + className : 'tl-time-bands'}
      role="group"
      aria-label={labels.time}
      data-tl-state={value === null ? 'empty' : undefined}
    >
      {band(labels.hours, HOURS[hourCycle])}
      {separator}
      {band(labels.minutes, MINUTES)}
      {seconds && separator}
      {seconds && band(labels.seconds, SECONDS)}
      {hourCycle === 'h12' && band(labels.period, period)}
    </div>
  );
};

export default TimeBandsPart;
