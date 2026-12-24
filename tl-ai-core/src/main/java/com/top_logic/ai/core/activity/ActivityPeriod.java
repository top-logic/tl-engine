/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.activity;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;

import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.time.TimeZones;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.Resources;

/**
 * A range of whole days the agent activity monitor counts runs and their consumption in.
 *
 * <p>
 * The days are calendar days in the time zone of the current user. The views of the monitor exchange
 * the period as a transient object of the type {@value #PERIOD_TYPE}, which two date fields can edit;
 * {@link #of(TLObject)} reads such an object and {@link #toObject()} creates one.
 * </p>
 *
 * @param preset
 *        What the days come from: a positive number of days before today, {@link #ALL} or
 *        {@link #CUSTOM}.
 * @param first
 *        The first day, counted in full. <code>null</code> for a range without start.
 * @param last
 *        The last day, counted in full.
 * @param zone
 *        The time zone deciding when a day starts.
 */
public record ActivityPeriod(int preset, LocalDate first, LocalDate last, ZoneId zone) {

	/** The {@link #preset()} of the period spanning all recorded runs and usage. */
	public static final int ALL = 0;

	/** The {@link #preset()} of a period whose days were entered by hand. */
	public static final int CUSTOM = -1;

	/** The {@link #preset()} of a period nobody has selected yet. */
	public static final int DEFAULT = 30;

	/** The model type a period has in a view. */
	static final String PERIOD_TYPE = "tl.ai.monitor:Period";

	/** The attribute of {@link #PERIOD_TYPE} holding the {@link #preset()}. */
	static final String PRESET_ATTR = "preset";

	/** The attribute of {@link #PERIOD_TYPE} holding the {@link #first()} day. */
	static final String FROM_DAY_ATTR = "fromDay";

	/** The attribute of {@link #PERIOD_TYPE} holding the {@link #last()} day. */
	static final String TO_DAY_ATTR = "toDay";

	/** How a day is written in the {@link #label()} of a period within the current year. */
	private static final String DAY_PATTERN = "dd.MM.";

	/** How a day is written in the {@link #label()} of a period leaving the current year. */
	private static final String DAY_AND_YEAR_PATTERN = "dd.MM.yy";

	/**
	 * The period of the given number of days before today, plus today.
	 *
	 * @param days
	 *        The number of days before today, positive.
	 */
	public static ActivityPeriod lastDays(int days) {
		ZoneId zone = userZone();
		LocalDate today = LocalDate.now(zone);
		return new ActivityPeriod(days, today.minusDays(days), today, zone);
	}

	/**
	 * The period spanning the given points in time, and at least until today.
	 *
	 * <p>
	 * The end is today or later, so that a run recorded with a date in the future - by a clock that
	 * is wrong, by an import - is part of the period as well.
	 * </p>
	 *
	 * @param oldest
	 *        The oldest point in time, <code>null</code> for a period of today only.
	 * @param newest
	 *        The newest point in time, <code>null</code> if there is no oldest one either.
	 */
	public static ActivityPeriod spanning(Date oldest, Date newest) {
		ZoneId zone = userZone();
		LocalDate today = LocalDate.now(zone);
		LocalDate first = oldest == null ? today : dayOf(oldest, zone);
		LocalDate last = newest == null ? today : dayOf(newest, zone);
		return new ActivityPeriod(ALL, first, last.isAfter(today) ? last : today, zone);
	}

	/**
	 * The period the given object describes.
	 *
	 * @param period
	 *        An object of the type {@value #PERIOD_TYPE}; <code>null</code> for the last
	 *        {@link #DEFAULT} days. A missing last day stands for today, a missing first day for the
	 *        one the preset names, if it names one.
	 */
	public static ActivityPeriod of(TLObject period) {
		if (period == null) {
			return lastDays(DEFAULT);
		}
		ZoneId zone = userZone();
		LocalDate today = LocalDate.now(zone);
		int preset = period.tValueByName(PRESET_ATTR) instanceof Number number ? number.intValue() : CUSTOM;
		LocalDate first = fromDateValue(period.tValueByName(FROM_DAY_ATTR));
		if (first == null && preset > 0) {
			first = today.minusDays(preset);
		}
		LocalDate last = fromDateValue(period.tValueByName(TO_DAY_ATTR));
		return new ActivityPeriod(preset, first, last == null ? today : last, zone);
	}

	/**
	 * The same days without the name of a preset, as when they are entered by hand.
	 *
	 * <p>
	 * A missing first day becomes the first one of the last {@link #DEFAULT} days.
	 * </p>
	 */
	public ActivityPeriod asCustom() {
		return new ActivityPeriod(CUSTOM, first == null ? LocalDate.now(zone).minusDays(DEFAULT) : first, last, zone);
	}

	/**
	 * The custom period from the given day on, up to the {@link #last()} day of this one, or of a
	 * single day if that is earlier.
	 */
	ActivityPeriod startingAt(LocalDate day) {
		return new ActivityPeriod(CUSTOM, day, last.isBefore(day) ? day : last, zone);
	}

	/**
	 * The custom period up to the given day, from the {@link #first()} day of this one on, or of a
	 * single day if that is later.
	 */
	ActivityPeriod endingAt(LocalDate day) {
		LocalDate start = asCustom().first();
		return new ActivityPeriod(CUSTOM, start.isAfter(day) ? day : start, day, zone);
	}

	/**
	 * A transient object of the type {@value #PERIOD_TYPE} describing this period.
	 */
	public TLObject toObject() {
		TLObject result =
			TransientObjectFactory.INSTANCE.createObject((TLClass) TLModelUtil.findType(PERIOD_TYPE));
		result.tUpdateByName(PRESET_ATTR, Integer.valueOf(preset));
		result.tUpdateByName(FROM_DAY_ATTR, toDateValue(first));
		result.tUpdateByName(TO_DAY_ATTR, toDateValue(last));
		return result;
	}

	/**
	 * The instant the first day starts, inclusive; <code>null</code> for a range without start.
	 */
	public Date start() {
		return first == null ? null : startOf(first);
	}

	/**
	 * The instant the last day is over, exclusive: the start of the day after it.
	 */
	public Date end() {
		return startOf(last.plusDays(1));
	}

	/**
	 * The calendar day of the given point in time.
	 */
	public LocalDate dayOf(Date instant) {
		return dayOf(instant, zone);
	}

	/**
	 * Whether the period starts after today, so that it cannot contain a run yet.
	 */
	public boolean inFuture() {
		return first != null && first.isAfter(LocalDate.now(zone));
	}

	/**
	 * What the period is called next to a number, in the language of the current user.
	 *
	 * <p>
	 * The name of its preset, or the two days of a period without one. The days are written with
	 * their year only if one of them is not in the current year.
	 * </p>
	 */
	public String label() {
		if (preset >= 0 || first == null) {
			return presetLabel(preset);
		}
		int thisYear = LocalDate.now(zone).getYear();
		boolean withYear = first.getYear() != thisYear || last.getYear() != thisYear;
		DateTimeFormatter format =
			DateTimeFormatter.ofPattern(withYear ? DAY_AND_YEAR_PATTERN : DAY_PATTERN, ThreadContext.getLocale());
		return format.format(first) + " - " + format.format(last);
	}

	/**
	 * The name of the given preset, in the language of the current user.
	 */
	public static String presetLabel(int preset) {
		return Resources.getInstance().getString(presetKey(preset));
	}

	private static ResKey presetKey(int preset) {
		return switch (preset) {
			case ALL -> I18NConstants.PERIOD_ALL;
			case 1 -> I18NConstants.PERIOD_ONE_DAY;
			default -> preset < 0 ? I18NConstants.PERIOD_CUSTOM
				: I18NConstants.PERIOD_DAYS__COUNT.fill(Integer.valueOf(preset));
		};
	}

	private Date startOf(LocalDate day) {
		return Date.from(day.atStartOfDay(zone).toInstant());
	}

	private static LocalDate dayOf(Date instant, ZoneId zone) {
		return LocalDate.ofInstant(Instant.ofEpochMilli(instant.getTime()), zone);
	}

	private static ZoneId userZone() {
		return ThreadContext.getTimeZone().toZoneId();
	}

	/**
	 * The day a date attribute holds, which stores a day as a point in time of that day in the time
	 * zone of the system.
	 */
	static LocalDate fromDateValue(Object value) {
		return value instanceof Date date ? dayOf(date, TimeZones.systemTimeZone().toZoneId()) : null;
	}

	private static Date toDateValue(LocalDate day) {
		return day == null ? null
			: Date.from(day.atStartOfDay(TimeZones.systemTimeZone().toZoneId()).toInstant());
	}
}
