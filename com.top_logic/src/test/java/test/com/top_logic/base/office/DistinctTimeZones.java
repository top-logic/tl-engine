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

	private static final TimeZone USER_ZONE = TimeZone.getTimeZone("Asia/Kolkata");

	private final TimeZone _jvmZoneBefore = TimeZone.getDefault();

	private final TimeZone _userZoneBefore = ThreadContext.getThreadContext().getCurrentTimeZone();

	/**
	 * Sets the time zones for the current test, to be reverted by {@link #restore()}.
	 */
	public DistinctTimeZones() {
		// Otherwise, the system time zone is the one of the JVM.
		Assert.assertTrue(TimeZones.Module.INSTANCE.isActive());
		long now = System.currentTimeMillis();
		int systemOffset = TimeZones.systemTimeZone().getOffset(now);
		Assert.assertTrue(systemOffset != JVM_ZONE.getOffset(now));
		Assert.assertTrue(systemOffset != USER_ZONE.getOffset(now));

		TimeZone.setDefault(JVM_ZONE);
		ThreadContext.getThreadContext().setCurrentTimeZone(USER_ZONE);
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
		return Date.from(local.atZone(USER_ZONE.toZoneId()).toInstant());
	}

}
