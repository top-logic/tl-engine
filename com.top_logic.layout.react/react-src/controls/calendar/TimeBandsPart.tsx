import { React, prefersReducedMotion, startPointerDrag } from 'tl-react-bridge';
import type { HourCycle, TimeBandsPartProps, TimeOfDay } from 'tl-react-bridge';

const { useEffect, useId, useLayoutEffect, useMemo, useRef, useState } = React;

/** The number of hours in a half of the day. */
const HALF_DAY = 12;

/** How long (ms) a band stands still before where it stands counts as the choice of the user. */
export const SETTLE_MS = 150;

/** Tolerance (px) against sub-pixel rounding when comparing scroll positions. */
const EPSILON = 1;

/** How many entries the tape of an endless band has at least: its numbers, repeated. */
const TAPE = 120;

/** How many entries of the tape of an endless band stay beyond the middle while the user moves it. */
const EDGE = 3;

/** What a band offers, from top to bottom, and how an entry of it stands for a part of a time. */
interface TimeUnit {
  /** The texts of the entries. */
  entries: readonly string[];

  /** How many entries PageUp and PageDown move by. */
  page: number;

  /** Whether the last entry is followed by the first one again, without an end. */
  cyclic: boolean;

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
    entries: numbers(2 * HALF_DAY), page: 6, cyclic: true,
    read: time => time.hours,
    write: (time, index) => ({ ...time, hours: index }),
  },
  h12: {
    entries: Array.from({ length: HALF_DAY }, (_, index) => String(index || HALF_DAY)), page: 3, cyclic: true,
    read: time => time.hours % HALF_DAY,
    write: (time, index) => ({ ...time, hours: time.hours - time.hours % HALF_DAY + index }),
  },
};

const MINUTES: TimeUnit = {
  entries: numbers(60), page: 10, cyclic: true,
  read: time => time.minutes,
  write: (time, index) => ({ ...time, minutes: index }),
};

const SECONDS: TimeUnit = {
  entries: numbers(60), page: 10, cyclic: true,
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
    entries: [periodName(locale, 0), periodName(locale, HALF_DAY)], page: 1, cyclic: false,
    read: time => (time.hours < HALF_DAY ? 0 : 1),
    write: (time, index) => ({ ...time, hours: time.hours % HALF_DAY + index * HALF_DAY }),
  };
}

/** The given number within `0` and the given count, counted around. */
function around(index: number, count: number): number {
  return ((index % count) + count) % count;
}

/** The entries of the tape of the given band, the entries of the unit first, then their repetitions. */
function tapeOf(band: HTMLElement): HTMLElement[] {
  return Array.from(band.children) as HTMLElement[];
}

/**
 * One band: a list box of one tab stop, scrolled so that one entry stands in its middle.
 *
 * <p>The wheel, a drag and the arrows move the band without reporting the entries passing by. Once it
 * stands still for {@link SETTLE_MS}, it comes to rest on the entry nearest to the middle, and that
 * is the choice. A click, Space and Enter choose at once; leaving the band or closing it chooses the
 * entry it is moving to.</p>
 *
 * <p>The band of a {@link TimeUnit.cyclic cyclic} unit has no end: its tape repeats the entries of the
 * unit, and is turned on whenever the middle comes near an end of it - the entries taken from one end
 * are laid to the other one (CSS `order`), and the band is scrolled back by as much, which shows
 * nothing. The entries of the unit themselves are the options of the list box; their repetitions are
 * hidden from assistive technology.</p>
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
  const size = unit.entries.length;
  const cyclic = unit.cyclic;

  // The length of the tape, and the place on it an endless band rests at.
  const length = cyclic ? Math.ceil(TAPE / size) * size : size;
  const middle = Math.floor(length / 2);

  // The entry of the tape that lies at its top.
  const first = useRef(0);

  // The entry of the tape in the middle, or the one the band moves to by itself.
  const [shown, setShown] = useState(target);
  // The entry of the unit in the middle, or the one the band moves to by itself.
  const currentRef = useRef(target);

  /** The entry of the tape at the given place, counted from the top. */
  const entryAt = (place: number) => (cyclic ? around(first.current + place, length) : Math.min(Math.max(place, 0), size - 1));

  /** Takes the entry at the given place of the tape as the one in the middle. */
  const show = (place: number) => {
    const entry = entryAt(place);
    currentRef.current = entry % size;
    setShown(entry);
  };

  /** The height of an entry, `0` without a layout. */
  const entryHeight = (band: HTMLElement) => {
    const tape = tapeOf(band);
    return tape.length < 2 ? 0
      : (tape[around(first.current - 1, tape.length)].offsetTop - tape[first.current].offsetTop) / (tape.length - 1);
  };

  /** Lays the entries of the tape below each other, starting with the first one. */
  const arrange = (band: HTMLElement) => {
    tapeOf(band).forEach((entry, index) => {
      entry.style.order = String(around(index - first.current, length));
    });
  };

  /** Lays the given number of entries from the top of the tape to its bottom, showing nothing of it. */
  const turn = (band: HTMLElement, entries: number) => {
    if (!cyclic || entries === 0) {
      return;
    }
    const height = entryHeight(band);
    first.current = around(first.current + entries, length);
    arrange(band);
    band.scrollTop -= entries * height;
    if (goalTop.current !== null) {
      goalTop.current -= entries * height;
    }
  };

  /** Turns the tape of a band the user moves, before its middle reaches an end. */
  const keepInside = (band: HTMLElement, height: number) => {
    const place = Math.round(band.scrollTop / height);
    if (place < EDGE || place > length - 1 - EDGE) {
      turn(band, place - middle);
    }
  };

  // Whether a finger moves the band: only then the browser itself lets it come to rest on an entry.
  const [touched, setTouched] = useState(false);

  // The entry the band moves to by itself, `null` while the user moves it freely.
  const goal = useRef<number | null>(null);
  // How far the band is scrolled once it has arrived there, `null` while the user moves it freely.
  const goalTop = useRef<number | null>(null);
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
    goalTop.current = null;
    setTouched(false);
    const band = bandRef.current;
    if (free) {
      // A movement that is not the user's, e.g. by another size of the page, leaves the choice as it is.
      moveTo(choosing.current ? currentRef.current : target, true);
    } else if (band !== null) {
      // Arrived: the tape is as long to both sides again.
      const height = entryHeight(band);
      if (height > 0) {
        turn(band, Math.round(band.scrollTop / height) - middle);
      }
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

  /**
   * Brings the given entry of the unit to the middle.
   *
   * @param direction Which way an endless band takes: down the tape (positive), up (negative), or
   *        the shorter one (`0`).
   */
  const moveTo = (index: number, smooth: boolean, direction = 0) => {
    goal.current = index;
    settleSoon();
    const band = bandRef.current;
    const height = band === null ? 0 : entryHeight(band);
    if (band === null || height === 0 || !smooth) {
      // Placed without a way to go: the entry itself, in the middle of its tape.
      first.current = cyclic ? around(index - middle, length) : 0;
      currentRef.current = index;
      setShown(index);
      goalTop.current = null;
      if (band !== null) {
        arrange(band);
        band.scrollTop = (cyclic ? middle : index) * entryHeight(band);
      }
      return;
    }
    let place = index;
    if (cyclic) {
      const from = band.scrollTop / height;
      const near = Math.round(from);
      // The shorter way, unless it leads more than a step against the asked direction.
      let way = around(index - entryAt(near), size);
      if (way > size / 2) {
        way -= size;
      }
      if (direction > 0 && way < -1) {
        way += size;
      } else if (direction < 0 && way > 1) {
        way -= size;
      }
      // The way lies in the middle of the tape.
      const ahead = Math.round((from + near + way) / 2) - middle;
      turn(band, ahead);
      place = near + way - ahead;
    }
    show(place);
    const top = place * height;
    goalTop.current = top;
    if (Math.abs(band.scrollTop - top) <= EPSILON) {
      return;
    }
    if (!prefersReducedMotion() && typeof band.scrollTo === 'function') {
      band.scrollTo({ top, behavior: 'smooth' });
    } else {
      band.scrollTop = top;
    }
  };

  /**
   * Puts a band that is on its way to an entry there at once.
   *
   * <p>Whatever moves the band on starts from the entry it was sent to, not from where it happens to
   * be: a quick row of steps neither falls behind, each one starting the movement anew, nor loses the
   * steps not yet shown.</p>
   */
  const arrive = () => {
    const band = bandRef.current;
    if (band !== null && goal.current !== null && goalTop.current !== null) {
      band.scrollTop = goalTop.current;
    }
  };

  /** Moves the band on to the given entry, which is the choice once the band stands still. */
  const goTo = (index: number, direction = 0) => {
    if (index !== currentRef.current) {
      choosing.current = true;
      arrive();
      moveTo(index, true, direction);
    }
  };

  /** Moves the band on by the given number of entries; an endless one goes around. */
  const stepBy = (entries: number) => {
    const next = currentRef.current + entries;
    goTo(cyclic ? around(next, size) : Math.min(Math.max(next, 0), size - 1), Math.sign(entries));
  };

  const choose = (index: number) => {
    choosing.current = false;
    moveTo(index, true);
    report(index);
  };

  /** Lets the user move the band freely. */
  const release = () => {
    goal.current = null;
    goalTop.current = null;
    choosing.current = true;
  };

  /** Moves the band along with the user by the given distance (px). */
  const scrollBy = (band: HTMLElement, distance: number) => {
    release();
    band.scrollTop += distance;
    const height = entryHeight(band);
    if (cyclic && height > 0) {
      keepInside(band, height);
    }
  };

  // A chosen entry from outside moves the band; one the band itself has reported is in the middle.
  const placed = useRef<TimeUnit | null>(null);
  useLayoutEffect(() => {
    const own = reported.current === target && placed.current === unit;
    reported.current = null;
    if (!own) {
      choosing.current = false;
      moveTo(target, placed.current === unit);
    }
    placed.current = unit;
  }, [target, unit]);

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
      if (cyclic) {
        keepInside(band, height);
      }
      show(Math.round(band.scrollTop / height));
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
      stepBy(Math.sign(event.deltaY));
    } else {
      arrive();
      scrollBy(band, event.deltaY);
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
    goalTop.current = null;
    clearTimeout(timer.current);
    setTouched(true);
  };
  const handleTouchEnd = () => {
    held.current = false;
    settleSoon();
  };

  /** The entry of the tape the given element belongs to, `null` for the band itself. */
  const entryOf = (element: EventTarget): HTMLElement | null => {
    let entry = element as HTMLElement | null;
    while (entry !== null && entry.parentElement !== bandRef.current) {
      entry = entry.parentElement;
    }
    return entry;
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
    let last = event.clientY;
    const end = () => {
      held.current = false;
      settleSoon();
    };
    startPointerDrag(event, {
      // The click of a press without a drag goes to the element capturing the pointer.
      captureOn: entryOf(event.target) ?? band,
      cursor: 'grabbing',
      onMove: move => {
        if (!dragged.current && Math.abs(move.clientY - last) < entryHeight(band) / 2) {
          return;
        }
        dragged.current = true;
        held.current = true;
        scrollBy(band, last - move.clientY);
        last = move.clientY;
      },
      onEnd: end,
      onCancel: end,
    });
  };

  const handleClick = (event: React.MouseEvent) => {
    const entry = entryOf(event.target);
    if (bandRef.current === null || entry === null || dragged.current) {
      return;
    }
    choose(tapeOf(bandRef.current).indexOf(entry) % size);
  };

  const handleKeyDown = (event: React.KeyboardEvent) => {
    if (event.altKey || event.ctrlKey || event.metaKey) {
      return;
    }
    switch (event.key) {
      case 'ArrowUp': stepBy(-1); break;
      case 'ArrowDown': stepBy(1); break;
      case 'PageUp': stepBy(-unit.page); break;
      case 'PageDown': stepBy(unit.page); break;
      case 'Home': goTo(0); break;
      case 'End': goTo(size - 1); break;
      case ' ': choose(currentRef.current); break;
      // Not handled here alone: around the band, Enter may finish the edit.
      case 'Enter': choose(currentRef.current); return;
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
      aria-activedescendant={entryId(shown % size)}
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
      {Array.from({ length }, (_, entry) => {
        const index = entry % size;
        // The entries of the unit are the options; what repeats them only fills the tape.
        const option = entry < size
          ? { id: entryId(index), role: 'option', 'aria-selected': index === chosen }
          : { 'aria-hidden': true };
        return (
          <div
            key={entry}
            className={'tl-time-bands__entry ' + (entry === shown && chosen !== null ? 'tl-type-body-strong' : 'tl-type-body')}
            data-tl-state={entry === shown ? 'current cursor' : undefined}
            {...option}
          >
            {unit.entries[index]}
          </div>
        );
      })}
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
