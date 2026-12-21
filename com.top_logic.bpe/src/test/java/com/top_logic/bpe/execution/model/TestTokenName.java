/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.bpe.execution.model;

import java.util.Locale;
import java.util.function.Supplier;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResKey;
import com.top_logic.bpe.bpml.BPMLDefinitions;
import com.top_logic.bpe.bpml.model.Collaboration;
import com.top_logic.bpe.bpml.model.ManualTask;
import com.top_logic.bpe.bpml.model.Node;
import com.top_logic.bpe.bpml.model.Process;
import com.top_logic.bpe.bpml.model.StartEvent;
import com.top_logic.bpe.execution.engine.ExecutionEngine;
import com.top_logic.bpe.execution.engine.I18NConstants;
import com.top_logic.bpe.execution.engine.ProcessExecutions;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.persistency.attribute.expr.ExprStorageMapping;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContext;

/**
 * Test for the computation of {@link Token#getName()}: the title of the task, or the name of its
 * node, if the title is empty.
 *
 * <p>
 * The process is started from a workflow created with
 * {@link BPMLDefinitions#createCollaboration(String)}, whose first task has a name and no title.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestTokenName extends BasicTestCase {

	private static final String TASK_NAME = "Create";

	private static final String BLANK = "  ";

	private static final ResKey TITLE = I18NConstants.EDGE_OPTION_LABEL_CANCEL;

	private Locale _locale;

	private Collaboration _workflow;

	private ProcessExecution _execution;

	private Token _token;

	private ManualTask _task;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_locale = TLContext.getLocale();
		_workflow = inTx(() -> BPMLDefinitions.createCollaboration("Token name"));
		_execution = inTx(() -> {
			ProcessExecution result = TlBpeExecutionFactory.getInstance().createProcessExecution();
			ProcessExecutions.initialize(result, startEvent(_workflow));
			return result;
		});
		_token = ProcessExecutions.startTask(_execution);
		_task = (ManualTask) _token.getNode();
		assertEquals(TASK_NAME, _task.getName());
	}

	@Override
	protected void tearDown() throws Exception {
		TLContext.getContext().setCurrentLocale(_locale);
		inTx(() -> {
			_execution.tDelete();
			_workflow.tDelete();
			return null;
		});
		super.tearDown();
	}

	public void testNoTitle() {
		assertNull(_task.getTitleI18N());
		assertNull(_task.getTitleFunction());
		assertEquals(TASK_NAME, _token.getName());

		inTx(() -> {
			_task.setName("Renamed");
			return null;
		});
		assertEquals("Renamed", _token.getName());
	}

	public void testTitle() {
		setTitle(TITLE);

		String german = nameIn(Locale.GERMAN);
		String english = nameIn(Locale.ENGLISH);
		assertEquals(Resources.getInstance(Locale.GERMAN).getString(TITLE), german);
		assertEquals(Resources.getInstance(Locale.ENGLISH).getString(TITLE), english);
		assertFalse("Title is not localized.", german.equals(english));
	}

	public void testBlankTitle() {
		setTitle(ResKey.text(BLANK));
		assertEquals(TASK_NAME, _token.getName());
	}

	public void testTitleBlankInOneLanguage() {
		String english = Resources.getInstance(Locale.ENGLISH).getString(TITLE);
		setTitle(ResKey.builder().add(Locale.GERMAN, BLANK).add(Locale.ENGLISH, english).build());

		assertEquals(TASK_NAME, nameIn(Locale.GERMAN));
		assertEquals(english, nameIn(Locale.ENGLISH));
	}

	public void testTitleFunction() {
		setTitle(TITLE);

		setTitleFunction("i18n -> execution -> task -> token -> 'Step ' + $task.get(`tl.bpe.bpml:Named#name`)");
		assertEquals("Step " + TASK_NAME, _token.getName());

		setTitleFunction("i18n -> $i18n");
		assertEquals(Resources.getInstance(Locale.GERMAN).getString(TITLE), nameIn(Locale.GERMAN));
		assertEquals(Resources.getInstance(Locale.ENGLISH).getString(TITLE), nameIn(Locale.ENGLISH));
	}

	public void testTitleFunctionWithoutText() {
		setTitle(TITLE);
		for (String result : new String[] { "null", "''", "'" + BLANK + "'" }) {
			setTitleFunction("i18n -> execution -> task -> token -> " + result);
			assertEquals("Result of the function: " + result, TASK_NAME, _token.getName());
		}

		// An internationalized text without content.
		setTitle(ResKey.text(BLANK));
		setTitleFunction("i18n -> $i18n");
		assertEquals(TASK_NAME, _token.getName());

		// No internationalized text at all.
		setTitle(null);
		assertEquals(TASK_NAME, _token.getName());
	}

	public void testNoTitleAndNoNodeName() {
		for (String name : new String[] { null, "" }) {
			inTx(() -> {
				_task.setName(name);
				return null;
			});
			assertTrue(StringServices.isEmpty(_token.getName()));
		}
	}

	/**
	 * A token may be at a node that is no task and therefore has no title at all.
	 */
	public void testNodeWithoutTitleAttributes() {
		StartEvent start = startEvent(_workflow);
		inTx(() -> {
			start.setName("Begin");
			_token.setNode(start);
			return null;
		});
		assertEquals("Begin", _token.getName());
	}

	private void setTitle(ResKey title) {
		inTx(() -> {
			_task.setTitleI18N(title);
			return null;
		});
	}

	private void setTitleFunction(String script) {
		inTx(() -> {
			_task.setTitleFunction(ExprStorageMapping.INSTANCE.getBusinessObject(script));
			return null;
		});
	}

	private String nameIn(Locale locale) {
		TLContext.getContext().setCurrentLocale(locale);
		return _token.getName();
	}

	private static StartEvent startEvent(Collaboration workflow) {
		for (Process process : workflow.getProcesses()) {
			for (Node node : process.getNodes()) {
				if (node instanceof StartEvent start) {
					return start;
				}
			}
		}
		throw new AssertionError("No start event.");
	}

	private static <T> T inTx(Supplier<T> operation) {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		try (Transaction tx = kb.beginTransaction()) {
			T result = operation.get();
			tx.commit();
			return result;
		}
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(
				new TestSuite(TestTokenName.class),
				TypeIndex.Module.INSTANCE,
				SearchBuilder.Module.INSTANCE,
				ExecutionEngine.Module.INSTANCE));
	}

}
