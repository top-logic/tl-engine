/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.knowledge.wrap.person;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.servlet.http.HttpSessionBindingListener;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;

import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.KnowledgeBaseException;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.AbstractWrapper;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.knowledge.wrap.person.PersonalConfiguration;
import com.top_logic.knowledge.wrap.person.PersonalConfigurationWrapper;
import com.top_logic.knowledge.wrap.person.TransientPersonalConfiguration;
import com.top_logic.layout.LayoutContext;
import com.top_logic.util.TLContext;
import com.top_logic.util.TLContextManager;

/**
 * The class {@link TestPersonalConfiguration} tests the {@link PersonalConfiguration}.
 * 
 * @since 5.8.0
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class TestPersonalConfiguration extends BasicTestCase {

	/** Attribute of {@link Person} changed to create another revision of a person. */
	private static final String UNUSED_NOTIFIED = "unusedNotified";

	/**
	 * Runs the test in the context of the root person, whose personal configuration is tested.
	 */
	@Override
	public void inContext() {
		TLContextManager.inPersonContext(PersonManager.getManager().getRoot(), super::inContext);
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		boolean hasDeletedObject = deletePersonalConfigurationWrapper();
		assertFalse("Some test before has not removed the personal configuration.", hasDeletedObject);
	}

	private boolean deletePersonalConfigurationWrapper() {
		TLContext context = TLContext.getContext();
		Person currentPerson = context.getCurrentPersonWrapper();
		assertNotNull("Expected a person is available in TLContext.", currentPerson);
		PersonalConfigurationWrapper persistentPC =
			PersonalConfigurationWrapper.getPersonalConfiguration(currentPerson);
		if (persistentPC != null) {
			Transaction tx = persistentPC.tKnowledgeBase().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE);
			persistentPC.tDelete();
			tx.commit();
			return true;
		}
		return false;
	}

	@Override
	protected void tearDown() throws Exception {
		deletePersonalConfigurationWrapper();
		super.tearDown();
	}

	/**
	 * Test setting and storing of simple values in personal configuration.
	 */
	public void testInstallPersonalConfiguration() {
		PersonalConfiguration pc = PersonalConfiguration.getPersonalConfiguration();
		pc.setValue("key", "MyFunnyValue");
		assertEquals("MyFunnyValue", pc.getValue("key"));
		
		makeConfigurationPersistent(pc);

		PersonalConfiguration refetchedPC = PersonalConfiguration.getPersonalConfiguration();
		assertEquals("Value was not made persistent.", "MyFunnyValue", refetchedPC.getValue("key"));
	}

	/**
	 * Test setting and storing of simple values in personal configuration.
	 */
	public void testChangePersonalConfiguration() {
		PersonalConfiguration pc = PersonalConfiguration.getPersonalConfiguration();
		pc.setValue("key", "MyFunnyValue");
		assertEquals("MyFunnyValue", pc.getValue("key"));

		// Creates the persistent Wrapper
		makeConfigurationPersistent(pc);

		// Copies values from persistent Wrapper into PC
		PersonalConfiguration refetchedPC = PersonalConfiguration.getPersonalConfiguration();
		refetchedPC.setValue("key", "new value");
		assertEquals("new value", refetchedPC.getValue("key"));

		// Creates the persistent Wrapper with updated values.
		makeConfigurationPersistent(refetchedPC);

		PersonalConfiguration refetchedPC2 = PersonalConfiguration.getPersonalConfiguration();
		refetchedPC2.getValue("key");
		assertEquals("Value was not made persistent.", "new value", refetchedPC2.getValue("key"));
	}

	/**
	 * Tests that the personal configuration of a regular account reaches the database when it is
	 * stored.
	 */
	public void testRegularAccountIsPersisted() {
		Person root = TLContext.getContext().getCurrentPersonWrapper();
		PersonalConfiguration pc = PersonalConfiguration.getPersonalConfiguration();
		pc.setValue("key", "regularValue");

		PersonalConfiguration.storePersonalConfiguration();

		PersonalConfigurationWrapper persistent = PersonalConfigurationWrapper.getPersonalConfiguration(root);
		assertNotNull("Personal configuration of a regular account was not stored.", persistent);
		assertEquals("regularValue", persistent.getValue("key"));

		TLContext.getContext().resetPersonalConfiguration();
		assertEquals("Stored value not loaded again.", "regularValue",
			PersonalConfiguration.getPersonalConfiguration().getValue("key"));
	}

	/**
	 * Tests that the personal configuration of the anonymous account stays usable in the session
	 * but is never written to the database, neither by an explicit store nor at session end.
	 */
	public void testAnonymousAccountIsNotPersisted() {
		TLContext context = TLContext.getContext();
		Person anonymous = PersonManager.getManager().getAnonymous();
		assertNotNull("No anonymous account.", anonymous);
		assertTrue(PersonManager.getManager().isAnonymous(anonymous));

		TLContextManager.inPersonContext(anonymous, () -> {
			try {
				assertFalse("Some test before has stored a personal configuration for the anonymous account.",
					deletePersonalConfigurationWrapper());
				assertTrue(TLContext.isAnonymous());

				PersonalConfiguration pc = PersonalConfiguration.getPersonalConfiguration();
				pc.setValue("key", "anonymousValue");

				PersonalConfiguration.storePersonalConfiguration();

				assertEquals("Value of the anonymous session lost on store.", "anonymousValue",
					PersonalConfiguration.getPersonalConfiguration().getValue("key"));
				assertNull("Personal configuration of the anonymous account was stored.",
					PersonalConfigurationWrapper.getPersonalConfiguration(anonymous));

				// Session end.
				context.informUnboundListeners();
				assertNull("Personal configuration of the anonymous account was stored at session end.",
					PersonalConfigurationWrapper.getPersonalConfiguration(anonymous));

				// A fresh load does not see the value of the former anonymous session.
				context.resetPersonalConfiguration();
				assertNull("Value of an anonymous session reached the shared anonymous account.",
					PersonalConfiguration.getPersonalConfiguration().getValue("key"));
			} finally {
				deletePersonalConfigurationWrapper();
			}
		});
	}

	/**
	 * Tests that the window of the session adds its state to the configuration before it is stored,
	 * but only, if there is something to store.
	 */
	public void testWindowStateIsStored() {
		TLContext context = TLContext.getContext();
		int[] calls = { 0 };
		LayoutContext window = (LayoutContext) Proxy.newProxyInstance(getClass().getClassLoader(),
			new Class<?>[] { LayoutContext.class }, (proxy, method, args) -> {
				if ("updatePersonalConfiguration".equals(method.getName())) {
					calls[0]++;
					((PersonalConfiguration) args[0]).setValue("window", "state");
					return null;
				}
				throw new UnsupportedOperationException(method.getName());
			});
		TransientPersonalConfiguration pc =
			(TransientPersonalConfiguration) PersonalConfiguration.getPersonalConfiguration();
		TLSubSessionContext subSession = new TLContext() {
			@Override
			public LayoutContext getLayoutContext() {
				return window;
			}
		};

		pc.storeConfiguration(subSession);
		assertEquals("Nothing to store.", 0, calls[0]);

		pc.setValue("key", "value");
		pc.storeConfiguration(subSession);

		assertEquals(1, calls[0]);
		PersonalConfigurationWrapper persistent =
			PersonalConfigurationWrapper.getPersonalConfiguration(context.getCurrentPersonWrapper());
		assertEquals("value", persistent.getValue("key"));
		assertEquals("state", persistent.getValue("window"));
	}

	/**
	 * Tests that two sessions that loaded the same configuration and changed different settings keep
	 * the changes of each other.
	 */
	public void testSessionsKeepChangesOfEachOther() {
		store("columns", "old", "filter", "old");
		TransientPersonalConfiguration session1 = loadSession();
		TransientPersonalConfiguration session2 = loadSession();

		session1.setValue("columns", "new");
		session2.setValue("filter", "new");
		session2.setValue("added", "new");
		session1.storeConfiguration(TLContext.getContext());
		PersonalConfigurationWrapper stored = stored();
		session2.storeConfiguration(TLContext.getContext());

		assertSettings(Map.of("columns", "new", "filter", "new", "added", "new"));
		assertSame("The object is updated, not replaced.", stored, stored());
	}

	/**
	 * Tests that a removed setting is removed from the stored configuration, that the changes of
	 * another session stay, and that a session having loaded the setting does not restore it.
	 */
	public void testRemoveSetting() {
		store("removed", "old", "changed", "old");
		TransientPersonalConfiguration session1 = loadSession();
		TransientPersonalConfiguration session2 = loadSession();
		TransientPersonalConfiguration session3 = loadSession();

		session1.setValue("changed", "new");
		session2.setValue("removed", null);
		session3.setValue("other", "new");
		session1.storeConfiguration(TLContext.getContext());
		session2.storeConfiguration(TLContext.getContext());
		session3.storeConfiguration(TLContext.getContext());

		assertSettings(Map.of("changed", "new", "other", "new"));
	}

	/**
	 * Tests that the setting stored last wins, if two sessions change the same one.
	 */
	public void testSameSetting() {
		store("key", "old");
		TransientPersonalConfiguration session1 = loadSession();
		TransientPersonalConfiguration session2 = loadSession();

		session1.setValue("key", "1");
		session2.setValue("key", "2");
		session2.storeConfiguration(TLContext.getContext());
		session1.storeConfiguration(TLContext.getContext());

		assertSettings(Map.of("key", "1"));
	}

	/**
	 * Tests that a change is stored only once: Storing the same configuration again does not
	 * overwrite the changes others made in the meantime.
	 */
	public void testStoreTwice() {
		TransientPersonalConfiguration session = loadSession();
		session.setValue("key", "1");
		session.storeConfiguration(TLContext.getContext());
		assertFalse(session.isModified());
		store("key", "2");

		session.setValue("other", "1");
		session.storeConfiguration(TLContext.getContext());

		assertSettings(Map.of("key", "2", "other", "1"));
	}

	/**
	 * Tests that a session does not restore the settings it has loaded, after the settings were
	 * reset in another one.
	 */
	public void testReset() {
		store("key", "old", "removed", "old");
		TransientPersonalConfiguration unchanged = loadSession();
		TransientPersonalConfiguration removing = loadSession();
		TransientPersonalConfiguration changing = loadSession();

		assertTrue(deletePersonalConfigurationWrapper());

		unchanged.storeConfiguration(TLContext.getContext());
		removing.setValue("removed", null);
		removing.storeConfiguration(TLContext.getContext());
		assertNull("No configuration is created without a setting.", stored());

		changing.setValue("added", "new");
		changing.storeConfiguration(TLContext.getContext());
		assertSettings(Map.of("added", "new"));
	}

	/**
	 * Tests that the automatic storage of the start page calls the hook at logout, but that nothing
	 * is written, if the hook changes nothing.
	 */
	public void testNothingWrittenWithoutChange() {
		store(PersonalConfiguration.KEY_STORE_START_PAGE_ON_LOGOUT, true, "key", "value");
		int[] prepared = { 0 };
		boolean[] change = { false };
		TransientPersonalConfiguration session = new TransientPersonalConfiguration() {
			@Override
			protected void prepareStorage(TLSubSessionContext context) {
				prepared[0]++;
				if (change[0]) {
					setValue("startPage", "page");
				}
			}
		};
		session.init(root(), stored());
		assertTrue(session.isModified());
		store("key", "changed");
		Revision before = HistoryUtils.updateSessionRevision();

		session.storeConfiguration(TLContext.getContext());
		assertEquals(1, prepared[0]);
		assertEquals("Nothing is written.", before, HistoryUtils.updateSessionRevision());

		change[0] = true;
		session.storeConfiguration(TLContext.getContext());
		assertEquals(2, prepared[0]);
		assertSettings(Map.of(PersonalConfiguration.KEY_STORE_START_PAGE_ON_LOGOUT, true, "key", "changed",
			"startPage", "page"));
	}

	/**
	 * Tests that two sessions that both have found no configuration before one of them commits,
	 * store their settings in one configuration.
	 */
	public void testConcurrentCreation() throws Exception {
		doTestConcurrentStore("1", "2");
		assertSettings(Map.of("key1", "1", "key2", "2"));
	}

	/**
	 * Tests that two sessions changing the existing configuration at the same time both store their
	 * settings.
	 */
	public void testConcurrentChange() throws Exception {
		store("key", "value", "key1", "old");
		doTestConcurrentStore("1", "2");
		assertSettings(Map.of("key", "value", "key1", "1", "key2", "2"));
	}

	/**
	 * Tests that a session stores into the configuration another session has created since the last
	 * interaction, without trying to create a second one.
	 */
	public void testStoreInOutdatedSession() throws Exception {
		List<Map<String, Object>> found = new ArrayList<>();
		TransientPersonalConfiguration session = new TransientPersonalConfiguration() {
			@Override
			protected void storeValues(PersonalConfigurationWrapper wrapper, TLSubSessionContext context) {
				found.add(Collections.singletonMap("key1", wrapper.getValue("key1")));
				super.storeValues(wrapper, context);
			}
		};
		HistoryUtils.updateSessionRevision();
		session.init(root(), stored());
		session.setValue("key2", "2");

		inParallel(() -> TLContextManager.inPersonContext(root(), () -> store("key1", "1"))).check();
		assertNull("The session does not see the configuration of the other one.", stored());

		session.storeConfiguration(TLContext.getContext());
		assertEquals("Stored with the first attempt.", List.of(Map.of("key1", "1")), found);
		assertSettings(Map.of("key1", "1", "key2", "2"));
	}

	private void doTestConcurrentStore(String... values) throws Exception {
		CyclicBarrier barrier = new CyclicBarrier(values.length);
		AtomicInteger attempts = new AtomicInteger();
		List<TestFuture> results = new ArrayList<>();
		for (String value : values) {
			results.add(inParallel(() -> TLContextManager.inPersonContext(root(), () -> {
				TransientPersonalConfiguration session = new TransientPersonalConfiguration() {
					private boolean _repeated;

					@Override
					protected void storeValues(PersonalConfigurationWrapper wrapper, TLSubSessionContext context) {
						attempts.incrementAndGet();
						super.storeValues(wrapper, context);
						if (!_repeated) {
							_repeated = true;
							try {
								barrier.await(30, TimeUnit.SECONDS);
							} catch (Exception ex) {
								throw new RuntimeException(ex);
							}
						}
					}
				};
				session.init(root(), stored());
				session.setValue("key" + value, value);
				session.storeConfiguration(TLContext.getContext());
				assertFalse("Changes have been stored.", session.isModified());
			})));
		}
		for (TestFuture result : results) {
			result.check();
		}
		assertEquals("One session had to repeat its transaction.", values.length + 1, attempts.get());
	}

	/**
	 * Tests that the changes stay pending and the stored settings stay unchanged, if storing fails
	 * finally.
	 */
	public void testStoreFails() {
		store("key", "value");
		int[] attempts = { 0 };
		boolean[] fail = { true };
		TransientPersonalConfiguration session = new TransientPersonalConfiguration() {
			@Override
			protected void storeValues(PersonalConfigurationWrapper wrapper, TLSubSessionContext context) {
				super.storeValues(wrapper, context);
				attempts[0]++;
				if (fail[0]) {
					throw new KnowledgeBaseException("Test failure.", (Throwable) null);
				}
			}
		};
		session.init(root(), stored());
		session.setValue("key", "new");

		session.storeConfiguration(TLContext.getContext());
		assertTrue("Storing is repeated.", attempts[0] > 1);
		assertTrue(session.isModified());
		assertSettings(Map.of("key", "value"));

		fail[0] = false;
		session.storeConfiguration(TLContext.getContext());
		assertSettings(Map.of("key", "new"));
	}

	/**
	 * Tests that the database rejects a second configuration of a person, also for a person with a
	 * history.
	 */
	public void testUniqueConfiguration() {
		store("key", "value");
		changePerson();
		PersonalConfigurationWrapper stored = stored();
		KnowledgeBase kb = root().tKnowledgeBase();
		try (Transaction tx = kb.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			KnowledgeObject second = kb.createKnowledgeObject(PersonalConfigurationWrapper.OBJECT_NAME);
			kb.createAssociation(root().tHandle(), second, PersonalConfigurationWrapper.HAS_CONFIGURATION);
			tx.commit();
			fail("Second configuration accepted.");
		} catch (KnowledgeBaseException ex) {
			// Expected.
		}
		assertSame(stored, stored());
		assertSettings(Map.of("key", "value"));
	}

	/**
	 * Tests that a configuration can be deleted and created again, in several transactions as well as
	 * in a single one.
	 */
	public void testDeleteAndCreateAgain() {
		for (int n = 0; n < 3; n++) {
			store("key", n);
			changePerson();
			assertTrue(deletePersonalConfigurationWrapper());
		}
		store("key", "old", "removed", "old");
		for (int n = 0; n < 3; n++) {
			PersonalConfigurationWrapper former = stored();
			try (Transaction tx = root().tKnowledgeBase()
				.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
				former.tDelete();
				PersonalConfigurationWrapper.createPersonalConfiguration(root()).setValue("key", n);
				tx.commit();
			}
			assertNotSame(former, stored());
			assertSettings(Map.of("key", n));
		}
	}

	/** Creates another revision of the person. */
	private static void changePerson() {
		Person person = root();
		Object unusedNotified = person.tGetData(UNUSED_NOTIFIED);
		for (Object value : new Object[] { !Boolean.TRUE.equals(unusedNotified), unusedNotified }) {
			try (Transaction tx = person.tKnowledgeBase()
				.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
				person.tSetData(UNUSED_NOTIFIED, value);
				tx.commit();
			}
		}
	}

	private static Person root() {
		return PersonManager.getManager().getRoot();
	}

	/** Loads the settings as a session does at its start. */
	private static TransientPersonalConfiguration loadSession() {
		TransientPersonalConfiguration result = new TransientPersonalConfiguration();
		result.init(root(), stored());
		return result;
	}

	private static PersonalConfigurationWrapper stored() {
		return PersonalConfigurationWrapper.getPersonalConfiguration(root());
	}

	/** Stores the given settings, given as names and values. */
	private static void store(Object... settings) {
		TransientPersonalConfiguration session = loadSession();
		for (int n = 0; n < settings.length; n += 2) {
			session.setValue((String) settings[n], settings[n + 1]);
		}
		session.storeConfiguration(TLContext.getContext());
	}

	/** Checks that there is exactly one stored configuration and that it has the given settings. */
	private static void assertSettings(Map<String, Object> expected) {
		HistoryUtils.updateSessionRevision();
		assertEquals(1, AbstractWrapper.resolveWrappersTyped(root(),
			PersonalConfigurationWrapper.PERSONAL_CONFIG_ASSOCIATION_QUERY, PersonalConfigurationWrapper.class).size());
		PersonalConfigurationWrapper stored = stored();
		Map<String, Object> settings = new HashMap<>();
		for (String attribute : stored.tHandle().getAllAttributeNames()) {
			Object value = stored.getValue(attribute);
			if (value != null && !KBUtils.KA_SYSTEM_ATTRIBUTES.contains(attribute)) {
				settings.put(attribute, value);
			}
		}
		assertEquals(expected, settings);
	}

	/**
	 * Currently the personal configuration is made persistent, when session goes invalid. As this
	 * can not be provoked in JUnit tests, the
	 * {@link HttpSessionBindingListener#valueUnbound(jakarta.servlet.http.HttpSessionBindingEvent)}
	 * is called which do the work.
	 */
	private void makeConfigurationPersistent(PersonalConfiguration pc) {
		assertInstanceof(pc, TransientPersonalConfiguration.class);
		TLContext.getContext().storePersonalConfiguration();
	}

	/**
	 * a cumulative {@link Test} for all Tests in {@link TestPersonalConfiguration}.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(new TestSuite(TestPersonalConfiguration.class));
}

}

