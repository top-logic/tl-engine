/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.base.office;

import java.time.LocalDateTime;
import java.util.Date;
import java.util.TimeZone;

import junit.framework.Assert;

import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.time.TimeZones;

/**
 * Test fixture in which the time zone of the JVM, the {@link TimeZones#systemTimeZone() system time
 * zone} and the time zone of the user differ, so that a conversion in the wrong zone shows.
 * 
 * <p>
 * The test must start the {@link TimeZones} service.
 * </p>
 */
public class DistinctTimeZones {

	private static final TimeZone JVM_ZONE = TimeZone.getTimeZone("Pacific/Honolulu");

	/** The time zone of a user east of the system time zone. */
	public static final TimeZone EAST = TimeZone.getTimeZone("Asia/Kolkata");

	/** The time zone of a user west of the system time zone. */
	public static final TimeZone WEST = TimeZone.getTimeZone("America/New_York");

	private final TimeZone _jvmZoneBefore = TimeZone.getDefault();

	private final TimeZone _userZoneBefore = ThreadContext.getThreadContext().getCurrentTimeZone();

	/**
	 * Sets the time zones for the current test with a user in the {@link #EAST}, to be reverted by
	 * {@link #restore()}.
	 */
	public DistinctTimeZones() {
		this(EAST);
	}

	/**
	 * Sets the time zones for the current test, to be reverted by {@link #restore()}.
	 * 
	 * @param userZone
	 *        The time zone of the user, different from the one of the system.
	 */
	public DistinctTimeZones(TimeZone userZone) {
		// Otherwise, the system time zone is the one of the JVM.
		Assert.assertTrue(TimeZones.Module.INSTANCE.isActive());
		long now = System.currentTimeMillis();
		int systemOffset = TimeZones.systemTimeZone().getOffset(now);
		Assert.assertTrue(systemOffset != JVM_ZONE.getOffset(now));
		Assert.assertTrue(systemOffset != userZone.getOffset(now));

		TimeZone.setDefault(JVM_ZONE);
		ThreadContext.getThreadContext().setCurrentTimeZone(userZone);
	}

	/**
	 * Runs the given check for a user in the {@link #EAST} and for one in the {@link #WEST}.
	 * 
	 * <p>
	 * Without a {@link ThreadContext}, the check runs in one of its own, provided by the
	 * {@link ThreadContextManager}.
	 * </p>
	 */
	public static void forEachUser(Runnable check) {
		if (ThreadContext.getThreadContext() == null) {
			ThreadContextManager.inContext(ThreadContextManager.getManager().newSubSessionContext(),
				() -> forEachUser(check));
			return;
		}
		for (TimeZone userZone : new TimeZone[] { EAST, WEST }) {
			DistinctTimeZones zones = new DistinctTimeZones(userZone);
			try {
				check.run();
			} finally {
				zones.restore();
			}
		}
	}

	/**
	 * Restores the time zones that were active before.
	 */
	public void restore() {
		TimeZone.setDefault(_jvmZoneBefore);
		ThreadContext.getThreadContext().setCurrentTimeZone(_userZoneBefore);
	}

	/**
	 * The given local time in the {@link TimeZones#systemTimeZone() system time zone}.
	 */
	public static Date inSystemZone(LocalDateTime local) {
		return Date.from(local.atZone(TimeZones.systemTimeZone().toZoneId()).toInstant());
	}

	/**
	 * The given local time in the time zone of the user.
	 */
	public static Date inUserZone(LocalDateTime local) {
		return Date.from(local.atZone(ThreadContext.getTimeZone().toZoneId()).toInstant());
	}

}
