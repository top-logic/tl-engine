/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.demo.react;

import java.io.IOException;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.bpe.bpml.WorkflowUpdateCheck;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.model.search.expr.config.SearchBuilder;

/**
 * Test that the workflows of this application are not changed by an update from their own diagram or
 * file.
 *
 * @see WorkflowUpdateCheck
 */
@SuppressWarnings("javadoc")
public class TestDemoReactWorkflowUpdate extends BasicTestCase {

	public void testWorkflows() throws IOException {
		assertTrue(WorkflowUpdateCheck.checkAll("src/main/webapp/WEB-INF/workflow") >= 1);
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(
				new TestSuite(TestDemoReactWorkflowUpdate.class),
				TypeIndex.Module.INSTANCE,
				SearchBuilder.Module.INSTANCE));
	}

}
