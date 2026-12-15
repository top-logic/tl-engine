/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin.monitor;

import java.util.Date;
import java.util.List;
import java.util.Locale;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.format.configured.FormatterService;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.mig.html.HTMLFormatter;
import com.top_logic.table.Column;
import com.top_logic.table.FilterState;
import com.top_logic.table.filter.BoundCodec;
import com.top_logic.table.filter.ComparableColumnFilter;
import com.top_logic.table.filter.ComparisonOperator;
import com.top_logic.table.filter.RangeFilterState;

/**
 * Test for the {@link MonitorTables}.
 */
@SuppressWarnings("javadoc")
public class TestMonitorTables extends TestCase {

	private static final Date MOMENT = new Date(1780315215000L);

	/** The filter of a point in time is read back from its stored form, and its bounds as displayed. */
	public void testDateFilterIsReadBack() {
		for (Locale locale : List.of(Locale.GERMANY, Locale.US)) {
			inLocale(locale, () -> {
				ComparableColumnFilter<Date> filter = filter();
				FilterState state = RangeFilterState.of(ComparisonOperator.GE, MOMENT);
				assertEquals(state, filter.fromJson(filter.toJson(state)));

				BoundCodec<Date> codec = filter.codec();
				String text = codec.format(MOMENT);
				assertEquals(HTMLFormatter.getInstance().formatDateTime(MOMENT), text);
				assertNotNull(text, codec.parse(text));
				assertEquals(text, codec.format(codec.parse(text)));
			});
		}
	}

	public void testTypedBounds() {
		inLocale(Locale.GERMANY, () -> {
			BoundCodec<Date> codec = filter().codec();
			assertEquals("2026-06-01T14:30", codec.toJson(codec.parse("1.6.26 14:30")));
			assertNull(codec.parse("31.02.2026 14:30"));
			assertNull(codec.parse("01.06.2026 14:30 abc"));
		});
		inLocale(Locale.US, () -> {
			BoundCodec<Date> codec = filter().codec();
			assertEquals("2026-06-01T14:30", codec.toJson(codec.parse("6/1/26 2:30 PM")));
		});
	}

	@SuppressWarnings("unchecked")
	private static ComparableColumnFilter<Date> filter() {
		Column<Date, Date> column = MonitorTables.dateColumn("time", ResKey.text("Time"), time -> time, 100);
		return (ComparableColumnFilter<Date>) column.filter().get();
	}

	private static void inLocale(Locale locale, Runnable check) {
		ThreadContext user = ThreadContextManager.getManager().newSubSessionContext();
		user.setCurrentLocale(locale);
		ThreadContextManager.inContext(user, check::run);
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(ServiceTestSetup.createSetup(TestMonitorTables.class,
			ThreadContextManager.Module.INSTANCE, FormatterService.Module.INSTANCE));
	}

}
