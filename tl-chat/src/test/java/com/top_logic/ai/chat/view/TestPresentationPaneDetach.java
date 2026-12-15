/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.execution.model.ResearchRun;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.TLContext;
import com.top_logic.util.model.ModelService;

/**
 * The {@link PresentationPaneControl} of a {@code <presentation-pane detachable="true">}: the pane
 * in the main window leaves its place and comes back, the pane in a window of its own goes back.
 */
public class TestPresentationPaneDetach extends BasicTestCase {

	private static Person owner;

	private DefaultViewContext _context;

	private ViewChannel _input;

	private ViewChannel _detached;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (owner == null) {
			owner = TestPerson.createPerson("pane-detach-owner");
		}
		TLContext.getContext().setPerson(owner);
		ReactWindowRegistry registry = new ReactWindowRegistry("test-session");
		String window = "paneWindow";
		_context = new DefaultViewContext(
			new DefaultReactContext("/app", window, registry.getOrCreateQueue(window), registry));
		_input = new DefaultViewChannel("paneObject");
		_detached = new DefaultViewChannel("paneDetached");
	}

	/** Detached, the pane shows nothing and says so; back, it shows what stands on the channel. */
	public void testThePaneLeavesAndComesBack() {
		ResearchRun first = run("first");
		_input.set(first);
		PresentationPaneControl pane = new PresentationPaneControl(_context, _input, _detached);
		try {
			assertTrue(pane.isOpen());
			assertNull("nothing is written before the pane moves", _detached.get());

			pane.leave();
			assertFalse("the pane in the main window shows nothing while it is detached", pane.isOpen());
			assertEquals(Boolean.TRUE, _detached.get());

			// What is presented meanwhile shows in the window, not here.
			ResearchRun second = run("second");
			_input.set(second);
			assertFalse(pane.isOpen());

			pane.comeBack();
			assertTrue("back, the pane shows what stands on the channel", pane.isOpen());
			assertEquals(Boolean.FALSE, _detached.get());
			assertSame(second, _input.get());

			// A second return changes nothing.
			pane.comeBack();
			assertTrue(pane.isOpen());
		} finally {
			pane.cleanupTree();
		}
	}

	/** In a window of its own, closing the pane empties the channel and goes back. */
	public void testClosingThePaneInItsWindowGoesBack() {
		_input.set(run("shown"));
		PresentationPaneControl pane = new PresentationPaneControl(_context, _input, null);
		List<String> docked = new ArrayList<>();
		pane.setDockHandler(() -> docked.add("dock"));
		try {
			pane.close();
			assertNull("the close button empties the channel as before", _input.get());
			assertEquals(List.of("dock"), docked);
		} finally {
			pane.cleanupTree();
		}
	}

	/** In a window of its own, "back" from the first step closes the pane, and with it the window. */
	public void testBackFromTheFirstStepInItsWindowGoesBack() {
		_input.set(run("shown"));
		PresentationPaneControl pane = new PresentationPaneControl(_context, _input, null);
		List<String> docked = new ArrayList<>();
		pane.setDockHandler(() -> docked.add("dock"));
		try {
			pane.back();
			assertNull(_input.get());
			assertEquals(List.of("dock"), docked);
		} finally {
			pane.cleanupTree();
		}
	}

	/** In the main window, the close button only empties the channel. */
	public void testClosingThePaneInItsPlaceStays() {
		_input.set(run("shown"));
		PresentationPaneControl pane = new PresentationPaneControl(_context, _input, _detached);
		try {
			pane.close();
			assertNull(_input.get());
			assertFalse(pane.isOpen());
			assertNull("closing is no move", _detached.get());
		} finally {
			pane.cleanupTree();
		}
	}

	private static ResearchRun run(String question) {
		TlAiExecutionFactory factory = TlAiExecutionFactory.getInstance();
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			ResearchRun run = factory.createResearchRun();
			run.setOwner(owner);
			run.setQuestion(question);
			run.setStatus(TlAiExecutionFactory.getCOMPLETEResearchStatusClassifier());
			run.setEffort(TlAiExecutionFactory.getQUICKResearchEffortClassifier());
			run.setFinished(new Date());
			tx.commit();
			return run;
		}
	}

	/** The model, and what the pane's form is built with. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestPresentationPaneDetach.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE));
	}
}
