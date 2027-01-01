/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.bpe.model.migration;

import junit.framework.Test;

import test.com.top_logic.knowledge.service.db2.migration.processor.AbstractStorageTransformTest;

/**
 * Test of the transformation that replaces the navigation steps of the computed attributes of
 * module <code>tl-bpe</code> in the stored model.
 */
@SuppressWarnings("javadoc")
public class TestComputedAttributesTransform extends AbstractStorageTransformTest {

	@Override
	protected String getTransform() {
		return "/WEB-INF/kbase/migration/tl-bpe/Ticket_31106_computed_attributes.transform.xslt";
	}

	public void testMethods() throws Exception {
		assertMethodReplaced("com.top_logic.bpe.execution.model.impl.ProcessExecutionImpl#calculateUserRelevantTokens()",
			implementation("com.top_logic.bpe.execution.model.storage.ProcessExecutionUserRelevantTokensStorage"));
		assertMethodReplaced("com.top_logic.bpe.execution.model.impl.ProcessExecutionImpl#calculateDurationInMinutes()",
			implementation("com.top_logic.bpe.execution.model.storage.ProcessExecutionDurationStorage"));
		assertMethodReplaced("com.top_logic.bpe.execution.model.impl.ProcessExecutionImpl#calculateCreatedBy()",
			implementation("com.top_logic.bpe.execution.model.storage.ProcessExecutionCreatedByStorage"));
		assertMethodReplaced("com.top_logic.bpe.execution.model.impl.ProcessExecutionImpl#calculateCreatedByContact()",
			implementation("com.top_logic.bpe.execution.model.storage.ProcessExecutionCreatedByContactStorage"));
		assertMethodReplaced("com.top_logic.bpe.execution.model.impl.TokenImpl#tCreationDate()",
			implementation("com.top_logic.element.meta.kbbased.storage.CreationDateStorage"));
		assertMethodReplaced("com.top_logic.bpe.execution.model.impl.TokenImpl#calculateUserRelevant()",
			implementation("com.top_logic.bpe.execution.model.storage.TokenUserRelevantStorage"));
		assertMethodReplaced("com.top_logic.bpe.execution.model.impl.TokenImpl#calculateActive()",
			implementation("com.top_logic.bpe.execution.model.storage.TokenActiveStorage"));
		assertMethodReplaced("com.top_logic.bpe.execution.model.impl.TokenImpl#calculateDurationInMinutes()",
			implementation("com.top_logic.bpe.execution.model.storage.TokenDurationStorage"));
		assertMethodReplaced("com.top_logic.bpe.execution.model.impl.TokenImpl#getCreated()",
			implementation("com.top_logic.element.meta.kbbased.storage.CreationDateStorage"));
	}

	/**
	 * The attributes are deleted by a later step of the migration.
	 */
	public void testDeletedAttributes() throws Exception {
		assertMethodReplaced("com.top_logic.bpe.execution.model.impl.TokenImpl#calculateLabel()",
			"");
		assertMethodReplaced("com.top_logic.bpe.execution.model.impl.TokenImpl#calculateDynamicActors()",
			"");
		assertMethodReplaced("com.top_logic.bpe.bpml.model.impl.TimerEventDefinitionImpl#calculateDelayInMillis()",
			"");
	}


	public void testForeignComputation() throws Exception {
		assertUnchanged("<method-call method=\"test.app.MyType#getValue()\"/>", "test.app.MyType#getValue()");
		assertUnchanged("<get-value attribute=\"myAttribute\"/>", "myAttribute");
	}

	public static Test suite() {
		return suite(TestComputedAttributesTransform.class);
	}

}
