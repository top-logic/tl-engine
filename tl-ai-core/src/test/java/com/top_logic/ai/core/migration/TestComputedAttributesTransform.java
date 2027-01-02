/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.migration;

import junit.framework.Test;

import test.com.top_logic.knowledge.service.db2.migration.processor.AbstractStorageTransformTest;

/**
 * Test of the transformation that replaces the navigation steps of the computed attributes of
 * module <code>tl-ai-core</code> in the stored model.
 */
@SuppressWarnings("javadoc")
public class TestComputedAttributesTransform extends AbstractStorageTransformTest {

	@Override
	protected String getTransform() {
		return "/WEB-INF/kbase/migration/tl-ai-core/Ticket_31106_computed_attributes.transform.xslt";
	}

	public void testMethods() throws Exception {
		assertMethodReplaced("com.top_logic.ai.core.mcp.McpSignInConnectionImpl#connectionName()",
			implementation("com.top_logic.ai.core.mcp.McpSignInNameStorage"));
		assertMethodReplaced("com.top_logic.ai.core.mcp.McpSignInConnectionImpl#connectionKind()",
			implementation("com.top_logic.ai.core.mcp.McpSignInKindStorage"));
		assertMethodReplaced("com.top_logic.ai.core.mcp.McpSignInConnectionImpl#getPerson()",
			query("x -&gt; $x.get(`tl.ai.mcp:McpSignIn#person`)"));
		assertMethodReplaced("com.top_logic.ai.core.mcp.McpSignInConnectionImpl#getCreatedAt()",
			query("x -&gt; $x.get(`tl.ai.mcp:McpSignIn#createdAt`)"));
	}


	public void testForeignComputation() throws Exception {
		assertUnchanged("<method-call method=\"test.app.MyType#getValue()\"/>", "test.app.MyType#getValue()");
		assertUnchanged("<get-value attribute=\"myAttribute\"/>", "myAttribute");
	}

	public static Test suite() {
		return suite(TestComputedAttributesTransform.class);
	}

}
