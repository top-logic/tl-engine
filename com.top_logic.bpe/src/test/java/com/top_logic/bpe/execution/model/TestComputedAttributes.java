/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.bpe.execution.model;

import static com.top_logic.element.model.storage.ComputedAttributeChecks.*;

import java.util.Set;
import java.util.function.Supplier;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.bpe.bpml.BPMLDefinitions;
import com.top_logic.bpe.bpml.model.Collaboration;
import com.top_logic.bpe.bpml.model.Node;
import com.top_logic.bpe.bpml.model.Process;
import com.top_logic.bpe.bpml.model.StartEvent;
import com.top_logic.bpe.execution.engine.ExecutionEngine;
import com.top_logic.bpe.execution.engine.ProcessExecutions;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.search.expr.config.SearchBuilder;

/**
 * Test of the computed attributes of {@link ProcessExecution} and {@link Token}: each has the value
 * of the Java method it stands for and is empty for an object of another implementation class.
 */
public class TestComputedAttributes extends BasicTestCase {

	private Collaboration _workflow;

	private ProcessExecution _execution;

	private Token _token;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_workflow = inTx(() -> BPMLDefinitions.createCollaboration("Computed attributes"));
		_execution = inTx(() -> {
			ProcessExecution result = TlBpeExecutionFactory.getInstance().createProcessExecution();
			ProcessExecutions.initialize(result, startEvent(_workflow));
			return result;
		});
		_token = ProcessExecutions.startTask(_execution);
	}

	@Override
	protected void tearDown() throws Exception {
		inTx(() -> {
			_execution.tDelete();
			_workflow.tDelete();
			return null;
		});
		super.tearDown();
	}

	/** The attributes of a running process. */
	public void testProcessExecution() {
		assertEquals(Set.of(_token), _execution.calculateUserRelevantTokens());
		assertComputed(_execution.calculateUserRelevantTokens(), _execution,
			ProcessExecution.USER_RELEVANT_TOKENS_ATTR);
		assertComputed(_execution.calculateDurationInMinutes(), _execution, ProcessExecution.DURATION_IN_MINUTES_ATTR);
		assertComputed(_execution.calculateCreatedBy(), _execution, ProcessExecution.CREATED_BY_ATTR);
		assertComputed(_execution.calculateCreatedByContact(), _execution, ProcessExecution.CREATED_BY_CONTACT_ATTR);
	}

	/** The attributes of an active token. */
	public void testToken() {
		assertTrue(_token.calculateActive());
		assertComputed(_token.calculateActive(), _token, Token.ACTIVE_ATTR);
		assertTrue(_token.calculateUserRelevant());
		assertComputed(_token.calculateUserRelevant(), _token, Token.USER_RELEVANT_ATTR);
		assertComputed(_token.calculateDurationInMinutes(), _token, Token.DURATION_IN_MINUTES_ATTR);
		assertNotNull(_token.tCreationDate());
		assertComputed(_token.tCreationDate(), _token, Token.START_DATE_ATTR);
	}

	/** An attribute computed with the Java API is empty for an object without that API. */
	public void testEmptyForOtherImplementation() {
		assertEquals(7, checkEmptyForOtherImplementation("tl.bpe.execution"));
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
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			T result = operation.get();
			tx.commit();
			return result;
		}
	}

	/** The suite of tests to perform. */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(
				new TestSuite(TestComputedAttributes.class),
				TypeIndex.Module.INSTANCE,
				SearchBuilder.Module.INSTANCE,
				ExecutionEngine.Module.INSTANCE));
	}

}
