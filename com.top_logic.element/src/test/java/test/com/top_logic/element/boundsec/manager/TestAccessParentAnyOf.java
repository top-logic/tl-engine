/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.boundsec.manager;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Supplier;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.element.util.ElementWebTestSetup;

import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.WrapperHistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.security.AccessParentFunction;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.model.security.RefererRelation;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.tool.boundsec.wrap.Group;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * Test of the access decision for objects whose access parent has several candidates, against the
 * model module {@code TestAccessParentAnyOf} of the element test application.
 *
 * <p>
 * A {@code Contact} delegates Read to every document and task referring to it. A {@code Part}
 * delegates every operation to its folder and Read to every document relating it. A
 * {@code Mixed} delegates only Write to its folder and Read to every document relating it.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestAccessParentAnyOf extends BasicTestCase {

	private static final String MODULE = "TestAccessParentAnyOf";

	private static final String FOLDER = MODULE + ":Folder";

	private static final String DOCUMENT = MODULE + ":Document";

	private static final String TASK = MODULE + ":Task";

	private static final String CONTACT = MODULE + ":Contact";

	private static final String PART = MODULE + ":Part";

	private static final String MIXED = MODULE + ":Mixed";

	private static final String SINGLE = MODULE + ":Single";

	private static final String DIRECT = MODULE + ":Direct";

	private static final String NODE = MODULE + ":Node";

	private static final String HOLDER = MODULE + ":Holder";

	private static final String NOTE = MODULE + ":Note";

	private static final String BOTH_RESTRICTED = MODULE + ":BothRestricted";

	private static final String BOTH = MODULE + ":Both";

	private static final String ANNOTATION = MODULE + ":Annotation";

	private static final String MESH = MODULE + ":Mesh";

	private static final String SHARED = MODULE + ":Shared";

	private static final String HIDDEN = MODULE + ":Hidden";

	/** Number of nodes of a complete graph of access parents. */
	private static final int MESH_SIZE = 12;

	/**
	 * The number of times the checks on a complete graph of {@link #MESH_SIZE} nodes may ask the
	 * access parents of a node, see {@link TestCountingAccessParent}: polynomial in the number of
	 * nodes. Following every simple path through the graph would ask them more than
	 * {@code 11!} times.
	 */
	private static final long MESH_INVOCATION_LIMIT = (long) MESH_SIZE * MESH_SIZE * MESH_SIZE;

	private static final String COMMENT = MODULE + ":Comment";

	private static final String SESSION = MODULE + ":Session";

	private static final String BARE_PART = MODULE + ":BarePart";

	private static final String ROLE_SESSION_OWNER = MODULE + ".SessionOwner";

	private static final String ROLE_DOC_READER = MODULE + ".DocReader";

	private static final String ROLE_FOLDER_OWNER = MODULE + ".FolderOwner";

	private static final String ROLE_FOLDER_READER = MODULE + ".FolderReader";

	private static final String ROLE_DOC_EDITOR = MODULE + ".DocEditor";

	private Person _folderOwner;

	private Person _folderReader;

	/** May only discover {@link #_folder}. */
	private Person _folderDiscoverer;

	private Person _otherOwner;

	private Person _docReader;

	private Person _docEditor;

	private Person _taskOwner;

	private Person _other;

	private Person _sessionOwner;

	/** Member of {@link #_rootOwners}. */
	private Person _rootOwner;

	/** Members hold the folder owner role on the security root. */
	private Group _rootOwners;

	/** Member of {@link #_rootDocReaders}. */
	private Person _rootDocReader;

	/** Members hold the document reader role on the security root. */
	private Group _rootDocReaders;

	/** Owned by {@link #_folderOwner}, read by {@link #_folderReader}. */
	private TLObject _folder;

	/** Owned by {@link #_folderOwner}. */
	private TLObject _folder2;

	/** Owned by {@link #_otherOwner}. */
	private TLObject _otherFolder;

	/** Read by {@link #_docReader}, edited by {@link #_docEditor}. */
	private TLObject _document;

	/** Read by nobody. */
	private TLObject _hiddenDocument;

	/** Owned by {@link #_taskOwner}. */
	private TLObject _task;

	/** Author of {@link #_document}, assignee of {@link #_task}. */
	private TLObject _contact;

	/** Author of {@link #_hiddenDocument} only. */
	private TLObject _hiddenContact;

	/** Part of {@link #_folder}, related by {@link #_document}. */
	private TLObject _part;

	/** Part of {@link #_folder}, related by {@link #_document}. */
	private TLObject _mixed;

	private TLObject _single;

	private TLObject _direct;

	private TLObject _barePart;

	/** Part of {@link #_folder}, related by {@link #_document}. */
	private TLObject _shared;

	/** Part of {@link #_folder}, related by no document. */
	private TLObject _unrelatedShared;

	/** Part of {@link #_folder}. */
	private TLObject _hidden;

	private final List<TLObject> _created = new ArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		inTransaction(() -> {
			_folderOwner = createPerson("anyOfFolderOwner");
			_folderReader = createPerson("anyOfFolderReader");
			_folderDiscoverer = createPerson("anyOfFolderDiscoverer");
			_otherOwner = createPerson("anyOfOtherOwner");
			_docReader = createPerson("anyOfDocReader");
			_docEditor = createPerson("anyOfDocEditor");
			_taskOwner = createPerson("anyOfTaskOwner");
			_other = createPerson("anyOfOther");
			_sessionOwner = createPerson("anyOfSessionOwner");
			_rootOwner = createPerson("anyOfRootOwner");

			_rootOwners = Group.createGroup("TestAccessParentAnyOfRootOwners");
			_rootOwners.addMember(_rootOwner);
			_rootDocReader = createPerson("anyOfRootDocReader");
			_rootDocReaders = Group.createGroup("TestAccessParentAnyOfRootDocReaders");
			_rootDocReaders.addMember(_rootDocReader);

			_folder = createFolder(_folderOwner);
			_folder.tUpdateByName("reader", _folderReader);
			_folder.tUpdateByName("discoverer", _folderDiscoverer);
			_folder2 = createFolder(_folderOwner);
			_otherFolder = createFolder(_otherOwner);
		});
		inTransaction(() -> {
			_contact = create(CONTACT);
			_hiddenContact = create(CONTACT);

			_part = create(PART);
			_folder.tUpdateByName("parts", List.of(_part));
			_mixed = create(MIXED);
			_folder.tUpdateByName("mixed", List.of(_mixed));
			_single = create(SINGLE);
			_folder.tUpdateByName("singles", List.of(_single));
			_direct = create(DIRECT);
			_folder.tUpdateByName("directs", List.of(_direct));
			_barePart = create(BARE_PART);
			_folder.tUpdateByName("bareParts", List.of(_barePart));
			_shared = create(SHARED);
			_unrelatedShared = create(SHARED);
			_folder.tUpdateByName("shareds", List.of(_shared, _unrelatedShared));
			_hidden = create(HIDDEN);
			_folder.tUpdateByName("hiddens", List.of(_hidden));

			_document = create(DOCUMENT);
			_document.tUpdateByName("reader", _docReader);
			_document.tUpdateByName("editor", _docEditor);
			_document.tUpdateByName("author", _contact);
			_document.tUpdateByName("relatedParts", List.of(_part));
			_document.tUpdateByName("relatedMixed", List.of(_mixed));
			_document.tUpdateByName("relatedShared", List.of(_shared));

			_hiddenDocument = create(DOCUMENT);
			_hiddenDocument.tUpdateByName("author", _hiddenContact);

			_task = create(TASK);
			_task.tUpdateByName("owner", _taskOwner);
			_task.tUpdateByName("assignee", _contact);
		});
	}

	@Override
	protected void tearDown() throws Exception {
		inTransaction(() -> {
			Collections.reverse(_created);
			for (TLObject object : _created) {
				if (object.tValid()) {
					object.tDelete();
				}
			}
			_rootOwners.tDelete();
			_rootDocReaders.tDelete();
			for (Person person : persons()) {
				person.tDelete();
			}
			_otherOwner.tDelete();
			_rootOwner.tDelete();
			_rootDocReader.tDelete();
		});
		_created.clear();

		super.tearDown();
	}

	/**
	 * Runs the test body with checked security, see {@link TestAccessParentOperations#runTest()}.
	 */
	@Override
	protected void runTest() throws Throwable {
		TLContextManager.<Void, Throwable, RuntimeException> inPersonContext(null, () -> {
			super.runTest();
			return null;
		});
	}

	public void testContactReadableViaAnyReferer() {
		assertTrue("The reader of the document the contact is the author of reads it.",
			allowed(_docReader, _contact, SimpleBoundCommandGroup.READ));
		assertTrue("The owner of the task the contact is assigned to reads it.",
			allowed(_taskOwner, _contact, SimpleBoundCommandGroup.READ));
		assertTrue("Discover is delegated together with Read.",
			allowed(_taskOwner, _contact, SimpleBoundCommandGroup.DISCOVER));
		assertFalse(allowed(_other, _contact, SimpleBoundCommandGroup.READ));
		assertFalse(allowed(_folderOwner, _contact, SimpleBoundCommandGroup.READ));
		for (Person person : persons()) {
			assertFalse("Write is not delegated, and the contact grants it to nobody: " + person.getName(),
				allowed(person, _contact, SimpleBoundCommandGroup.WRITE));
		}
	}

	public void testPartKeepsFolderRightsAndGainsReaders() {
		assertTrue(allowed(_folderOwner, _part, SimpleBoundCommandGroup.READ));
		assertTrue(allowed(_folderOwner, _part, SimpleBoundCommandGroup.WRITE));
		assertTrue("Deleting a part is writing its folder.", allowed(_folderOwner, _part, SimpleBoundCommandGroup.DELETE));
		assertTrue("The folder reader reads the part through the folder.",
			allowed(_folderReader, _part, SimpleBoundCommandGroup.READ));
		assertFalse(allowed(_folderReader, _part, SimpleBoundCommandGroup.WRITE));

		assertTrue("The reader of the relating document reads the part.",
			allowed(_docReader, _part, SimpleBoundCommandGroup.READ));
		assertFalse(allowed(_docReader, _part, SimpleBoundCommandGroup.WRITE));
		assertFalse(allowed(_other, _part, SimpleBoundCommandGroup.READ));
	}

	public void testRefererReadDoesNotOpenWrite() {
		assertTrue("The editor may write the document.", allowed(_docEditor, _document, SimpleBoundCommandGroup.WRITE));
		assertTrue(allowed(_docEditor, _part, SimpleBoundCommandGroup.READ));
		assertFalse("Only Read is delegated to the relating document.",
			allowed(_docEditor, _part, SimpleBoundCommandGroup.WRITE));
		assertFalse("Only Read is delegated to the relating document.",
			allowed(_docEditor, _part, SimpleBoundCommandGroup.DELETE));
	}

	public void testUnreadableRefererGrantsNothing() {
		for (Person person : persons()) {
			assertFalse("Nobody may read the only document referring to the contact: " + person.getName(),
				allowed(person, _hiddenContact, SimpleBoundCommandGroup.READ));
		}
	}

	public void testUncommittedRefererGivesNoVerdict() {
		TLObject contact = inTransaction(() -> create(CONTACT));
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			TLObject document = ModelService.getInstance().getFactory().createObject(type(DOCUMENT));
			document.tUpdateByName("author", contact);
			document.tUpdateByName("reviewers", List.of(_contact));
			assertEquals("Precondition: the new document refers to the contact.", Set.of(document),
				contact.tReferers((TLReference) type(DOCUMENT).getPart("author")));

			for (Person person : persons()) {
				assertFalse("A document not committed yet gives no verdict: " + person.getName(),
					allowed(person, contact, SimpleBoundCommandGroup.READ));
			}
			assertEquals("Nobody decides for the contact.", List.of(),
				holders(contact, SimpleBoundCommandGroup.READ));
			assertTrue("The committed referers still decide.",
				allowed(_docReader, _contact, SimpleBoundCommandGroup.READ));
			assertFalse(allowed(_other, _contact, SimpleBoundCommandGroup.READ));
			tx.rollback();
		}
		for (Person person : persons()) {
			assertFalse("No allowance is left in the interaction after the rollback: " + person.getName(),
				allowed(person, contact, SimpleBoundCommandGroup.READ));
		}
	}

	/**
	 * A committed object referring to the object that cannot hold roles gives no verdict: following
	 * it would open the object to every user.
	 *
	 * <p>
	 * The test model has no persistent type without access control, so the relation is tested with
	 * a stand-in for such a referring object.
	 * </p>
	 */
	public void testRefererWithoutAccessControlGivesNoVerdict() {
		TLObject plain = stub(TLObject.class, (method, args) -> switch (method) {
			case "tTransient" -> false;
			case "tHandle" -> _document.tHandle();
			default -> throw new UnsupportedOperationException(method);
		});
		TLReference author = (TLReference) type(DOCUMENT).getPart("author");
		TLObject contact = stub(TLObject.class, (method, args) -> switch (method) {
			case "tReferers" -> Set.of(plain, _document);
			case "tType" -> type(CONTACT);
			// Not stored: its access parents are resolved directly, not kept in the memo.
			case "tTransient" -> true;
			default -> throw new UnsupportedOperationException(method);
		});
		RefererRelation relation = new RefererRelation(author);

		CollectingLogListener listener = new CollectingLogListener(Set.of(Level.ERROR), true);
		try {
			List<TLObject> parents = new ArrayList<>();
			relation.resolveAll(contact, SimpleBoundCommandGroup.READ).forEach(parents::add);
			assertEquals("Only the document gives a verdict.", List.of(_document), parents);
			assertSame(_document, relation.resolve(contact));
		} finally {
			listener.deactivate();
		}
		assertFalse("The object without access control is logged.", listener.getLogEntries().isEmpty());
	}

	/**
	 * The referers of an object are searched once per interaction, not once per operation checked.
	 */
	public void testReferersSearchedOncePerInteraction() {
		int[] searches = { 0 };
		TLObject contact = stub(TLObject.class, (method, args) -> switch (method) {
			case "tTransient" -> false;
			case "tHandle" -> _contact.tHandle();
			case "tId" -> _contact.tId();
			case "tKnowledgeBase" -> _contact.tKnowledgeBase();
			case "tReferers" -> {
				searches[0]++;
				yield _contact.tReferers((TLReference) args[0]);
			}
			default -> throw new UnsupportedOperationException(method);
		});
		RefererRelation relation = new RefererRelation((TLReference) type(DOCUMENT).getPart("author"));

		List<TLObject> read = new ArrayList<>();
		relation.resolveAll(contact, SimpleBoundCommandGroup.READ).forEach(read::add);
		List<TLObject> write = new ArrayList<>();
		relation.resolveAll(contact, SimpleBoundCommandGroup.WRITE).forEach(write::add);
		relation.resolveAll(contact, SimpleBoundCommandGroup.DELETE).forEach(x -> {
			// Iterated only.
		});

		assertEquals(List.of(_document), read);
		assertEquals(read, write);
		assertEquals("The referers do not depend on the operation, they are searched once.", 1, searches[0]);
	}

	/**
	 * A stand-in for an object of the given interface, answering the given methods by name.
	 */
	private static <T> T stub(Class<T> type, BiFunction<String, Object[], Object> answers) {
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type },
			(proxy, method, args) -> switch (method.getName()) {
				case "hashCode" -> System.identityHashCode(proxy);
				case "equals" -> proxy == args[0];
				case "toString" -> type.getSimpleName() + " stand-in";
				default -> answers.apply(method.getName(), args);
			}));
	}

	public void testDifferentlyRestrictedCandidates() {
		assertFalse("Read is not delegated to the folder, and no document relating the part is readable.",
			allowed(_folderReader, _mixed, SimpleBoundCommandGroup.READ));
		assertTrue("Write is delegated to the folder.", allowed(_folderOwner, _mixed, SimpleBoundCommandGroup.WRITE));
		assertFalse("Write is delegated to the folder only.",
			allowed(_docEditor, _mixed, SimpleBoundCommandGroup.WRITE));
		assertTrue("Read is delegated to the relating document.",
			allowed(_docReader, _mixed, SimpleBoundCommandGroup.READ));

		assertEquals(List.of(_document), holders(_mixed, SimpleBoundCommandGroup.READ));
		assertEquals(List.of(_folder), holders(_mixed, SimpleBoundCommandGroup.WRITE));
	}

	public void testSingleCandidateAnyOfEqualsDirect() {
		for (BoundCommandGroup operation : rights().getObjectOperations(_direct).getOperations()) {
			for (Person person : persons()) {
				assertEquals(operation.getID() + " for " + person.getName(),
					allowed(person, _direct, operation), allowed(person, _single, operation));
			}
			assertEquals(operation.getID(), holders(_direct, operation), holders(_single, operation));
			assertEquals(operation.getID(), rights().getOperationOnRoleHolder(_direct, operation),
				rights().getOperationOnRoleHolder(_single, operation));
		}
		for (Person person : persons()) {
			assertEquals(person.getName(),
				rights().isAllowedCreate(person, _folder, type(FOLDER).getPart("directs"), type(DIRECT)),
				rights().isAllowedCreate(person, _folder, type(FOLDER).getPart("singles"), type(SINGLE)));
			assertEquals(person.getName(),
				rights().isAllowedCreate(person, type(DIRECT), _folder),
				rights().isAllowedCreate(person, type(SINGLE), _folder));
		}
		assertTrue(rights().isAllowedCreate(_folderOwner, type(SINGLE), _folder));
		assertEquals("A single candidate is the access parent itself.", rights().getAccessParent(type(DIRECT)),
			rights().getAccessParent(type(SINGLE)));
	}

	/**
	 * An access parent without a candidate leading to the container does not delegate Create: the
	 * grants of the type itself decide it, checked on the context the object is created in.
	 */
	public void testCreateWithoutContainerCandidateIsOwnGrant() {
		AccessParentFunction parent = rights().getAccessParent(type(NOTE));
		assertFalse(parent.delegates(SimpleBoundCommandGroup.CREATE));
		assertFalse(parent.delegatesCreation());
		assertTrue(parent.delegates(SimpleBoundCommandGroup.READ));

		assertTrue("The own Create grant decides.", rights().isAllowedCreate(_docReader, type(NOTE), _document));
		assertTrue(rights().isAllowedCreate(_rootDocReader, type(NOTE), (TLObject) null));
		assertFalse(rights().isAllowedCreate(_other, type(NOTE), _document));
		assertFalse("Creating is no write of the context.", rights().isAllowedCreate(_folderOwner, type(NOTE), _folder));
		assertFalse(rights().isAllowedCreate(_rootOwner, type(NOTE), (TLObject) null));

		assertFalse("Without an own Create grant nobody may create.",
			rights().isAllowedCreate(_folderOwner, type(NODE), _folder));
		assertFalse(rights().isAllowedCreate(_rootOwner, type(NODE), (TLObject) null));
		assertFalse(rights().isAllowedCreate(_rootDocReader, type(NODE), (TLObject) null));

		TLObject note = inTransaction(() -> {
			TLObject result = create(NOTE);
			result.tUpdateByName("folder", _folder);
			return result;
		});
		assertTrue("The other operations are still delegated.", allowed(_folderOwner, note, SimpleBoundCommandGroup.WRITE));
		assertFalse(allowed(_docReader, note, SimpleBoundCommandGroup.READ));
	}

	/**
	 * A referer directly in the access parent decides Create no more than an any-of of two referers:
	 * nothing refers to an object being created, the grants of the type decide it, on the object
	 * level as on the type level.
	 */
	public void testDirectRefererLeavesCreateToType() {
		for (String typeName : List.of(ANNOTATION, COMMENT)) {
			TLClass type = type(typeName);
			AccessParentFunction parent = rights().getAccessParent(type);
			assertFalse(typeName, parent.delegates(SimpleBoundCommandGroup.CREATE));
			assertFalse(typeName, parent.delegatesCreation());
			assertFalse(typeName, parent.delegatesAll());
			assertTrue(typeName, parent.delegates(SimpleBoundCommandGroup.READ));
			assertTrue(typeName, parent.delegates(SimpleBoundCommandGroup.WRITE));

			assertTrue(typeName + ": The own Create grant decides.",
				rights().isAllowedCreate(_docReader, type, _document));
			assertFalse(typeName + ": Creating is no write of the context.",
				rights().isAllowedCreate(_docEditor, type, _document));
			assertTrue(typeName, rights().isAllowedCreate(_rootDocReader, type, (TLObject) null));
			assertFalse(typeName + ": Without a context, the own grant decides as well.",
				rights().isAllowedCreate(_other, type, (TLObject) null));

			assertTrue(typeName + ": The type level follows the own Create grant.",
				rights().getAccessibleTypes(_rootDocReader, SimpleBoundCommandGroup.CREATE).contains(type));
			assertFalse(typeName,
				rights().getAccessibleTypes(_rootOwner, SimpleBoundCommandGroup.CREATE).contains(type));
		}

		TLObject annotation = inTransaction(() -> {
			TLObject result = create(ANNOTATION);
			_document.tUpdateByName("annotations", List.of(result));
			return result;
		});
		assertTrue("The other operations are still delegated.",
			allowed(_docEditor, annotation, SimpleBoundCommandGroup.WRITE));
		assertTrue(allowed(_docReader, annotation, SimpleBoundCommandGroup.READ));
		assertFalse(allowed(_docReader, annotation, SimpleBoundCommandGroup.WRITE));
		assertFalse(allowed(_other, annotation, SimpleBoundCommandGroup.READ));
	}

	/**
	 * A custom combinator not overriding {@link AccessParentFunction#delegatesAll()} decides every
	 * operation although its candidates are restricted and none of them lists Create: the grants it
	 * inherits for the other operations do not apply.
	 */
	public void testCustomCombinatorOfRestrictedCandidatesDecidesAll() {
		AccessParentFunction parent = rights().getAccessParent(type(BOTH_RESTRICTED));
		assertFalse(parent.delegates(SimpleBoundCommandGroup.DELETE));
		for (BoundCommandGroup operation : List.of(SimpleBoundCommandGroup.DELETE, SimpleBoundCommandGroup.EXPORT,
			SimpleBoundCommandGroup.CREATE)) {
			assertFalse("The inherited grant of " + operation.getID() + " does not apply.",
				rights().getAccessibleTypes(_rootOwner, operation).contains(type(BOTH_RESTRICTED)));
		}
		TLObject object = inTransaction(() -> {
			TLObject result = create(BOTH_RESTRICTED);
			result.tUpdateByName("first", _folder);
			result.tUpdateByName("second", _folder);
			return result;
		});
		assertTrue(allowed(_folderOwner, object, SimpleBoundCommandGroup.WRITE));
		assertFalse(allowed(_folderOwner, object, SimpleBoundCommandGroup.DELETE));
		assertFalse(allowed(_rootOwner, object, SimpleBoundCommandGroup.DELETE));
		assertFalse(allowed(_rootOwner, object, SimpleBoundCommandGroup.EXPORT));
		assertTrue(parent.delegatesAll());
	}

	public void testMultiValuedTarget() {
		TLObject holder = inTransaction(() -> {
			TLObject result = create(HOLDER);
			result.tUpdateByName("owners", List.of(_otherFolder, _folder));
			return result;
		});
		assertTrue("The owner of the second folder reads the holder.",
			allowed(_folderOwner, holder, SimpleBoundCommandGroup.READ));
		assertTrue("The owner of the first folder reads the holder.",
			allowed(_otherOwner, holder, SimpleBoundCommandGroup.READ));
		assertFalse(allowed(_other, holder, SimpleBoundCommandGroup.READ));
		assertEquals("The reference is unordered.", Set.of(_otherFolder, _folder),
			rights().getRoleHolders(holder, SimpleBoundCommandGroup.READ));
	}

	public void testCycleWithAlternativeIsNotCachedAsDenied() {
		assertNotNull("The decisions are cached per interaction.", ThreadContextManager.getInteraction());
		List<TLObject> nodes = inTransaction(() -> {
			TLObject n1 = create(NODE);
			TLObject n2 = create(NODE);
			n1.tUpdateByName("next", n2);
			n2.tUpdateByName("next", n1);
			n1.tUpdateByName("alt", _folder);
			return List.of(n1, n2);
		});
		TLObject n1 = nodes.get(0);
		TLObject n2 = nodes.get(1);
		assertTrue("The first node delegates to the folder as well.",
			allowed(_folderOwner, n1, SimpleBoundCommandGroup.READ));
		assertTrue("The second node delegates to the first one, which the folder owner may read.",
			allowed(_folderOwner, n2, SimpleBoundCommandGroup.READ));
		assertFalse(allowed(_other, n1, SimpleBoundCommandGroup.READ));
		assertFalse(allowed(_other, n2, SimpleBoundCommandGroup.READ));
		assertEquals(List.of(_folder), holders(n2, SimpleBoundCommandGroup.READ));
	}

	/**
	 * In a complete graph of access parents leading nowhere else, every node is denied, in time
	 * polynomial in the number of nodes: the decision of each node depends on the others in cycles,
	 * which must not be followed along every simple path.
	 */
	public void testCompleteGraphIsDecidedQuickly() {
		List<TLObject> mesh = inTransaction(() -> createMesh());
		TLStructuredTypePart name = type(MESH).getPart("name");

		TestCountingAccessParent.resetInvocations();
		for (TLObject node : mesh) {
			assertFalse(allowed(_folderOwner, node, SimpleBoundCommandGroup.READ));
			assertFalse(allowed(_folderOwner, node, SimpleBoundCommandGroup.WRITE));
			assertFalse(rights().isAllowed(_folderReader, node, name, SimpleBoundCommandGroup.READ));
		}
		assertEquals(Set.of(), rights().getRoleHolders(mesh.get(0), SimpleBoundCommandGroup.READ));
		assertEquals(Map.of(), rights().getAdmittingRolesByHolder(mesh.get(0), SimpleBoundCommandGroup.READ));
		assertPolynomialWork();
	}

	/**
	 * An exit at one node of a complete graph of access parents opens every node, whichever node is
	 * checked first: a denial computed while a node closing a cycle is still under way is not kept.
	 */
	public void testCompleteGraphWithExit() {
		List<TLObject> mesh = inTransaction(() -> createMesh());
		inTransaction(() -> mesh.get(MESH_SIZE - 1).tUpdateByName("exit", _folder));
		TLStructuredTypePart name = type(MESH).getPart("name");

		TestCountingAccessParent.resetInvocations();
		for (TLObject node : mesh) {
			assertTrue(allowed(_folderOwner, node, SimpleBoundCommandGroup.READ));
			assertTrue(allowed(_folderReader, node, SimpleBoundCommandGroup.READ));
			assertFalse(allowed(_folderReader, node, SimpleBoundCommandGroup.WRITE));
			assertFalse(allowed(_other, node, SimpleBoundCommandGroup.READ));
			assertTrue(rights().isAllowed(_folderReader, node, name, SimpleBoundCommandGroup.READ));
			assertFalse(rights().isAllowed(_folderOwner, node, name, SimpleBoundCommandGroup.READ));
			assertEquals(Set.of(_folder), rights().getRoleHolders(node, SimpleBoundCommandGroup.READ));
		}
		assertPolynomialWork();
	}

	/**
	 * The initial values of objects not committed yet, forming a complete graph of access parents,
	 * are decided in time polynomial in the number of nodes.
	 */
	public void testCompleteGraphOfNewObjectsIsDecidedQuickly() {
		TLStructuredTypePart name = type(MESH).getPart("name");
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			List<TLObject> mesh = ThreadContext.withoutSecurityChecks(() -> createMesh());

			TestCountingAccessParent.resetInvocations();
			for (TLObject node : mesh) {
				assertFalse(rights().isAllowedInitial(_folderReader, node, name, SimpleBoundCommandGroup.READ));
			}
			assertPolynomialWork();
			tx.rollback();
		}
	}

	/**
	 * Creates {@link #MESH_SIZE} nodes each linking all the others.
	 */
	private List<TLObject> createMesh() {
		List<TLObject> result = new ArrayList<>();
		for (int n = 0; n < MESH_SIZE; n++) {
			result.add(create(MESH));
		}
		for (TLObject node : result) {
			List<TLObject> others = new ArrayList<>(result);
			others.remove(node);
			node.tUpdateByName("links", others);
		}
		return result;
	}

	private static void assertPolynomialWork() {
		long invocations = TestCountingAccessParent.invocations();
		assertTrue("The checks asked the access parents " + invocations + " times.",
			invocations > 0 && invocations <= MESH_INVOCATION_LIMIT);
	}

	/**
	 * A cycle through a complete graph of access parents is logged at most once per node and check,
	 * not once per path closing it, as info since the access parent of a node has several
	 * candidates.
	 */
	public void testCompleteGraphLogsCycleOncePerNode() {
		List<TLObject> mesh = inTransaction(() -> createMesh());

		CollectingLogListener listener = new CollectingLogListener(Set.of(Level.INFO, Level.ERROR), true);
		try {
			assertFalse(allowed(_folderOwner, mesh.get(0), SimpleBoundCommandGroup.READ));
		} finally {
			listener.deactivate();
		}
		List<String> cycles = listener.getLogEntries().stream()
			.filter(entry -> entry.getPriority() == Level.INFO)
			.map(entry -> entry.getMessage())
			.filter(message -> message.contains("form a cycle"))
			.toList();
		assertFalse("The cycle is logged.", cycles.isEmpty());
		for (TLObject node : mesh) {
			long lines = cycles.stream().filter(message -> message.contains("of " + node + " form")).count();
			assertTrue("The cycle through " + node + " is logged " + lines + " times: " + cycles, lines <= 1);
		}
		assertTrue("At most one line per node: " + cycles, cycles.size() <= MESH_SIZE);
		assertTrue("No error for a node with several candidates.", listener.getLogEntries().stream()
			.noneMatch(entry -> entry.getPriority() == Level.ERROR && entry.getMessage().contains("form a cycle")));
	}

	public void testCreatePartChecksContainerOnly() {
		TLStructuredTypePart parts = type(FOLDER).getPart("parts");
		assertTrue(rights().isAllowedCreate(_folderOwner, _folder, parts, type(PART)));
		assertFalse("A document relating parts of the folder grants no creation.",
			rights().isAllowedCreate(_docReader, _folder, parts, type(PART)));
		assertFalse(rights().isAllowedCreate(_docEditor, _folder, parts, type(PART)));
		assertFalse("Creation is not delegated to the folder.",
			rights().isAllowedCreate(_folderOwner, type(MIXED), _folder));
	}

	public void testRoleHoldersOfPart() {
		assertEquals(List.of(_folder, _document), holders(_part, SimpleBoundCommandGroup.READ));
		assertEquals(List.of(_folder), holders(_part, SimpleBoundCommandGroup.WRITE));
		assertEquals("The deprecated role holder is the first one deciding Read.", _folder,
			deprecatedRoleHolder(_part));
		assertEquals(List.of(_document, _task), holders(_contact, SimpleBoundCommandGroup.READ));
		assertEquals("Write is decided by the contact itself.", List.of(_contact),
			holders(_contact, SimpleBoundCommandGroup.WRITE));
		assertEquals("Nothing refers to a new contact.", List.of(),
			holders(inTransaction(() -> create(CONTACT)), SimpleBoundCommandGroup.READ));
	}

	public void testAttributeGrantOnAnyHolder() {
		TLStructuredTypePart name = type(PART).getPart("name");
		assertTrue("The reader holds the role on the document relating the part.",
			rights().isAllowed(_docReader, _part, name, SimpleBoundCommandGroup.READ));
		assertFalse("The folder owner holds no role granted reading the name.",
			rights().isAllowed(_folderOwner, _part, name, SimpleBoundCommandGroup.READ));
		assertFalse(rights().isAllowed(_other, _part, name, SimpleBoundCommandGroup.READ));

		assertTrue("Write is decided by the roles held on the folder.",
			rights().isAllowed(_folderOwner, _part, name, SimpleBoundCommandGroup.WRITE));
		assertFalse("Write is not delegated to the relating document.",
			rights().isAllowed(_docEditor, _part, name, SimpleBoundCommandGroup.WRITE));
	}

	public void testInitialValuesOfDraftPart() {
		TLStructuredTypePart name = type(PART).getPart("name");
		TLObject draft = TransientObjectFactory.INSTANCE.createObject(type(PART), _folder);

		assertFalse("Nothing relates a draft, only the folder decides.",
			rights().isAllowedInitial(_docReader, draft, name, SimpleBoundCommandGroup.READ));
		assertFalse(rights().isAllowedInitial(_folderOwner, draft, name, SimpleBoundCommandGroup.READ));
		assertTrue("Write is decided by the roles held on the folder.",
			rights().isAllowedInitial(_folderOwner, draft, name, SimpleBoundCommandGroup.WRITE));
		assertFalse(rights().isAllowedInitial(_docEditor, draft, name, SimpleBoundCommandGroup.WRITE));
	}

	public void testRefererResolvedInRevisionOfObject() {
		TLObject contact = inTransaction(() -> {
			TLObject result = create(CONTACT);
			_document.tUpdateByName("reviewers", List.of(result));
			return result;
		});
		Revision before = kb().getHistoryManager().getRevision(kb().getHistoryManager().getLastRevision());
		inTransaction(() -> _document.tUpdateByName("reviewers", List.of()));

		assertFalse("The contact is no longer reviewed by the document.",
			allowed(_docReader, contact, SimpleBoundCommandGroup.READ));

		TLObject historic = WrapperHistoryUtils.getWrapper(before, contact);
		assertNotSame(contact, historic);
		assertTrue("In its former revision, the contact was reviewed by the document.",
			allowed(_docReader, historic, SimpleBoundCommandGroup.READ));
		assertFalse(allowed(_other, historic, SimpleBoundCommandGroup.READ));
	}

	public void testCustomCombinatorAllOf() {
		TLObject both = inTransaction(() -> {
			TLObject result = create(BOTH);
			result.tUpdateByName("first", _folder);
			result.tUpdateByName("second", _folder2);
			return result;
		});
		TLObject mixedOwners = inTransaction(() -> {
			TLObject result = create(BOTH);
			result.tUpdateByName("first", _folder);
			result.tUpdateByName("second", _otherFolder);
			return result;
		});
		assertTrue("The folder owner owns both folders.", allowed(_folderOwner, both, SimpleBoundCommandGroup.READ));
		assertFalse("The folder owner owns only the first folder.",
			allowed(_folderOwner, mixedOwners, SimpleBoundCommandGroup.READ));
		assertFalse("The other owner owns only the second folder.",
			allowed(_otherOwner, mixedOwners, SimpleBoundCommandGroup.READ));
		assertFalse(allowed(_folderReader, both, SimpleBoundCommandGroup.WRITE));

		Set<TLClass> accessible = rights().getAccessibleTypes(_rootOwner, SimpleBoundCommandGroup.READ);
		assertTrue("The type level is a superset of the access.", accessible.contains(type(BOTH)));
		assertFalse(rights().getAccessibleTypes(_other, SimpleBoundCommandGroup.READ).contains(type(BOTH)));
	}

	/**
	 * On the type level, an access parent with several candidates is accessible as soon as a type
	 * one of its candidates leads to is; a container candidate leads to the types owning a
	 * composition of the type.
	 */
	public void testTypeLevel() {
		Set<TLClass> docReaderRead = rights().getAccessibleTypes(_rootDocReader, SimpleBoundCommandGroup.READ);
		assertTrue("A contact is read through the documents referring to it.",
			docReaderRead.contains(type(CONTACT)));
		assertTrue("A part is read through the documents relating it.", docReaderRead.contains(type(PART)));
		assertFalse("The document reader role grants Write neither on a folder nor on a document, the parent types of a part.",
			rights().getAccessibleTypes(_rootDocReader, SimpleBoundCommandGroup.WRITE).contains(type(PART)));

		assertTrue("A part is read through its folder.",
			rights().getAccessibleTypes(_rootOwner, SimpleBoundCommandGroup.READ).contains(type(PART)));
		assertTrue("A part is written through its folder.",
			rights().getAccessibleTypes(_rootOwner, SimpleBoundCommandGroup.WRITE).contains(type(PART)));
	}

	/**
	 * A session decides by its own grants and delegates Read to its subject in addition, through
	 * the candidate <code>&lt;self/&gt;</code>.
	 */
	public void testSelfCandidateCombinesOwnGrantsWithParent() {
		TLObject session = createSession(_document);

		assertTrue(allowed(_sessionOwner, session, SimpleBoundCommandGroup.READ));
		assertTrue(allowed(_sessionOwner, session, SimpleBoundCommandGroup.WRITE));
		assertTrue("Discover is implied by the own grants.",
			allowed(_sessionOwner, session, SimpleBoundCommandGroup.DISCOVER));
		assertTrue("The reader of the subject reads the session.",
			allowed(_docReader, session, SimpleBoundCommandGroup.READ));
		assertTrue("Discover is delegated together with Read.",
			allowed(_docReader, session, SimpleBoundCommandGroup.DISCOVER));
		assertFalse("Write is not delegated to the subject.",
			allowed(_docEditor, session, SimpleBoundCommandGroup.WRITE));
		assertFalse(allowed(_other, session, SimpleBoundCommandGroup.READ));
		assertFalse(allowed(_folderOwner, session, SimpleBoundCommandGroup.READ));
	}

	/**
	 * A session without subject is decided by its own grants alone: it does not become
	 * inaccessible for lack of an access parent.
	 */
	public void testSelfCandidateWithoutParentObject() {
		TLObject session = createSession(null);

		assertTrue(allowed(_sessionOwner, session, SimpleBoundCommandGroup.READ));
		assertTrue(allowed(_sessionOwner, session, SimpleBoundCommandGroup.WRITE));
		assertFalse(allowed(_docReader, session, SimpleBoundCommandGroup.READ));
	}

	/**
	 * The session itself holds roles deciding a delegated operation beside its access parent.
	 */
	public void testRoleHoldersOfSelfCandidate() {
		TLObject session = createSession(_document);

		assertEquals(Set.of(session, _document), Set.copyOf(holders(session, SimpleBoundCommandGroup.READ)));
		assertEquals(List.of(session), holders(session, SimpleBoundCommandGroup.WRITE));

		BoundedRole sessionOwner = BoundedRole.getRoleByName(ROLE_SESSION_OWNER);
		BoundedRole docReader = BoundedRole.getRoleByName(ROLE_DOC_READER);
		BoundedRole docEditor = BoundedRole.getRoleByName(ROLE_DOC_EDITOR);
		assertEquals(Map.of(session, Set.of(sessionOwner), _document, Set.of(docReader, docEditor)),
			rights().getAdmittingRolesByHolder(session, SimpleBoundCommandGroup.READ));
		assertEquals(Map.of(session, Set.of(sessionOwner)),
			rights().getAdmittingRolesByHolder(session, SimpleBoundCommandGroup.WRITE));
	}

	/**
	 * A grant on an attribute of a session is checked on the session as well as on its subject.
	 */
	public void testAttributeOfSelfCandidate() {
		TLObject session = createSession(_document);
		TLStructuredTypePart subject = type(SESSION).getPart("subject");

		assertTrue(rights().isAllowed(_sessionOwner, session, subject, SimpleBoundCommandGroup.READ));
		assertTrue(rights().isAllowed(_docReader, session, subject, SimpleBoundCommandGroup.READ));
		assertFalse(rights().isAllowed(_other, session, subject, SimpleBoundCommandGroup.READ));
	}

	/**
	 * On the type level, a session is read through the type of its subject.
	 */
	public void testTypeLevelOfSelfCandidate() {
		assertTrue(rights().getAccessibleTypes(_rootDocReader, SimpleBoundCommandGroup.READ).contains(type(SESSION)));
		assertFalse("Write is not delegated, and the own grants are not held on the security root.",
			rights().getAccessibleTypes(_rootDocReader, SimpleBoundCommandGroup.WRITE).contains(type(SESSION)));
	}

	/**
	 * The object itself as candidate admits nobody when its type has no grants: the access parent
	 * decides as if it were the only candidate.
	 */
	public void testSelfCandidateWithoutGrantsEqualsDirect() {
		for (BoundCommandGroup operation : rights().getObjectOperations(_direct).getOperations()) {
			for (Person person : persons()) {
				assertEquals(operation.getID() + " for " + person.getName(),
					allowed(person, _direct, operation), allowed(person, _barePart, operation));
			}
		}
		for (Person person : persons()) {
			assertEquals(person.getName(),
				rights().isAllowedCreate(person, _folder, type(FOLDER).getPart("directs"), type(DIRECT)),
				rights().isAllowedCreate(person, _folder, type(FOLDER).getPart("bareParts"), type(BARE_PART)));
			assertEquals(person.getName(),
				rights().isAllowedCreate(person, type(DIRECT), _folder),
				rights().isAllowedCreate(person, type(BARE_PART), _folder));
		}
		assertTrue(allowed(_folderOwner, _barePart, SimpleBoundCommandGroup.WRITE));
		assertTrue(allowed(_folderReader, _barePart, SimpleBoundCommandGroup.READ));
		assertFalse(allowed(_folderReader, _barePart, SimpleBoundCommandGroup.WRITE));
		assertFalse(allowed(_other, _barePart, SimpleBoundCommandGroup.READ));
	}

	/**
	 * Who may only discover the folder discovers the objects delegating Discover to it, but not
	 * those whose container candidate leaves Discover to the delegated operations.
	 */
	public void testImpliedDiscoverHidesFromParentDiscoverer() {
		assertTrue(allowed(_folderDiscoverer, _folder, SimpleBoundCommandGroup.DISCOVER));
		assertFalse(allowed(_folderDiscoverer, _folder, SimpleBoundCommandGroup.READ));
		assertTrue("Discover is delegated to the folder together with every operation.",
			allowed(_folderDiscoverer, _part, SimpleBoundCommandGroup.DISCOVER));

		for (TLObject object : List.of(_shared, _unrelatedShared, _hidden)) {
			assertFalse("Discover on the folder alone does not reveal " + object,
				allowed(_folderDiscoverer, object, SimpleBoundCommandGroup.DISCOVER));
			assertFalse(allowed(_folderDiscoverer, object, SimpleBoundCommandGroup.READ));
		}
	}

	/**
	 * An object whose container candidate leaves Discover to the delegated operations is
	 * discoverable for those the folder allows one of them, and through the other candidates.
	 */
	public void testImpliedDiscoverFollowsDelegatedOperations() {
		for (TLObject object : List.of(_shared, _unrelatedShared, _hidden)) {
			assertTrue("Read on the folder implies Discover on " + object,
				allowed(_folderReader, object, SimpleBoundCommandGroup.DISCOVER));
			assertTrue(allowed(_folderReader, object, SimpleBoundCommandGroup.READ));
			assertTrue(allowed(_folderOwner, object, SimpleBoundCommandGroup.DISCOVER));
			assertFalse(allowed(_other, object, SimpleBoundCommandGroup.DISCOVER));
		}

		assertTrue("The referer candidate delegates Discover together with Read.",
			allowed(_docReader, _shared, SimpleBoundCommandGroup.DISCOVER));
		assertTrue(allowed(_docReader, _shared, SimpleBoundCommandGroup.READ));
		assertFalse("No document relating it.", allowed(_docReader, _unrelatedShared, SimpleBoundCommandGroup.DISCOVER));
		assertFalse(allowed(_docReader, _hidden, SimpleBoundCommandGroup.DISCOVER));
	}

	/**
	 * The roles admitting Discover on an object whose container candidate leaves Discover to the
	 * delegated operations are those admitting one of them on the folder.
	 */
	public void testAdmittingRolesOfImpliedDiscover() {
		BoundedRole folderOwner = BoundedRole.getRoleByName(ROLE_FOLDER_OWNER);
		BoundedRole folderReader = BoundedRole.getRoleByName(ROLE_FOLDER_READER);
		assertEquals(Map.of(_folder, Set.of(folderOwner, folderReader)),
			rights().getAdmittingRolesByHolder(_hidden, SimpleBoundCommandGroup.DISCOVER));
		assertEquals("Discover is decided by the hidden object itself, beside the folder deciding Read and Write.",
			List.of(_hidden), holders(_hidden, SimpleBoundCommandGroup.DISCOVER));
	}

	/**
	 * On the type level, Discover on an object whose container candidate leaves Discover to the
	 * delegated operations follows the operations on the type of the folder.
	 */
	public void testTypeLevelOfImpliedDiscover() {
		assertTrue(rights().getAccessibleTypes(_rootOwner, SimpleBoundCommandGroup.DISCOVER).contains(type(HIDDEN)));
		assertTrue(rights().getAccessibleTypes(_rootOwner, SimpleBoundCommandGroup.DISCOVER).contains(type(SHARED)));
		assertFalse("The document reader role grants nothing on a folder.",
			rights().getAccessibleTypes(_rootDocReader, SimpleBoundCommandGroup.DISCOVER).contains(type(HIDDEN)));
	}

	private TLObject createSession(TLObject subject) {
		return inTransaction(() -> {
			TLObject result = create(SESSION);
			result.tUpdateByName("owner", _sessionOwner);
			result.tUpdateByName("subject", subject);
			return result;
		});
	}

	private List<Person> persons() {
		return List.of(_folderOwner, _folderReader, _folderDiscoverer, _docReader, _docEditor, _taskOwner, _other,
			_sessionOwner);
	}

	private static List<TLObject> holders(TLObject object, BoundCommandGroup operation) {
		return new ArrayList<>(rights().getRoleHolders(object, operation));
	}

	@SuppressWarnings("deprecation")
	private static TLObject deprecatedRoleHolder(TLObject object) {
		return rights().getRoleHolder(object);
	}

	private TLObject createFolder(Person owner) {
		TLObject result = create(FOLDER);
		result.tUpdateByName("owner", owner);
		return result;
	}

	private static boolean allowed(Person person, TLObject object, BoundCommandGroup operation) {
		return rights().isAllowed(person, object, operation);
	}

	private static ModelAccessRights rights() {
		return ModelAccessRights.getInstance();
	}

	private TLObject create(String typeName) {
		TLObject result = ModelService.getInstance().getFactory().createObject(type(typeName));
		_created.add(result);
		return result;
	}

	private static Person createPerson(String name) {
		return Person.create(kb(), name, TLSecurityDeviceManager.getInstance().getAuthenticationDevice("dbSecurity"));
	}

	private static TLClass type(String qualifiedTypeName) {
		return (TLClass) TLModelUtil.findType(qualifiedTypeName);
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	private static void inTransaction(Runnable modification) {
		inTransaction(() -> {
			modification.run();
			return null;
		});
	}

	private static <T> T inTransaction(Supplier<T> modification) {
		return ThreadContext.withoutSecurityChecks(() -> {
			try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
				T result = modification.get();
				tx.commit();
				return result;
			}
		});
	}

	/** Return the suite of tests to perform. */
	public static Test suite() {
		Test suite = ServiceTestSetup.createSetup(new TestSuite(TestAccessParentAnyOf.class),
			TLSecurityDeviceManager.Module.INSTANCE, PersonManager.Module.INSTANCE);
		return ElementWebTestSetup.createElementWebTestSetup(suite);
	}

}
