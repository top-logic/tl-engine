/*
 * SPDX-FileCopyrightText: 2017 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.meta.kbbased;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.element.structured.model.ANode;
import test.com.top_logic.element.structured.model.CContent;
import test.com.top_logic.element.structured.model.CNode;
import test.com.top_logic.element.structured.model.Part;
import test.com.top_logic.element.structured.model.PreloadTest;
import test.com.top_logic.element.structured.model.TestTypesFactory;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.knowledge.service.Branch;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.KnowledgeBaseException;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.WrapperHistoryUtils;
import com.top_logic.model.TLAssociation;
import com.top_logic.model.TLAssociationEnd;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

/**
 * The class {@link TestCompositeMetaAttribute} tests composition reference meta attributes.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
@SuppressWarnings("javadoc")
public class TestCompositeMetaAttribute extends BasicTestCase {

	public void testMultipleCompositionReferenceModifiable() throws KnowledgeBaseException {
		ANode root;
		CNode cReferrer;
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			TestTypesFactory factory = TestTypesFactory.getInstance();
			root = factory.getRootSingleton();
			cReferrer = newC(root, "referrer");
			tx.commit();
		}

		List<CContent> referenceList = cReferrer.getCompositeReferenceMultiModifiable();
		List<CContent> expectedReferences = new ArrayList<>();

		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			for (int i = 0; i < 100; i++) {
				CContent ref = newCContent();
				referenceList.add(ref);
				expectedReferences.add(ref);
				assertEquals(expectedReferences, referenceList);
			}
			tx.commit();
		}

		assertEquals(expectedReferences, referenceList);

		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			cReferrer.tDelete();
			tx.commit();
		}
		for (CContent node : expectedReferences) {
			assertFalse("Deleting referrer also deletes composites.", node.tHandle().isAlive());
		}
	}

	public void testMultipleCompositionReferenceModifiableRandomOrder() throws KnowledgeBaseException {
		ANode root;
		CNode cReferrer;
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			TestTypesFactory factory = TestTypesFactory.getInstance();
			root = factory.getRootSingleton();
			cReferrer = newC(root, "referrer");
			tx.commit();
		}

		List<CContent> referenceList = cReferrer.getCompositeReferenceMultiModifiable();
		List<CContent> expectedReferences = new ArrayList<>();


		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			Random r = new Random(2786);
			for (int i = 0; i < 100; i++) {
				CContent ref = newCContent();
				int insertIDX = r.nextInt(i + 1);
				referenceList.add(insertIDX, ref);
				expectedReferences.add(insertIDX, ref);
				assertEquals(expectedReferences, referenceList);
			}
			tx.commit();
		}

	}

	public void testCompositeListStoredInTarget() {
		ANode aNode;
		Part p1;
		Part p2;
		Part p3;
		Part p4;
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			aNode = newANode();
			p1 = newPart("p1");
			p2 = newPart("p2");
			p3 = newPart("p3");
			p4 = newPart("p4");
			tx.commit();
		}
		
		assertEquals(list(), aNode.getCompositeList1());
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			aNode.addCompositeList1(p1);
			assertEquals(list(p1), aNode.getCompositeList1());
			aNode.addCompositeList1(p2);
			assertEquals(list(p1, p2), aNode.getCompositeList1());
			aNode.removeCompositeList1(p3);
			assertEquals(list(p1, p2), aNode.getCompositeList1());
			aNode.removeCompositeList1(p1);
			assertEquals(list(p2), aNode.getCompositeList1());
			aNode.addCompositeList1(p1);
			assertEquals(list(p2, p1), aNode.getCompositeList1());
			aNode.setCompositeList1(list(p2, p1));
			assertEquals(list(p2, p1), aNode.getCompositeList1());
			aNode.setCompositeList1(list(p1, p2, p3));
			assertEquals(list(p1, p2, p3), aNode.getCompositeList1());
			aNode.setCompositeList1(list(p1));
			assertEquals(list(p1), aNode.getCompositeList1());
			aNode.setCompositeList1(list());
			assertEquals(list(), aNode.getCompositeList1());
			aNode.setCompositeList1(list(p2, p1));
			assertEquals(list(p2, p1), aNode.getCompositeList1());
			tx.commit();
		}
		assertEquals(list(p2, p1), aNode.getCompositeList1());
		assertEquals(set(aNode), p1.tReferers(TestTypesFactory.getCompositeList1ANodeAttr()));
		assertEquals(set(aNode), p2.tReferers(TestTypesFactory.getCompositeList1ANodeAttr()));
		assertEquals(set(), p3.tReferers(TestTypesFactory.getCompositeList1ANodeAttr()));

		List<Part> compositeList1 = aNode.getCompositeList1Modifiable();
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			compositeList1.clear();
			assertEquals(list(), aNode.getCompositeList1());
			compositeList1.add(p2);
			compositeList1.add(0, p1);
			assertEquals(list(p1, p2), compositeList1);
			aNode.addCompositeList1(p3);
			assertEquals(list(p1, p2, p3), compositeList1);
			compositeList1.add(1, p4);
			assertEquals(list(p1, p4, p2, p3), compositeList1);
			compositeList1.removeAll(list(p2, p4));
			assertEquals(list(p1, p3), compositeList1);
			tx.commit();
		}
		assertEquals(list(p1, p3), aNode.getCompositeList1());
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			aNode.tDelete();
			assertFalse(aNode.tValid());
			assertFalse(p1.tValid());
			assertFalse(p3.tValid());
			assertTrue(p2.tValid());
			assertTrue(p4.tValid());
			tx.rollback();
		}
		assertTrue(aNode.tValid());
		assertTrue(p1.tValid());
		assertTrue(p3.tValid());
		assertTrue(p2.tValid());
		assertTrue(p4.tValid());
		assertEquals(list(p1, p3), aNode.getCompositeList1());
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			aNode.tDelete();
			tx.commit();
		}
		assertFalse(aNode.tValid());
		assertFalse(p1.tValid());
		assertFalse(p3.tValid());
		assertTrue(p2.tValid());
		assertTrue(p4.tValid());
	}

	public void testTwoCompositeListStoredInTarget() {
		ANode aNode;
		Part p1;
		Part p2;
		Part p3;
		Part p4;
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			aNode = newANode();
			p1 = newPart("p1");
			p2 = newPart("p2");
			p3 = newPart("p3");
			p4 = newPart("p4");
			tx.commit();
		}
		assertEquals(list(), aNode.getCompositeList1());
		assertEquals(list(), aNode.getCompositeList2());
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			aNode.setCompositeList1(list(p1, p2));
			aNode.setCompositeList2(list(p3, p4));
			tx.commit();
		}
		List<Part> comp1 = aNode.getCompositeList1Modifiable();
		List<Part> comp2 = aNode.getCompositeList2Modifiable();
		assertEquals(list(p1, p2), comp1);
		assertEquals(list(p3, p4), comp2);
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			try {
				aNode.addCompositeList2(p1);
				fail(p1 + " already contained in a different composite attribute");
			} catch (Exception ex) {
				// expected.
			}
			try {
				comp2.add(p1);
				fail(p1 + " already contained in a different composite attribute");
			} catch (Exception ex) {
				// expected.
			}
			comp1.remove(p1);
			comp2.set(0, p1);
			tx.commit();
		}
		assertEquals(list(p2), aNode.getCompositeList1());
		assertEquals(list(p2), comp1);
		assertEquals(list(p1, p4), aNode.getCompositeList2());
		assertEquals(list(p1, p4), comp2);
		assertTrue(p3.tValid());
	
		assertEquals(null, p3.tContainer());
		assertEquals(null, p3.tContainerReference());
		assertEquals(aNode, p2.tContainer());
		assertEquals(TestTypesFactory.getCompositeList1ANodeAttr(), p2.tContainerReference());
		assertEquals(aNode, p1.tContainer());
		assertEquals(TestTypesFactory.getCompositeList2ANodeAttr(), p1.tContainerReference());
	}

	public void testCompositeSetStoredInTarget() {
		ANode aNode;
		Part p1;
		Part p2;
		Part p3;
		Part p4;
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			aNode = newANode();
			p1 = newPart("p1");
			p2 = newPart("p2");
			p3 = newPart("p3");
			p4 = newPart("p4");
			tx.commit();
		}

		assertEquals(set(), aNode.getCompositeSet1());
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			aNode.addCompositeSet1(p1);
			assertEquals(set(p1), aNode.getCompositeSet1());
			aNode.addCompositeSet1(p2);
			assertEquals(set(p1, p2), aNode.getCompositeSet1());
			aNode.removeCompositeSet1(p3);
			assertEquals(set(p1, p2), aNode.getCompositeSet1());
			aNode.removeCompositeSet1(p1);
			assertEquals(set(p2), aNode.getCompositeSet1());
			aNode.addCompositeSet1(p1);
			assertEquals(set(p2, p1), aNode.getCompositeSet1());
			aNode.setCompositeSet1(set(p2, p1));
			assertEquals(set(p2, p1), aNode.getCompositeSet1());
			aNode.setCompositeSet1(set());
			assertEquals(set(), aNode.getCompositeSet1());
			aNode.setCompositeSet1(set(p2, p1));
			assertEquals(set(p2, p1), aNode.getCompositeSet1());
			tx.commit();
		}
		assertEquals(set(p2, p1), aNode.getCompositeSet1());
		assertEquals(set(aNode), p1.tReferers(TestTypesFactory.getCompositeSet1ANodeAttr()));
		assertEquals(set(aNode), p2.tReferers(TestTypesFactory.getCompositeSet1ANodeAttr()));
		assertEquals(set(), p3.tReferers(TestTypesFactory.getCompositeSet1ANodeAttr()));

		Set<Part> compositeSet1 = aNode.getCompositeSet1Modifiable();
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			compositeSet1.clear();
			assertEquals(set(), aNode.getCompositeSet1());
			compositeSet1.addAll(list(p1, p2));
			assertEquals(set(p1, p2), compositeSet1);
			aNode.addCompositeSet1(p3);
			assertEquals(set(p1, p2, p3), compositeSet1);
			compositeSet1.add(p4);
			assertEquals(set(p1, p4, p2, p3), compositeSet1);
			compositeSet1.removeAll(list(p2, p4));
			assertEquals(set(p1, p3), compositeSet1);
			assertFalse(compositeSet1.remove(p2));
			assertEquals(set(p1, p3), compositeSet1);
			assertTrue(compositeSet1.remove(p3));
			assertEquals(set(p1), compositeSet1);
			assertTrue(compositeSet1.add(p3));
			assertEquals(set(p1, p3), compositeSet1);
			assertFalse(compositeSet1.add(p1));
			assertEquals(set(p1, p3), compositeSet1);
			tx.commit();
		}
		assertEquals(set(p1, p3), aNode.getCompositeSet1());
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			aNode.tDelete();
			assertFalse(aNode.tValid());
			assertFalse(p1.tValid());
			assertFalse(p3.tValid());
			assertTrue(p2.tValid());
			assertTrue(p4.tValid());
			tx.rollback();
		}
		assertTrue(aNode.tValid());
		assertTrue(p1.tValid());
		assertTrue(p3.tValid());
		assertTrue(p2.tValid());
		assertTrue(p4.tValid());
		assertEquals(set(p1, p3), aNode.getCompositeSet1());
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			aNode.tDelete();
			tx.commit();
		}
		assertFalse(aNode.tValid());
		assertFalse(p1.tValid());
		assertFalse(p3.tValid());
		assertTrue(p2.tValid());
		assertTrue(p4.tValid());
	}

	/** The container column alone identifies the parts, there is no column for the reference. */
	public void testCompositeSetWithoutReferenceColumn() {
		TestTypesFactory factory = TestTypesFactory.getInstance();
		PreloadTest first;
		PreloadTest second;
		PreloadTest p1;
		PreloadTest p2;
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			first = factory.createPreloadTest();
			second = factory.createPreloadTest();
			p1 = factory.createPreloadTest();
			p2 = factory.createPreloadTest();
			first.setCompositeSet(set(p1, p2));
			tx.commit();
		}

		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			Set<PreloadTest> parts = first.getCompositeSetModifiable();
			assertTrue(parts.remove(p1));
			assertFalse(parts.remove(p1));
			assertEquals(set(p2), parts);
			assertTrue(second.getCompositeSetModifiable().add(p1));
			tx.commit();
		}
		assertEquals(set(p2), first.getCompositeSet());
		assertEquals(set(p1), second.getCompositeSet());
	}

	public void testTwoCompositeSetStoredInTarget() {
		ANode aNode;
		Part p1;
		Part p2;
		Part p3;
		Part p4;
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			aNode = newANode();
			p1 = newPart("p1");
			p2 = newPart("p2");
			p3 = newPart("p3");
			p4 = newPart("p4");
			tx.commit();
		}
		assertEquals(set(), aNode.getCompositeSet1());
		assertEquals(set(), aNode.getCompositeSet2());
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			aNode.setCompositeSet1(set(p1, p2));
			aNode.setCompositeSet2(set(p3, p4));
			tx.commit();
		}
		Set<Part> comp1 = aNode.getCompositeSet1Modifiable();
		Set<Part> comp2 = aNode.getCompositeSet2Modifiable();
		assertEquals(set(p1, p2), comp1);
		assertEquals(set(p3, p4), comp2);
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			try {
				aNode.addCompositeSet2(p1);
				fail(p1 + " already contained in a different composite attribute");
			} catch (Exception ex) {
				// expected.
			}
			try {
				comp2.add(p1);
				fail(p1 + " already contained in a different composite attribute");
			} catch (Exception ex) {
				// expected.
			}
			comp1.remove(p1);
			comp2.remove(p3);
			comp2.add(p1);
			tx.commit();
		}
		assertEquals(set(p2), aNode.getCompositeSet1());
		assertEquals(set(p2), comp1);
		assertEquals(set(p1, p4), aNode.getCompositeSet2());
		assertEquals(set(p1, p4), comp2);
		assertTrue(p3.tValid());

		assertEquals(null, p3.tContainer());
		assertEquals(null, p3.tContainerReference());
		assertEquals(aNode, p2.tContainer());
		assertEquals(TestTypesFactory.getCompositeSet1ANodeAttr(), p2.tContainerReference());
		assertEquals(aNode, p1.tContainer());
		assertEquals(TestTypesFactory.getCompositeSet2ANodeAttr(), p1.tContainerReference());
	}

	public void testTwoCompositeStoredInTarget() {
		ANode aNode;
		Part p1;
		Part p3;
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			aNode = newANode();
			p1 = newPart("p1");
			p3 = newPart("p3");
			tx.commit();
		}
		assertEquals(null, aNode.getComposite1());
		assertEquals(null, aNode.getComposite2());
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			aNode.setComposite1(p1);
			aNode.setComposite2(p3);
			tx.commit();
		}
		assertEquals(p1, aNode.getComposite1());
		assertEquals(p3, aNode.getComposite2());
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			try {
				aNode.setComposite2(p1);
				fail(p1 + " already contained in a different composite attribute");
			} catch (Exception ex) {
				// expected.
			}
			aNode.setComposite1(null);
			aNode.setComposite2(p1);
			assertEquals(null, aNode.getComposite1());
			assertEquals(p1, aNode.getComposite2());
			tx.commit();
		}
		assertTrue(p3.tValid());

		assertEquals(null, p3.tContainer());
		assertEquals(null, p3.tContainerReference());
		assertEquals(aNode, p1.tContainer());
		assertEquals(TestTypesFactory.getComposite2ANodeAttr(), p1.tContainerReference());
	}

	public void testCompositeStoredInSource() {
		ANode aNode;
		Part p1;
		Part p3;
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			aNode = newANode();
			p1 = newPart("p1");
			p3 = newPart("p3");
			tx.commit();
		}
		assertEquals(null, aNode.getComposite());
		assertEquals(null, p1.tContainer());
		assertEquals(null, p1.tContainerReference());
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			aNode.setComposite(p1);
			tx.commit();
		}
		assertEquals(p1, aNode.getComposite());
		assertEquals(aNode, p1.tContainer());
		assertEquals(TestTypesFactory.getCompositeANodeAttr(), p1.tContainerReference());
	}

	/**
	 * An object in a branch has the container of the same branch, for each kind of storage of the
	 * composition.
	 */
	public void testContainerInBranch() {
		if (!PersistencyLayer.getKnowledgeBase().getMORepository().multipleBranches()) {
			// This test uses branches, but there is no multiple branch support.
			return;
		}

		CNode linkContainer;
		CContent inLink;
		ANode aNode;
		Part inTarget;
		Part inSource;
		Part withoutContainer;
		Revision revision;
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			linkContainer = newC(TestTypesFactory.getInstance().getRootSingleton(), "branched");
			inLink = newCContent();
			linkContainer.getCompositeReferenceMultiModifiable().add(inLink);
			aNode = newANode();
			inTarget = newPart("inTarget");
			aNode.setCompositeList1(list(inTarget));
			inSource = newPart("inSource");
			aNode.setComposite(inSource);
			withoutContainer = newPart("withoutContainer");
			tx.commit();
			revision = tx.getCommitRevision();
		}

		Branch branch = HistoryUtils.createBranch(HistoryUtils.getTrunk(), revision);

		assertBranchContainer(branch, linkContainer, inLink);
		assertBranchContainer(branch, aNode, inTarget);
		assertBranchContainer(branch, aNode, inSource);
		assertNull(inBranch(branch, withoutContainer).tContainer());
		assertNull(inBranch(branch, withoutContainer).tContainerReference());

		Revision branched = HistoryUtils.getLastRevision();
		inContextBranch(branch, () -> {
			try (Transaction tx =
				kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
				inBranch(branch, aNode).setCompositeList1(list(inBranch(branch, withoutContainer)));
				tx.commit();
			}
		});

		assertBranchContainer(branch, aNode, withoutContainer, inTarget.tContainerReference());
		assertNull(inBranch(branch, inTarget).tContainer());
		assertEquals("The trunk is unchanged.", aNode, inTarget.tContainer());
		assertNull("The trunk is unchanged.", withoutContainer.tContainer());
		assertEquals("The history of the branch is unchanged.",
			WrapperHistoryUtils.getWrapper(branch, branched, aNode),
			WrapperHistoryUtils.getWrapper(branch, branched, inTarget).tContainer());
	}

	/** A composition that exists only in the model of a branch is considered there. */
	public void testContainerInCompositionOfBranch() {
		if (!PersistencyLayer.getKnowledgeBase().getMORepository().multipleBranches()) {
			// This test uses branches, but there is no multiple branch support.
			return;
		}

		Part part;
		ANode aNode;
		Revision revision;
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			aNode = newANode();
			part = newPart("part");
			tx.commit();
			revision = tx.getCommitRevision();
		}
		Branch branch = HistoryUtils.createBranch(HistoryUtils.getTrunk(), revision);
		ANode branchNode = inBranch(branch, aNode);
		Part branchPart = inBranch(branch, part);
		assertNull(branchPart.tContainer());

		inContextBranch(branch, () -> {
			try (Transaction tx =
				kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
				TLClass containerType = (TLClass) branchNode.tType();
				TLAssociation association = TLModelUtil.addAssociation(containerType.getModule(), "BranchParts");
				TLModelUtil.addEnd(association, "container", containerType);
				TLAssociationEnd end = TLModelUtil.addEnd(association, "branchParts", branchPart.tType());
				end.setComposite(true);
				TLReference reference = TLModelUtil.addReference(containerType, "branchParts", end);
				branchNode.tUpdate(reference, branchPart);

				assertEquals(branchNode, branchPart.tContainer());
				assertEquals(reference, branchPart.tContainerReference());
				tx.commit();
			}
		});

		assertEquals(branchNode, branchPart.tContainer());
		assertNull(part.tContainer());
	}

	private static void assertBranchContainer(Branch branch, TLObject container, TLObject part) {
		assertBranchContainer(branch, container, part, part.tContainerReference());
	}

	private static void assertBranchContainer(Branch branch, TLObject container, TLObject part,
			TLReference reference) {
		assertNotNull(reference);
		TLObject branchPart = inBranch(branch, part);
		assertNotSame(part, branchPart);
		assertEquals(inBranch(branch, container), branchPart.tContainer());
		assertEquals(inBranch(branch, reference), branchPart.tContainerReference());
	}

	private static <T extends TLObject> T inBranch(Branch branch, T object) {
		return WrapperHistoryUtils.getWrapper(branch, object);
	}

	private static void inContextBranch(Branch branch, Runnable action) {
		Branch before = HistoryUtils.setContextBranch(branch);
		try {
			action.run();
		} finally {
			HistoryUtils.setContextBranch(before);
		}
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	private ANode newANode() {
		ANode aNode = TestTypesFactory.getInstance().createANode();
		return aNode;
	}

	private Part newPart(String name) {
		Part part = TestTypesFactory.getInstance().createPart();
		part.setName(name);
		return part;
	}

	private CContent newCContent() {
		CContent cContent = TestTypesFactory.getInstance().createCContent();
		return cContent;
	}

	private CNode newC(ANode root, String name) {
		CNode c1 = (CNode) root.createChild(name, CNode.C_NODE_TYPE);
		return c1;
	}

	/**
	 * a cumulative {@link Test} for all Tests in {@link TestCompositeMetaAttribute}.
	 */
	public static Test suite() {
		return KBSetup.withAndWithoutBranches(TestCompositeMetaAttribute::kbTest);
	}

	private static Test kbTest() {
		Test t = new TestSuite(TestCompositeMetaAttribute.class);
		t = ServiceTestSetup.createSetup(t, ModelService.Module.INSTANCE);
		t = KBSetup.getKBTest(t, KBSetup.DEFAULT_KB);
		return t;
	}
}
