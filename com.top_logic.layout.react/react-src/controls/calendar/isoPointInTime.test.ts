import { describe, expect, it } from 'vitest';
import { readIso, writeDay, writeDayTime, writeTime } from './isoPointInTime';

describe('isoPointInTime', () => {
  it('reads what it writes', () => {
    const value = readIso('datetime-local', '2026-06-01T14:30:15')!;
    expect(value).toEqual({ day: new Date(2026, 5, 1).getTime(), time: { hours: 14, minutes: 30, seconds: 15 } });
    expect(writeDayTime(value.day!, value.time!, true)).toBe('2026-06-01T14:30:15');
    expect(writeDayTime(value.day!, value.time!, false)).toBe('2026-06-01T14:30');
    expect(writeTime(readIso('time', '04:05')!.time!, true)).toBe('04:05:00');
    expect(writeDay(readIso('date', '0026-06-01')!.day!)).toBe('0026-06-01');
  });

  it('reads no other form, and none of another kind', () => {
    for (const text of ['', '1.6.26', '2026-02-31', '2026-13-01', '14:30', '2026-06-01T14:30']) {
      expect(readIso('date', text)).toBeNull();
    }
    for (const text of ['', '2:30 PM', '24:00', '12:60', '2026-06-01']) {
      expect(readIso('time', text)).toBeNull();
    }
    for (const text of ['2026-06-01', 'T14:30', '2026-06-01T', '2026-06-01T14:30T15:30', '01.06.2026 14:30']) {
      expect(readIso('datetime-local', text)).toBeNull();
    }
  });
});
