/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.demo;

import java.io.IOException;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.bpe.bpml.WorkflowUpdateCheck;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.bpe.execution.model.TlBpeExecutionFactory;
import com.top_logic.element.meta.TypeSpec;
import com.top_logic.model.TLClass;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

/**
 * Test that the workflows of this application are not changed by an update from their own diagram or
 * file.
 *
 * @see WorkflowUpdateCheck
 */
@SuppressWarnings("javadoc")
public class TestDemoWorkflowUpdate extends BasicTestCase {

	public void testWorkflows() throws IOException {
		// The scripted test of this workflow creates its type before the import.
		WorkflowUpdateCheck.inTransaction(() -> {
			TLClass type = TLModelUtil.addClass(ModelService.getApplicationModel().getModule("test.process"), "Document");
			type.getGeneralizations().add(TlBpeExecutionFactory.getProcessExecutionType());
			for (String attribute : List.of("standardProcess", "edgeProcess", "automaticUpdate1", "automaticUpdate2",
				"reviewUpdate", "userUpdate")) {
				TLModelUtil.addProperty(type, attribute, TLModelUtil.findType(TypeSpec.BOOLEAN_TYPE));
			}
			for (String attribute : List.of("name", "description", "reviewComment", "reviseComment")) {
				TLModelUtil.addProperty(type, attribute, TLModelUtil.findType(TypeSpec.STRING_TYPE));
			}
			return null;
		});
		assertTrue(WorkflowUpdateCheck.checkAll("src/main/webapp/WEB-INF/workflow", "src/test/java") >= 15);
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(
				new TestSuite(TestDemoWorkflowUpdate.class),
				TypeIndex.Module.INSTANCE,
				SearchBuilder.Module.INSTANCE));
	}

}
