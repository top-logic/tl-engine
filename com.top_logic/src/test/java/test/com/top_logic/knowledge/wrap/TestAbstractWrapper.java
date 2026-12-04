/*
 * SPDX-FileCopyrightText: 2007 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.knowledge.wrap;

import junit.framework.Test;
import junit.framework.TestSuite;
import junit.textui.TestRunner;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.knowledge.dummy.DummyKnowledgeObject;
import test.com.top_logic.knowledge.service.AbstractKnowledgeBaseTest;
import test.com.top_logic.knowledge.service.KBTestMeta;

import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.base.security.device.interfaces.AuthenticationDevice;
import com.top_logic.basic.Logger;
import com.top_logic.basic.col.ObjectFlag;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.objects.identifier.ObjectReference;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.AbstractWrapper;
import com.top_logic.knowledge.wrap.Wrapper;
import com.top_logic.knowledge.wrap.WrapperHistoryUtils;
import com.top_logic.knowledge.wrap.exceptions.WrapperRuntimeException;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.util.TLContextManager;

/**
 * The TestAbstractWrapper tests the equals and hashcode methods.
 * 
 * @author  Thomas Dickhut
 */
public class TestAbstractWrapper extends AbstractKnowledgeBaseTest {

	public void testEquals() throws Exception {
		KnowledgeObject item = DummyKnowledgeObject.item("id");
		Wrapper wrapper = new TestWrapper("name", item);
		Wrapper wrapperClone = new TestWrapper("name", item);
		Wrapper wrapperOtherName = new TestWrapper("otherName", item);
        
        // Equal wrappers
        assertEquals(wrapper, wrapperClone);
        assertEquals(wrapper.hashCode(), wrapperClone.hashCode());
        
        assertEquals(wrapper, wrapperOtherName);
        assertEquals(wrapper.hashCode(), wrapperOtherName.hashCode());
        
        // Unequal wrappers
		Wrapper wrapperWrong = new TestWrapper("name", DummyKnowledgeObject.item("otherId"));
        assertFalse(wrapper.equals(wrapperWrong));
        assertFalse(wrapperWrong.equals(wrapper));
        assertFalse(wrapper.equals(null));
        assertFalse(wrapperWrong.equals(null));
    }
    
	public void testModifier() throws Exception {
		if (!kb().getHistoryManager().hasHistory()) {
			// This test test lifecycle attributes which only works with history.
			return;
		}
		PersonManager pm = PersonManager.getManager();
		final Person p1;
		{
			Transaction tx = begin();
			p1 = createPerson(pm, "p1");
			tx.commit();
		}

		final ObjectFlag<TestBWrapper> wrapper = new ObjectFlag<>(null);
		final ObjectFlag<Revision> createRev = new ObjectFlag<>(null);

		// P1 creates object
		inThread(new Execution() {

			@Override
			public void run() throws Exception {
				TLContextManager.<Void, Exception, RuntimeException> inPersonContext(p1, () -> {
					Transaction tx = begin();
					KnowledgeObject o1 = kb().createKnowledgeObject(KBTestMeta.TEST_B);
					wrapper.set(new TestBWrapper(o1));
					tx.commit();
					createRev.set(tx.getCommitRevision());
					return null;
				});
			}
		});

		// make change visible in this session
		updateSessionRevision();

		// Create person <b>after</p> creation of object
		final Person p2;
		{
			Transaction tx = begin();
			p2 = createPerson(pm, "p2");
			tx.commit();
		}
		final ObjectFlag<Revision> changeRev = new ObjectFlag<>(null);

		inThread(new Execution() {

			@Override
			public void run() throws Exception {
				TLContextManager.<Void, Exception, RuntimeException> inPersonContext(p2, () -> {
					Transaction tx = begin();
					wrapper.get().setValue(KBTestMeta.TEST_B_NAME, "change");
					tx.commit();
					changeRev.set(tx.getCommitRevision());
					return null;
				});
			}
		});

		// make change visible in this session
		updateSessionRevision();

		Wrapper p1InCreate = WrapperHistoryUtils.getWrapper(createRev.get(), p1);
		Wrapper p2InChange = WrapperHistoryUtils.getWrapper(changeRev.get(), p2);

		assertEquals(p1InCreate, wrapper.get().tCreator());
		assertNotNull("Ticket #18489: Modifier must not be fetched in create revision.", wrapper.get().tLastModifier());
		assertEquals(p2InChange, wrapper.get().tLastModifier());

		// Delete the test accounts.
		{
			Transaction tx = begin();
			p1.tDelete();
			p2.tDelete();
			tx.commit();
		}
		assertEquals(p1InCreate, wrapper.get().tCreator());
		assertEquals(p2InChange, wrapper.get().tLastModifier());
	}

	public void testLifeCycle() {
        final Person p1;
        final Person p2;
        
        // Create two test persons.
		PersonManager pm = PersonManager.getManager();
		{
			Transaction tx = begin();
			p1 = createPerson(pm, "p1");
			p2 = createPerson(pm, "p2");
			tx.commit();
		}
		
		final TestBWrapper[] w1 = { null };
		final Revision[] r1 = {null};
		
		// Create object on behalf of p1:
		inThread(new Execution() {
			@Override
			public void run() throws Exception {
				TLContextManager.<Void, Exception, RuntimeException> inPersonContext(p1, () -> {
					// On behalf of p1.
					Transaction tx = begin();
					{
						KnowledgeObject o1 = kb().createKnowledgeObject(KBTestMeta.TEST_B);
						w1[0] = new TestBWrapper(o1);
					}
					tx.commit();

					r1[0] = tx.getCommitRevision();
					return null;
				});
			}
		});
		assertFalse("Session has an old revision. Objects created in other session must not be visible.",
			w1[0].tValid());
		updateSessionRevision();
		assertTrue(w1[0].tValid());
		
		ObjectReference p1Id = WrapperHistoryUtils.getUnversionedIdentity(p1);
		ObjectReference p2Id = WrapperHistoryUtils.getUnversionedIdentity(p2);
		
		// Test that creator and modifier are equivalent to p1.
		assertEquals(p1Id, WrapperHistoryUtils.getUnversionedIdentity(w1[0].tCreator()));
		assertEquals(p1Id, WrapperHistoryUtils.getUnversionedIdentity(w1[0].tLastModifier()));
		assertTrue(w1[0].tCreator().isAlive());
		assertTrue(w1[0].tLastModifier().isAlive());
		
		// Modify object on behalf of p1:
		inThread(new Execution() {
			@Override
			public void run() throws Exception {
				TLContextManager.<Void, Exception, RuntimeException> inPersonContext(p2, () -> {
					// On behalf of p2.
					Transaction tx = begin();
					{
						w1[0].setInteger(KBTestMeta.TEST_B_INT, Integer.valueOf(42));
					}
					tx.commit();
					return null;
				});
			}
		});

		// Test that modifier has changed to p2 after update.
		assertEquals("Must not see future changes.", p1Id,
			WrapperHistoryUtils.getUnversionedIdentity(w1[0].tLastModifier()));
		updateSessionRevision();
		assertEquals(p1Id, WrapperHistoryUtils.getUnversionedIdentity(w1[0].tCreator()));
		assertEquals(p2Id, WrapperHistoryUtils.getUnversionedIdentity(w1[0].tLastModifier()));
		assertTrue(w1[0].tCreator().isAlive());
		assertTrue(w1[0].tLastModifier().isAlive());
		
		// Test that creator and modifier in historic version are still both p1.
		boolean versioningSupport = kb().getHistoryManager().hasHistory();
		if (versioningSupport) {
			Wrapper w1R1 = WrapperHistoryUtils.getWrapper(r1[0], w1[0]);
			assertEquals(p1Id, WrapperHistoryUtils.getUnversionedIdentity(w1R1.tCreator()));
			assertEquals(p1Id, WrapperHistoryUtils.getUnversionedIdentity(w1R1.tLastModifier()));
			assertTrue(w1[0].tCreator().isAlive());
			assertTrue(w1[0].tLastModifier().isAlive());
		}
		
		// Delete the test accounts.
		{
			Transaction tx = begin();
			p1.tDelete();
			p2.tDelete();
			tx.commit();
		}
		
		// Test that the accounts are really gone.
		assertFalse(p1.tValid());
		assertFalse(p2.tValid());
		
		if (versioningSupport) {
			// Test that creator and modifier do not change after deleting the accounts.
			assertEquals(p1Id, WrapperHistoryUtils.getUnversionedIdentity(w1[0].tCreator()));
			assertEquals(p2Id, WrapperHistoryUtils.getUnversionedIdentity(w1[0].tLastModifier()));
			// Test that no non-alive people are reported.
			assertTrue(w1[0].tCreator().tValid());
			assertTrue(w1[0].tLastModifier().tValid());
		} else {
			assertEquals(null, w1[0].tCreator());
			assertEquals(null, w1[0].tLastModifier());
		}
    }

	private Person createPerson(PersonManager pm, String personName) {
		TLSecurityDeviceManager sdm = TLSecurityDeviceManager.getInstance();
		AuthenticationDevice authenticationDevice = sdm.getDefaultAuthenticationDevice();
		return Person.create(PersistencyLayer.getKnowledgeBase(), personName, authenticationDevice);
	}

    /**
     * The method constructing a test suite for this class.
     * 
     * @return The test to be executed.
     */
    public static Test suite () {
		return PersonManagerSetup.createPersonManagerSetup(new TestSuite(TestAbstractWrapper.class));
    }
    
    /** 
     * This method runs the tests.
     */
    public static void main(String[] args) {
        SHOW_TIME             = false;
        
        Logger.configureStdout(); // "INFO"
        
        TestRunner.run (suite ());
    }

    private class TestWrapper extends AbstractWrapper {

        private String name;
        
        /** Creates a {@link TestWrapper}. */
		public TestWrapper(String aName, KnowledgeObject ko) {
			super(ko);
            
            this.name = aName;
        }
        
        @Override
		public String getName() throws WrapperRuntimeException {
            return this.name;
        }
        
    }
    
}

