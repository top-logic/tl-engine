/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.knowledge.service.db2;

import static com.top_logic.knowledge.search.ExpressionFactory.*;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.db.schema.BranchLastSetup;

import com.top_logic.basic.config.Decision;
import com.top_logic.basic.db.schema.setup.config.SchemaConfiguration;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.search.RevisionQuery;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.Transaction;

/**
 * Test which queries of the knowledge base that search with a list of identifiers use an index on
 * H2, depending on {@link SchemaConfiguration#getBranchLast()}.
 *
 * <p>
 * H2 uses an <code>IN</code> list for an index lookup only if the list values are given for the
 * first column of the index, or if all index columns before it are fixed by an equality condition.
 * The test captures the SQL the knowledge base generates (from H2's query statistics) and analyzes
 * its execution with <code>EXPLAIN ANALYZE</code>: with the branch last, only the matching rows are
 * read. With the branch column in front of the index, this holds only for a query that compares the
 * branch with a single value. A query that has the branch within the row values of the
 * <code>IN</code> list scans the whole table.
 * </p>
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class TestBranchLastH2IndexUsage extends AbstractDBKnowledgeBaseTest {

	/** Number of objects in the tables. */
	private static final int OBJECT_COUNT = 300;

	/** Number of objects in the identifier lists of the analyzed queries. */
	private static final int SELECTED_COUNT = 20;

	/** Value of {@link #A2_NAME} that marks the objects selected for the bulk load. */
	private static final String SELECTED = "selected";

	private List<KnowledgeObject> _selected;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		Transaction tx = begin();
		_selected = new ArrayList<>();
		for (int n = 0; n < OBJECT_COUNT; n++) {
			KnowledgeObject b = newB(getName() + "-b" + n);
			newAB(b, newD(getName() + "-d" + n));
			if (n % (OBJECT_COUNT / SELECTED_COUNT) == 0) {
				b.setAttributeValue(A2_NAME, SELECTED);
				_selected.add(b);
			}
		}
		commit(tx);
		assertEquals(SELECTED_COUNT, _selected.size());
	}

	@Override
	protected void tearDown() throws Exception {
		_selected = null;
		super.tearDown();
	}

	/**
	 * The search for the referrers of a list of objects, e.g. when deleting objects.
	 */
	public void testReferrerSearch() throws SQLException {
		if (!isH2()) {
			return;
		}

		try (H2QueryPlans plans = new H2QueryPlans(kb().getConnectionPool())) {
			List<KnowledgeItem> referers =
				kb().getAnyReferer(Revision.CURRENT, _selected.get(0).tTable(), _selected, null, KnowledgeItem.class);
			assertEquals(SELECTED_COUNT, referers.size());

			String plan = plans.explain(sql -> sql.startsWith("SELECT") && sql.contains("FROM \"AB\"")
				&& sql.contains("\"SOURCE_ID\") IN ("));
			assertIndexUsage(plan, "SOURCE_ID");
		}
	}

	/**
	 * Loading the data of objects found by a search, given as list of their identifiers.
	 */
	public void testBulkLoad() throws SQLException {
		if (!isH2()) {
			return;
		}

		// Objects of a historic revision are not in the cache and must be loaded.
		long revision = lastRevision().getCommitNumber();
		try (H2QueryPlans plans = new H2QueryPlans(kb().getConnectionPool())) {
			RevisionQuery<KnowledgeObject> query =
				queryUnresolved(filter(allOf(B_NAME), eqBinary(attribute(A_NAME, A2_NAME), literal(SELECTED))));
			List<KnowledgeObject> loaded = kb().search(query, revisionArgs().setRequestedRevision(revision));
			assertEquals(SELECTED_COUNT, loaded.size());

			String plan = plans.explain(sql -> sql.startsWith("SELECT") && sql.contains("FROM \"B\"")
				&& sql.contains("\"IDENTIFIER\" IN ("));
			assertIndexUsage(plan, "IDENTIFIER");
		}
	}

	private void assertIndexUsage(String plan, String listColumn) {
		String indexCondition = H2QueryPlans.indexCondition(plan);
		int scanCount = H2QueryPlans.scanCount(plan);

		boolean branchFixed = plan.contains("(\"BRANCH\" = ");
		if (kb().getMORepository().branchLast() || branchFixed) {
			assertTrue("Identifier list not used as index condition: " + plan,
				indexCondition.contains(listColumn + " IN("));
			assertTrue("Table scanned instead of index lookup (scan count " + scanCount + "): " + plan,
				scanCount <= 2 * SELECTED_COUNT + 1);
		} else {
			assertFalse("Identifier list unexpectedly used as index condition: " + plan,
				indexCondition.contains(listColumn + " IN("));
			assertTrue("Expected a table scan (scan count " + scanCount + "): " + plan,
				scanCount >= OBJECT_COUNT);
		}
	}

	private boolean isH2() throws SQLException {
		return H2QueryPlans.isSupported(kb().getConnectionPool());
	}

	/**
	 * Suite of {@link TestBranchLastH2IndexUsage}.
	 */
	public static Test suite() {
		TestSuite suite = new TestSuite(TestBranchLastH2IndexUsage.class.getName());
		suite.addTest(new BranchLastSetup(suiteDefaultDB(TestBranchLastH2IndexUsage.class), Decision.FALSE));
		suite.addTest(new BranchLastSetup(suiteDefaultDB(TestBranchLastH2IndexUsage.class), Decision.TRUE));
		return suite;
	}

}
