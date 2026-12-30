/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.db2;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.db.model.DBSchemaFactory;
import com.top_logic.basic.db.model.DBTable;
import com.top_logic.basic.db.model.util.DBSchemaUtils;
import com.top_logic.basic.db.schema.setup.config.SchemaConfiguration;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.PersistencyLayer;

/**
 * Test of the branch support of an application without own configuration, and of an application
 * using {@link BranchSupport#MULTIPLE_BRANCHES_CONFIG}.
 *
 * @see SchemaConfiguration#hasMultipleBranches()
 */
public class TestMultipleBranchesConfig extends BasicTestCase {

	private final boolean _multipleBranches;

	/**
	 * Creates a {@link TestMultipleBranchesConfig}.
	 *
	 * @param multipleBranches
	 *        Whether the application of the test supports multiple branches.
	 */
	public TestMultipleBranchesConfig(boolean multipleBranches) {
		super("testBranchSupport");
		_multipleBranches = multipleBranches;
	}

	/**
	 * The configured type system, the knowledge base and its tables have the expected branch support.
	 */
	public void testBranchSupport() throws Exception {
		DBKnowledgeBase kb = (DBKnowledgeBase) PersistencyLayer.getKnowledgeBase();
		assertEquals(_multipleBranches, KBUtils.getSchemaConfig(kb.getConfiguration()).getConfig().hasMultipleBranches());
		assertEquals(_multipleBranches, kb.getMORepository().multipleBranches());

		DBTable flexData = DBSchemaUtils.extractTable(kb.getConnectionPool(), DBSchemaFactory.createDBSchema(),
			AbstractFlexDataManager.FLEX_DATA_DB_NAME);
		assertEquals(_multipleBranches, flexData.getColumn(BasicTypes.BRANCH_DB_NAME) != null);
	}

	/**
	 * Suite of {@link TestMultipleBranchesConfig}.
	 */
	public static Test suite() {
		TestSuite suite = new TestSuite(TestMultipleBranchesConfig.class.getName());
		suite.addTest(kbTest(false));
		suite.addTest(KBSetup.withBranches(kbTest(true)));
		return suite;
	}

	private static Test kbTest(boolean multipleBranches) {
		return KBSetup.getSingleKBTest(new TestMultipleBranchesConfig(multipleBranches));
	}

}
