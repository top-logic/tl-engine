/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.providers;

import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.knowledge.wrap.person.TestPerson;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.base.services.InitialRolesManager;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.duedate.DueDates;
import com.top_logic.model.duedate.NextDueDate;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.error.TopLogicException;

/**
 * Test for {@link ScriptDueDates}.
 */
public class TestScriptDueDates extends AbstractSearchExpressionTest {

	private static final Date DEADLINE = new Date(1_000_000_000_000L);

	private static final String NAMED = "all(`TestTLScriptSecurity:Named`)"
		+ ".filter(x -> $x != $excluded)";

	/** The date can be calculated only by a user who may read the account. */
	private static final String DATE =
		"x -> $x.get(`TestTLScriptSecurity:Named#accountA`) == null ? null : $deadline";

	/** May read everything. */
	private Person _reader;

	/**
	 * May discover {@link #_discoverNamed} and {@link #_foo}, but not {@link #_bar}, and may not read
	 * the accounts.
	 */
	private Person _keeper;

	private TLObject _discoverNamed, _foo, _bar;

	private final Map<String, Object> _values = new HashMap<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_values.put("excluded", null);
		_values.put("deadline", DEADLINE);
		commit(() -> {
			_reader = TestPerson.createPerson("scriptDueDatesReader");
			_keeper = TestPerson.createPerson("scriptDueDatesKeeper");
			_discoverNamed = newNamed("DiscoverNamed");
			_foo = newNamed("Foo");
			_bar = newNamed("Bar");
		});
	}

	@Override
	protected void tearDown() throws Exception {
		commit(() -> {
			for (TLObject object : List.of(_discoverNamed, _foo, _bar, _reader, _keeper)) {
				((KnowledgeItem) object.tHandle()).delete();
			}
		});
		super.tearDown();
	}

	private static void commit(Runnable change) {
		try (Transaction tx = kb().beginTransaction(ResKey.text("Test"))) {
			change.run();
			tx.commit();
		}
	}

	private TLObject newNamed(String className) {
		TLObject result = DynamicModelService.getFactoryFor("TestTLScriptSecurity").createObject(named(className));
		result.tUpdateByName("name", className);
		result.tUpdateByName("accountA", _reader);
		result.tUpdateByName("accountB", _keeper);
		return result;
	}

	private static TLClass named(String className) {
		return (TLClass) TLModelUtil.findType("TestTLScriptSecurity:" + className);
	}

	@Override
	protected boolean checksSecurity() {
		return true;
	}

	/** The objects and dates depend on the access rights of the user. */
	public void testWithSecurity() throws Exception {
		ScriptDueDates dates = dates(NAMED, DATE, false);
		becomeUser(_reader);
		assertEquals(Set.of(_discoverNamed, _foo, _bar), new HashSet<>(dates.getObjects()));
		assertEquals(DEADLINE, dates.getDueDate(_discoverNamed));

		becomeUser(_keeper);
		assertEquals(Set.of(_discoverNamed, _foo), new HashSet<>(dates.getObjects()));
		assertNull("Must not read the date.", dates.getDueDate(_discoverNamed));
	}

	/** Without security, the result is the same for each user. */
	public void testWithoutSecurity() throws Exception {
		ScriptDueDates dates = dates(NAMED, DATE, true);
		for (Person user : new Person[] { _reader, _keeper, null }) {
			becomeUser(user);
			assertEquals(Set.of(_discoverNamed, _foo, _bar), new HashSet<>(dates.getObjects()));
			assertEquals(DEADLINE, dates.getDueDate(_discoverNamed));
		}
	}

	/** The values of the variables are requested for each evaluation. */
	public void testVariables() throws Exception {
		ScriptDueDates dates = dates(NAMED, DATE, true);
		_values.put("excluded", _foo);
		assertEquals(Set.of(_discoverNamed, _bar), new HashSet<>(dates.getObjects()));
		_values.put("excluded", _bar);
		assertEquals(Set.of(_discoverNamed, _foo), new HashSet<>(dates.getObjects()));

		Date later = new Date(DEADLINE.getTime() + 1);
		_values.put("deadline", later);
		NextDueDate<TLObject> next = new DueDates<>(dates).getNext(null);
		assertEquals(later, next.date());
		_values.put("deadline", Integer.valueOf(17));
		assertEquals(new Date(17), dates.getDueDate(_foo));
	}

	/** The same expressions can be used with different values of the variables. */
	public void testWithValues() throws Exception {
		ScriptDueDates dates = dates(NAMED, DATE, true);
		Date other = new Date(17);
		Map<String, Object> values = new HashMap<>();
		values.put("deadline", other);
		values.put("excluded", _foo);
		ScriptDueDates copy = dates.withValues(values::get);
		assertEquals(Set.of(_discoverNamed, _bar), new HashSet<>(copy.getObjects()));
		assertEquals(other, copy.getDueDate(_bar));
		assertEquals(Set.of(_discoverNamed, _foo, _bar), new HashSet<>(dates.getObjects()));
		assertEquals(DEADLINE, dates.getDueDate(_bar));
	}

	/** Supported results of the date expression. */
	public void testDateValues() throws Exception {
		Calendar calendar = Calendar.getInstance();
		_values.put("deadline", calendar);
		ScriptDueDates dates = dates(NAMED, "x -> $deadline", true);
		assertEquals(calendar.getTime(), dates.getDueDate(_foo));
		_values.put("deadline", null);
		assertNull(dates.getDueDate(_foo));
		_values.put("deadline", List.of());
		assertNull(dates.getDueDate(_foo));
		_values.put("deadline", List.of(DEADLINE));
		assertEquals(DEADLINE, dates.getDueDate(_foo));

		_values.put("deadline", _bar);
		try {
			dates.getDueDate(_foo);
			fail("Not a date.");
		} catch (TopLogicException ex) {
			assertEquals(com.top_logic.model.search.expr.I18NConstants.ERROR_NOT_A_DATE__VAL_EXPR.getKey(),
				ex.getErrorKey().getKey());
		}
	}

	/** A single object, repeated objects and empty results. */
	public void testObjectValues() throws Exception {
		_values.put("result", _foo);
		ScriptDueDates dates = dates("$result", "x -> $deadline", true, List.of("deadline", "result"));
		assertEquals(List.of(_foo), List.copyOf(dates.getObjects()));
		_values.put("result", null);
		assertEquals(List.of(), List.copyOf(dates.getObjects()));
		_values.put("result", java.util.Arrays.asList(_foo, null, _bar, _foo));
		assertEquals(List.of(_foo, _bar), List.copyOf(dates.getObjects()));
	}

	/** The types result from the expression and from the last objects. */
	public void testTypes() throws Exception {
		_values.put("result", List.of(_bar));
		ScriptDueDates dates = dates("$result.union(all(`TestTLScriptSecurity:Foo`))", "x -> $deadline", true,
			List.of("deadline", "result"));
		assertTypes(dates, "Foo");
		dates.getObjects();
		assertTypes(dates, "Foo", "Bar");
		_values.put("result", List.of(_discoverNamed));
		dates.getObjects();
		assertTypes(dates, "Foo", "DiscoverNamed");
	}

	private static void assertTypes(ScriptDueDates dates, String... expected) {
		Set<TLStructuredType> types = new HashSet<>();
		for (String name : expected) {
			types.add(named(name));
		}
		assertEquals(types, new HashSet<>(dates.getTypes()));
	}

	private ScriptDueDates dates(String objects, String date, boolean withoutSecurity) throws Exception {
		return dates(objects, date, withoutSecurity, List.of("deadline", "excluded"));
	}

	private ScriptDueDates dates(String objects, String date, boolean withoutSecurity, List<String> variables)
			throws Exception {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);
		config.update(config.descriptor().getProperty(ScriptDueDates.Config.OBJECTS), parse(objects));
		config.update(config.descriptor().getProperty(ScriptDueDates.Config.DATE), parse(date));
		return new ScriptDueDates(config, withoutSecurity, variables, _values::get);
	}

	/** Configuration of an owner without own properties. */
	public interface TestConfig extends ScriptDueDates.Config {
		// Pure sum interface.
	}

	/** Suite of the tests. */
	public static Test suite() {
		return suite(TestScriptDueDates.class,
			AccessManager.Module.INSTANCE,
			TLSecurityDeviceManager.Module.INSTANCE,
			InitialRolesManager.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE);
	}

}
