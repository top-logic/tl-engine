/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.demo.react;

import java.util.Collection;
import java.util.List;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.layout.view.form.RowSetProbe;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.StringServices;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.model.TLObject;

/**
 * Test of the inputs of a travel plan in the view
 * <code>demo/model-views/attribute-table-cells.view.xml</code> that move a trip between the
 * compositions of the plan.
 */
@SuppressWarnings("javadoc")
public class TestMoveTrips extends AbstractSearchExpressionTest {

	private static final String NAME = "name";

	private static final String STOPS = "stops";

	private static final String TRAVELERS = "travelers";

	private static final String TRIPS = "trips";

	private static final String ALTERNATIVES = "alternatives";

	private static final String TO_ALTERNATIVES = "toAlternatives";

	private static final String TO_TRIPS = "toTrips";

	private TLObject _plan;

	private TLObject _city;

	private TLObject _lake;

	private FormControl _form;

	private RowSetProbe _trips;

	private RowSetProbe _alternatives;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		clear();
		change("file -> $file.instanceImport()",
			FileManager.getInstance().getData("/WEB-INF/data/Z13-attribute-view-plan-demo.objects.xml"));
		_plan = (TLObject) execute(search("x -> all(`demo.react:TravelPlan`).singleElement()"), (Object) null);
		_city = (TLObject) values(TRIPS).get(0);
		_lake = (TLObject) values(TRIPS).get(1);

		ReactContext context = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		_form = new FormControl(context, _plan, "no model", NoTokenHandling.INSTANCE);
		_trips = new RowSetProbe(context, _form, TRIPS);
		_trips.init();
		_alternatives = new RowSetProbe(context, _form, ALTERNATIVES);
		_alternatives.init();
		assertTrue(_form.enterEditMode());
	}

	@Override
	protected void tearDown() throws Exception {
		if (_form != null) {
			if (_form.isEditMode()) {
				_form.executeCancel();
			}
			_trips.cleanupTree();
			_alternatives.cleanupTree();
			_form.cleanupTree();
		}
		clear();
		super.tearDown();
	}

	private void clear() throws Exception {
		change("x -> all(`demo.react:TravelPlan`).delete()", null);
	}

	/** The moved trip is the same object with its stops and the values entered in its row. */
	public void testMoveAndBack() {
		List<?> stops = (List<?>) _lake.tValueByName(STOPS);
		_trips.session().findRow(_lake).tUpdateByName(NAME, "Changed");
		choose(TO_ALTERNATIVES, _lake);
		assertRows(1, 1);
		assertNull(_form.getOverlay().tValueByName(TO_ALTERNATIVES));
		_form.executeSave();

		assertTrue(_lake.tValid());
		assertEquals("Changed", _lake.tValueByName(NAME));
		assertEquals(stops, _lake.tValueByName(STOPS));
		assertEquals(List.of(_city), values(TRIPS));
		assertEquals(List.of(_lake), values(ALTERNATIVES));

		assertTrue(_form.enterEditMode());
		choose(TO_TRIPS, _lake);
		_form.executeSave();
		assertEquals(List.of(_city, _lake), values(TRIPS));
		assertEquals(List.of(), values(ALTERNATIVES));
	}

	/** A saved move keeps the stops and the travelers of the trip. */
	public void testKeepsStopsAndTravelers() {
		List<?> stops = List.copyOf((Collection<?>) _city.tValueByName(STOPS));
		Set<?> travelers = Set.copyOf((Collection<?>) _city.tValueByName(TRAVELERS));
		assertEquals(1, stops.size());
		assertEquals(Set.of(Person.byName("root")), travelers);

		choose(TO_ALTERNATIVES, _city);
		_form.executeSave();

		assertEquals(List.of(_city), values(ALTERNATIVES));
		assertEquals(stops, List.copyOf((Collection<?>) _city.tValueByName(STOPS)));
		assertTrue(((TLObject) stops.get(0)).tValid());
		assertEquals(travelers, Set.copyOf((Collection<?>) _city.tValueByName(TRAVELERS)));
	}

	/** An added trip has a name from the start, so it is not an empty option of the inputs. */
	public void testNewTripHasName() {
		_trips.addRow();
		List<?> options = (List<?>) _form.getOverlay().tValueByName(TRIPS);
		assertEquals(3, options.size());
		String name = (String) ((TLObject) options.get(2)).tValueByName(NAME);
		assertFalse(StringServices.isEmpty(name));
		assertEquals(name, MetaLabelProvider.INSTANCE.getLabel(options.get(2)));
	}

	/** Moved there and back before the save, and moved once more. */
	public void testMoveRepeatedly() {
		choose(TO_ALTERNATIVES, _city);
		choose(TO_TRIPS, _city);
		assertRows(2, 0);
		choose(TO_ALTERNATIVES, _city);
		choose(TO_ALTERNATIVES, _lake);
		assertRows(0, 2);
		_form.executeSave();
		assertEquals(List.of(), values(TRIPS));
		assertEquals(List.of(_city, _lake), values(ALTERNATIVES));
	}

	/** The options are the rows as edited, a trip added before the save among them. */
	public void testMoveNewTrip() {
		TLObject added = _trips.session().addRow(trip -> trip.tUpdateByName(NAME, "Added"));
		List<?> options = (List<?>) _form.getOverlay().tValueByName(TRIPS);
		assertEquals(3, options.size());
		choose(TO_ALTERNATIVES, (TLObject) options.get(2));
		assertRows(2, 1);
		_form.executeSave();

		assertEquals(List.of(_city, _lake), values(TRIPS));
		assertEquals(1, values(ALTERNATIVES).size());
		TLObject stored = (TLObject) values(ALTERNATIVES).get(0);
		assertNotSame(added, stored);
		assertEquals("Added", stored.tValueByName(NAME));
	}

	public void testCancel() {
		choose(TO_ALTERNATIVES, _city);
		_form.executeCancel();
		assertEquals(List.of(_city, _lake), values(TRIPS));
		assertEquals(List.of(), values(ALTERNATIVES));
	}

	private void assertRows(int trips, int alternatives) {
		assertEquals(trips, _trips.session().currentRows().size());
		assertEquals(alternatives, _alternatives.session().currentRows().size());
	}

	private void choose(String input, TLObject trip) {
		_form.getOverlay().tUpdateByName(input, trip);
	}

	private List<?> values(String composition) {
		return List.copyOf((List<?>) _plan.tValueByName(composition));
	}

	private void change(String script, Object argument) throws Exception {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			execute(search(script), argument);
			tx.commit();
		}
	}

	public static Test suite() {
		return suite(TestMoveTrips.class);
	}

}
