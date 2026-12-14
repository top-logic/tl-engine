/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.present;

import java.util.ArrayList;
import java.util.List;

import junit.framework.Assert;
import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.core.tools.DiscoverScenario;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * Tests that {@link PresentTool} and {@link ChartData} show the objects the acting user may discover,
 * and nothing of the others, with the objects of {@link DiscoverScenario}.
 *
 * <p>
 * The scripts are evaluated by the root account, whose secured evaluation delivers every object, so
 * that the filtering under test is the tool's own, against the run's rights.
 * </p>
 */
public class TestPresentToolDiscover extends BasicTestCase {

	@Override
	protected void runTest() throws Throwable {
		TLContextManager.<Void, Throwable, RuntimeException> inPersonContext(PersonManager.getManager().getRoot(),
			() -> {
				super.runTest();
				return null;
			});
	}

	/** (l) A table of a query over the three parts shows the two discoverable ones. */
	public void testTableShowsTheDiscoverableObjects() {
		DiscoverScenario s = new DiscoverScenario();
		Recorder tool = new Recorder();

		String answer = tool.present(parts(s), null, PresentAs.TABLE, null, null, null, null, null, s.context());

		assertEquals(answer, List.of(s._readable, s._discovered), tool.shown().objects());
		assertNoSignOfHidden(s, answer);
	}

	/** (l) A chart of the three parts has neither point nor label for the undiscoverable one. */
	public void testChartOfObjectsHasNoPointOfTheHiddenObject() {
		DiscoverScenario s = new DiscoverScenario();
		Recorder tool = new Recorder();
		ChartSpec chart = new ChartSpec(ChartKind.BAR,
			"p -> $p.get(" + DiscoverScenario.attribute(DiscoverScenario.PART, DiscoverScenario.NAME) + ")",
			"p -> 1");

		String answer = tool.present(parts(s), null, PresentAs.CHART, chart, null, null, null, null, s.context());

		List<Presentation.Point> points = tool.shown().points();
		assertEquals(answer, List.of(s._readable, s._discovered),
			points.stream().map(Presentation.Point::object).toList());
		ChartData data = tool.shown().chartData();
		assertEquals(2, data.labels().size());
		assertFalse(data.labels().toString(), data.labels().contains(DiscoverScenario.SECRET));
		assertNoSignOfHidden(s, answer);
	}

	/**
	 * (l) A chart of data keyed by the three parts has neither point nor label for the undiscoverable
	 * one.
	 */
	public void testChartOfDataHasNoPointOfTheHiddenObject() {
		DiscoverScenario s = new DiscoverScenario();
		Recorder tool = new Recorder();

		String answer = tool.present(parts(s) + ".groupBy(p -> $p, g -> $g.size())", null, PresentAs.CHART,
			null, null, null, null, null, s.context());

		ChartData data = tool.shown().chartData();
		assertEquals(answer, 2, data.labels().size());
		assertFalse(data.labels().toString(), data.labels().contains(DiscoverScenario.SECRET));
		assertNoSignOfHidden(s, answer);
	}

	/** The id of an object the user may discover but not read is shown. */
	public void testIdOfDiscoverableObjectIsShown() {
		DiscoverScenario s = new DiscoverScenario();
		Recorder tool = new Recorder();

		String answer = tool.present(null, List.of(ReadFilter.idOf(s._discovered)), null, null, null, null, null, null,
			s.context());

		assertEquals(answer, PresentAs.FORM, tool.shown().as());
		assertEquals(answer, List.of(s._discovered), tool.shown().objects());
	}

	/** The id of an object the user may not discover is answered like an id that names nothing. */
	public void testIdOfHiddenObjectIsLikeAnUnknownId() {
		DiscoverScenario s = new DiscoverScenario();
		String hiddenId = ReadFilter.idOf(s._hidden);
		String unknownId = hiddenId.replaceAll("[0-9]+$", "999999999");
		assertFalse(unknownId, hiddenId.equals(unknownId));

		Recorder tool = new Recorder();
		String hidden = tool.present(null, List.of(hiddenId), null, null, null, null, null, null, s.context());
		String unknown = new Recorder().present(null, List.of(unknownId), null, null, null, null, null, null, s.context());

		assertTrue(tool._delivered.isEmpty());
		assertEquals(unknown.replace(unknownId, "<id>"), hidden.replace(hiddenId, "<id>"));
		// The refusal repeats the id the call passed, as for an unknown id, and nothing else of it.
		assertFalse(hidden, hidden.contains(DiscoverScenario.SECRET));
	}

	private static String parts(DiscoverScenario s) {
		return "\"" + ReadFilter.idOf(s._table) + "\".objectResolveKey().get("
			+ DiscoverScenario.attribute(DiscoverScenario.TABLE, DiscoverScenario.PARTS) + ")";
	}

	private static void assertNoSignOfHidden(DiscoverScenario s, String answer) {
		assertFalse(answer, answer.contains(ReadFilter.idOf(s._hidden)));
		assertFalse(answer, answer.contains(DiscoverScenario.SECRET));
		assertFalse(answer, answer.contains(ReadFilter.HIDDEN));
	}

	/**
	 * A {@link PresentTool} that records what it delivers.
	 */
	private static final class Recorder extends PresentTool {

		final List<Presentation> _delivered = new ArrayList<>();

		@Override
		protected String deliver(Presentation presentation, String channel, ToolContext context) {
			_delivered.add(presentation);
			return null;
		}

		Presentation shown() {
			Assert.assertEquals(String.valueOf(_delivered), 1, _delivered.size());
			return _delivered.get(0);
		}
	}

	/**
	 * The model with the test types, and the accounts.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestPresentToolDiscover.class), ModelService.Module.INSTANCE));
	}
}
