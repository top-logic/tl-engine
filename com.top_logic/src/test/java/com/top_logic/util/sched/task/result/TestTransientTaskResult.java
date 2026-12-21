/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.result;

import java.io.File;
import java.util.Date;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.util.sched.model.TaskTestUtil;

import com.top_logic.basic.util.ResKey;
import com.top_logic.util.sched.task.Task;
import com.top_logic.util.sched.task.result.TaskResult.ResultType;

/**
 * Test of {@link TransientTaskResult#copyOf(TaskResult)}.
 */
@SuppressWarnings("javadoc")
public class TestTransientTaskResult extends TestCase {

	public void testCopyHoldsValues() {
		Task task = TaskTestUtil.createInstance(TaskTestUtil.createTaskImplConfig("copied"));
		Date start = new Date(1000);
		Date end = new Date(3000);
		TransientTaskResult original = new TransientTaskResult(task, ResultType.WARNING,
			ResKey.forTest("message"), start, end, new IllegalStateException("broken"));
		original.setLogFile(new File("run.log"));
		original.addWarning("first");
		original.addWarning("second");

		TransientTaskResult copy = TransientTaskResult.copyOf(original);

		assertNotSame(original, copy);
		assertSame(task, copy.getTask());
		assertEquals(ResultType.WARNING, copy.getResultType());
		assertEquals(ResKey.forTest("message"), copy.getMessage());
		assertEquals(start, copy.getStartDate());
		assertEquals(end, copy.getEndDate());
		assertEquals(Long.valueOf(2000), copy.getDuration());
		assertEquals(original.getExceptionDump(), copy.getExceptionDump());
		assertTrue(copy.getExceptionDump().contains("broken"));
		assertEquals(original.getClusterNode(), copy.getClusterNode());
		assertEquals(new File("run.log"), copy.getLogFile());
		assertTrue(copy.hasWarnings());
		assertEquals(List.of("first", "second"), copy.getWarnings());
	}

	public void testCopyIsIndependent() {
		Task task = TaskTestUtil.createInstance(TaskTestUtil.createTaskImplConfig("independent"));
		TransientTaskResult original = new TransientTaskResult(task, ResultType.SUCCESS,
			ResKey.forTest("message"), new Date(1000), null);

		TransientTaskResult copy = TransientTaskResult.copyOf(original);
		assertFalse(copy.hasWarnings());
		assertNull(copy.getLogFile());
		assertNull(copy.getDuration());

		original.addWarning("later");
		original.setLogFile(new File("later.log"));
		assertFalse(copy.hasWarnings());
		assertNull(copy.getLogFile());

		copy.addWarning("own");
		assertEquals(List.of("later"), original.getWarnings());
	}

	public static Test suite() {
		return TLTestSetup.createTLTestSetup(new TestSuite(TestTransientTaskResult.class));
	}

}
