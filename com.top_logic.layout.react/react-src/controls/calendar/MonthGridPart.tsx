import { React, ICON_NEXT, ICON_PREVIOUS, stateAttr, usePart } from 'tl-react-bridge';
import type { MonthGridPartProps } from 'tl-react-bridge';
import { useRovingFocus } from '../useRovingFocus';
import { addDays, addMonths, fmt, fullDate, isSameDay, isSameMonth, startOfDay, startOfMonth } from './days';

const { useLayoutEffect, useMemo, useRef } = React;

/** Selects the days of the month, evaluated on their grid. */
const MINI_DAYS = ':scope > .tl-calendar__mini-day';

/** The number of days in a week. */
const WEEK = 7;

/** The number of days shown: six weeks hold every month, wherever its first day lies. */
const DAYS = 6 * WEEK;

/** A Sunday, from which the names of the weekdays are taken. */
const SUNDAY = new Date(2023, 0, 1).getTime();

/**
 * The day a key pressed on the given day leads to although the grid does not show it, `null` where
 * the key moves within the grid or moves nothing.
 */
function dayBeyond(key: string, days: readonly number[], index: number): number | null {
  const step = (by: number) => (index + by < 0 || index + by >= days.length ? addDays(days[index], by) : null);
  switch (key) {
    case 'ArrowLeft': return step(-1);
    case 'ArrowRight': return step(1);
    case 'ArrowUp': return step(-WEEK);
    case 'ArrowDown': return step(WEEK);
    case 'PageUp': return addMonths(days[index], -1);
    case 'PageDown': return addMonths(days[index], 1);
    default: return null;
  }
}

/**
 * The position of the day Home and End lead to from the given one, the first and the last day of its
 * week; `-1` for any other key. The grid shows whole weeks, so it shows that day, also where it belongs
 * to the neighboring month.
 */
function edgeOfWeek(key: string, index: number): number {
  const weekStart = index - index % WEEK;
  switch (key) {
    case 'Home': return weekStart;
    case 'End': return weekStart + WEEK - 1;
    default: return -1;
  }
}

/**
 * The TopLogic drawing of the part `MonthGrid` ({@link MonthGridPartProps}): the mini month of the
 * calendar of the design system (tl-calendar__mini).
 *
 * <p>The days are buttons in a grid with one tab stop (useRovingFocus). Where the grid can show
 * other months ({@link MonthGridPartProps.onShowMonth}), a key leading to a day it does not show
 * asks for the month of that day, and the day takes the focus once that month is shown.</p>
 */
const MonthGridPart: React.FC<MonthGridPartProps> = ({
  month, locale, firstDayOfWeek, today, selectedDay, markedDays, nonWorkingDays, onSelectDay, onSelectMonth,
  onShowMonth, previousLabel = '', nextLabel = '', className,
}) => {
  const Button = usePart('Button');
  const gridRef = useRef<HTMLDivElement>(null);

  const monthStart = startOfMonth(month);
  const days = useMemo(() => {
    const gridStart = addDays(monthStart, -((new Date(monthStart).getDay() - firstDayOfWeek + WEEK) % WEEK));
    return Array.from({ length: DAYS }, (_, i) => addDays(gridStart, i));
  }, [monthStart, firstDayOfWeek]);
  const weekdays = useMemo(
    () => Array.from({ length: WEEK }, (_, i) =>
      fmt(locale, { weekday: 'narrow' }, addDays(SUNDAY, (firstDayOfWeek + i) % WEEK))),
    [locale, firstDayOfWeek]);

  // The tab stop: the selected day, else today, else the first - each only within the month itself.
  const indexInMonth = (day: number | null | undefined) =>
    (day != null && isSameMonth(day, monthStart) ? days.indexOf(startOfDay(day)) : -1);
  const preferred = [selectedDay, today, monthStart].map(indexInMonth).find(index => index >= 0) ?? -1;
  const roving = useRovingFocus(gridRef, MINI_DAYS, days.length, preferred);

  const dayButtons = () => Array.from(gridRef.current?.querySelectorAll<HTMLElement>(MINI_DAYS) ?? []);

  // The day that takes the focus once its month is shown.
  const awaitedDay = useRef<number | null>(null);
  useLayoutEffect(() => {
    const day = awaitedDay.current;
    awaitedDay.current = null;
    if (day !== null) {
      dayButtons()[days.indexOf(day)]?.focus();
    }
  }, [days]);

  const onKeyDown = (event: React.KeyboardEvent) => {
    const index = dayButtons().indexOf(event.target as HTMLElement);
    const edge = index >= 0 ? edgeOfWeek(event.key, index) : -1;
    if (edge >= 0) {
      event.preventDefault();
      dayButtons()[edge].focus();
      return;
    }
    const day = onShowMonth && index >= 0 ? dayBeyond(event.key, days, index) : null;
    if (day === null) {
      roving.onKeyDown(event);
      return;
    }
    event.preventDefault();
    if (isSameMonth(day, monthStart)) {
      // From a day of the neighboring month back into the month shown.
      dayButtons()[days.indexOf(day)]?.focus();
    } else {
      awaitedDay.current = day;
      onShowMonth?.(startOfMonth(day));
    }
  };

  const name = fmt(locale, { month: 'long', year: 'numeric' }, monthStart);

  return (
    <div className={className ? 'tl-calendar__mini ' + className : 'tl-calendar__mini'}>
      {onSelectMonth && (
        <button
          type="button"
          className="tl-calendar__mini-title tl-type-label-strong"
          aria-label={name}
          onClick={() => onSelectMonth(monthStart)}
        >
          {fmt(locale, { month: 'long' }, monthStart)}
        </button>
      )}
      {onShowMonth && (
        <div className="tl-calendar__mini-head">
          <Button
            label={previousLabel}
            image={ICON_PREVIOUS}
            display="icon-only"
            appearance="ghost"
            small
            onClick={() => onShowMonth(startOfMonth(monthStart, -1))}
          />
          <span className="tl-calendar__mini-name tl-type-label-strong" aria-live="polite">{name}</span>
          <Button
            label={nextLabel}
            image={ICON_NEXT}
            display="icon-only"
            appearance="ghost"
            small
            onClick={() => onShowMonth(startOfMonth(monthStart, 1))}
          />
        </div>
      )}
      <div
        ref={gridRef}
        className="tl-calendar__mini-grid"
        role="group"
        aria-label={name}
        onKeyDown={onKeyDown}
        onFocus={roving.onFocus}
      >
        {weekdays.map((weekday, i) => (
          <span key={'h' + i} className="tl-calendar__mini-weekday tl-type-label" aria-hidden="true">{weekday}</span>
        ))}
        {days.map((day, index) => {
          const marked = markedDays?.has(day) === true;
          return (
            <button
              key={day}
              type="button"
              className={'tl-calendar__mini-day ' + (marked ? 'tl-type-label-strong' : 'tl-type-label')}
              aria-label={fullDate(locale, day)}
              aria-current={isSameDay(day, today) ? 'date' : undefined}
              aria-pressed={selectedDay === undefined ? undefined : selectedDay !== null && isSameDay(day, selectedDay)}
              data-tl-state={stateAttr(
                !isSameMonth(day, monthStart) && 'other',
                nonWorkingDays?.includes(new Date(day).getDay()) === true && 'nonworking',
                marked && 'event')}
              tabIndex={roving.tabIndexOf(index)}
              onClick={() => onSelectDay(day)}
            >
              {new Date(day).getDate()}
            </button>
          );
        })}
      </div>
    </div>
  );
};

export default MonthGridPart;
